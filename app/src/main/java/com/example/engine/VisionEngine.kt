package com.example.engine

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class PixelSample(
    val x: Int,
    val y: Int,
    val r: Int,
    val g: Int,
    val b: Int,
    val hex: String
)

data class TemplateMatchResult(
    val found: Boolean,
    val score: Double,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int
)

data class OcrHit(
    val text: String,
    val centerX: Int,
    val centerY: Int,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
)

object VisionEngine {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    fun samplePixel(bitmap: Bitmap, x: Int, y: Int): PixelSample {
        val sx = x.coerceIn(0, max(0, bitmap.width - 1))
        val sy = y.coerceIn(0, max(0, bitmap.height - 1))
        val pixel = bitmap.getPixel(sx, sy)
        val r = Color.red(pixel)
        val g = Color.green(pixel)
        val b = Color.blue(pixel)
        val hex = String.format(Locale.US, "#%02X%02X%02X", r, g, b)
        return PixelSample(sx, sy, r, g, b, hex)
    }

    fun colorMatch(sample: PixelSample, targetHex: String, tolerance: Int = 35): Boolean {
        val target = runCatching { Color.parseColor(targetHex.trim()) }.getOrNull() ?: return false
        val dr = (sample.r - Color.red(target)).toDouble()
        val dg = (sample.g - Color.green(target)).toDouble()
        val db = (sample.b - Color.blue(target)).toDouble()
        return sqrt(dr * dr + dg * dg + db * db) <= tolerance.coerceIn(0, 442).toDouble()
    }

    /**
     * Scans a horizontal bar segment (e.g. HP or SP bar) and estimates fill percentage (0..100).
     */
    fun readBarPercent(
        bitmap: Bitmap,
        x1: Int,
        y1: Int,
        x2: Int,
        y2: Int,
        targetHex: String,
        tolerance: Int = 65
    ): Double {
        val target = runCatching { Color.parseColor(targetHex.trim()) }.getOrNull() ?: return 0.0
        val tr = Color.red(target)
        val tg = Color.green(target)
        val tb = Color.blue(target)
        val startX = min(x1, x2).coerceIn(0, max(0, bitmap.width - 1))
        val endX = max(x1, x2).coerceIn(startX, max(0, bitmap.width - 1))
        val sampleY = ((y1 + y2) / 2).coerceIn(0, max(0, bitmap.height - 1))
        val total = max(1, endX - startX + 1)
        val step = max(1, total / 80)

        var matched = 0
        var sampled = 0
        for (x in startX..endX step step) {
            val p = bitmap.getPixel(x, sampleY)
            val dr = (Color.red(p) - tr).toDouble()
            val dg = (Color.green(p) - tg).toDouble()
            val db = (Color.blue(p) - tb).toDouble()
            if (sqrt(dr * dr + dg * dg + db * db) <= tolerance) {
                matched++
            }
            sampled++
        }
        return if (sampled == 0) 0.0 else (matched.toDouble() / sampled.toDouble()) * 100.0
    }

    /**
     * Fast 16x16 grayscale signature used for Anti-Stuck / Screen-Freeze detection.
     */
    fun computeSignature(bitmap: Bitmap): IntArray {
        val thumb = Bitmap.createScaledBitmap(bitmap, 16, 16, true)
        val pixels = IntArray(256)
        thumb.getPixels(pixels, 0, 16, 0, 0, 16, 16)
        if (thumb !== bitmap) thumb.recycle()
        return IntArray(256) { i ->
            val p = pixels[i]
            (Color.red(p) * 30 + Color.green(p) * 59 + Color.blue(p) * 11) / 100
        }
    }

    fun diffRatio(sigA: IntArray, sigB: IntArray): Double {
        if (sigA.size != sigB.size || sigA.isEmpty()) return 1.0
        var totalDiff = 0L
        for (i in sigA.indices) {
            totalDiff += abs(sigA[i] - sigB[i])
        }
        return totalDiff.toDouble() / (sigA.size * 255.0)
    }

    fun matchTemplate(
        source: Bitmap,
        template: Bitmap,
        minScore: Double,
        roi: Rect? = null
    ): TemplateMatchResult {
        val list = matchTemplateAll(source, template, minScore, roi, maxResults = 1)
        return list.firstOrNull() ?: TemplateMatchResult(false, 0.0, 0, 0, 0, 0)
    }

    /**
     * Sliding-window template matching with lightweight non-maximum suppression returning up to maxResults.
     */
    fun matchTemplateAll(
        source: Bitmap,
        template: Bitmap,
        minScore: Double,
        roi: Rect? = null,
        maxResults: Int = 5
    ): List<TemplateMatchResult> {
        val scale = if (source.width > 480) 480f / source.width else 1f
        val srcW = (source.width * scale).toInt().coerceAtLeast(16)
        val srcH = (source.height * scale).toInt().coerceAtLeast(16)
        val tplW = (template.width * scale).toInt().coerceAtLeast(8).coerceAtMost(srcW)
        val tplH = (template.height * scale).toInt().coerceAtLeast(8).coerceAtMost(srcH)

        val scaledSrc = if (scale < 1f) Bitmap.createScaledBitmap(source, srcW, srcH, true) else source
        val scaledTpl = if (scale < 1f || tplW != template.width || tplH != template.height) {
            Bitmap.createScaledBitmap(template, tplW, tplH, true)
        } else {
            template
        }

        val srcPixels = IntArray(srcW * srcH)
        scaledSrc.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH)

        val tplPixels = IntArray(tplW * tplH)
        scaledTpl.getPixels(tplPixels, 0, tplW, 0, 0, tplW, tplH)

        val startX = if (roi != null && roi.width() > 0) (roi.left * scale).toInt().coerceIn(0, srcW - tplW) else 0
        val startY = if (roi != null && roi.height() > 0) (roi.top * scale).toInt().coerceIn(0, srcH - tplH) else 0
        val endX = if (roi != null && roi.width() > 0) {
            min(srcW - tplW, (roi.right * scale).toInt() - tplW).coerceAtLeast(startX)
        } else {
            srcW - tplW
        }
        val endY = if (roi != null && roi.height() > 0) {
            min(srcH - tplH, (roi.bottom * scale).toInt() - tplH).coerceAtLeast(startY)
        } else {
            srcH - tplH
        }

        val windowStep = max(2, min(tplW, tplH) / 6)
        val sampleStep = max(1, min(tplW, tplH) / 10)
        val candidates = mutableListOf<Triple<Double, Int, Int>>()
        var globalBest = Triple(0.0, startX, startY)

        for (y in startY..endY step windowStep) {
            for (x in startX..endX step windowStep) {
                var diffSum = 0L
                var count = 0
                for (ty in 0 until tplH step sampleStep) {
                    val srcRow = (y + ty) * srcW
                    val tplRow = ty * tplW
                    for (tx in 0 until tplW step sampleStep) {
                        val sp = srcPixels[srcRow + x + tx]
                        val tp = tplPixels[tplRow + tx]
                        diffSum += abs(Color.red(sp) - Color.red(tp))
                        diffSum += abs(Color.green(sp) - Color.green(tp))
                        diffSum += abs(Color.blue(sp) - Color.blue(tp))
                        count += 3
                    }
                }
                if (count > 0) {
                    val score = 1.0 - (diffSum.toDouble() / (count * 255.0))
                    if (score > globalBest.first) {
                        globalBest = Triple(score, x, y)
                    }
                    if (score >= minScore) {
                        candidates.add(Triple(score, x, y))
                    }
                }
            }
        }

        if (scaledSrc !== source) scaledSrc.recycle()
        if (scaledTpl !== template) scaledTpl.recycle()

        val invScale = 1f / scale
        val origW = (tplW * invScale).toInt()
        val origH = (tplH * invScale).toInt()

        if (candidates.isEmpty()) {
            return listOf(
                TemplateMatchResult(
                    found = false,
                    score = globalBest.first.coerceIn(0.0, 1.0),
                    x = ((globalBest.second + tplW / 2f) * invScale).toInt(),
                    y = ((globalBest.third + tplH / 2f) * invScale).toInt(),
                    width = origW,
                    height = origH
                )
            )
        }

        val sorted = candidates.sortedByDescending { it.first }
        val picked = mutableListOf<TemplateMatchResult>()
        val minDist = max(tplW, tplH) * 0.65f
        for ((score, bx, by) in sorted) {
            val overlaps = picked.any { existing ->
                val ex = (existing.x * scale) - tplW / 2f
                val ey = (existing.y * scale) - tplH / 2f
                hypot((bx - ex).toDouble(), (by - ey).toDouble()) < minDist
            }
            if (!overlaps) {
                picked.add(
                    TemplateMatchResult(
                        found = true,
                        score = score.coerceIn(0.0, 1.0),
                        x = ((bx + tplW / 2f) * invScale).toInt(),
                        y = ((by + tplH / 2f) * invScale).toInt(),
                        width = origW,
                        height = origH
                    )
                )
                if (picked.size >= maxResults) break
            }
        }
        return picked
    }

    suspend fun recognizeText(bitmap: Bitmap): Pair<String, List<OcrHit>> =
        suspendCancellableCoroutine { cont ->
            val input = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(input)
                .addOnSuccessListener { result ->
                    if (!cont.isActive) return@addOnSuccessListener
                    val hits = mutableListOf<OcrHit>()
                    for (block in result.textBlocks) {
                        for (line in block.lines) {
                            val box = line.boundingBox ?: continue
                            hits.add(
                                OcrHit(
                                    text = line.text,
                                    centerX = box.centerX(),
                                    centerY = box.centerY(),
                                    left = box.left,
                                    top = box.top,
                                    right = box.right,
                                    bottom = box.bottom
                                )
                            )
                        }
                    }
                    cont.resume(result.text to hits)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume("" to emptyList())
                }
        }

    fun findKeyword(hits: List<OcrHit>, keyword: String): OcrHit? =
        findAllKeywords(hits, keyword, 0, 0).firstOrNull()

    fun findAllKeywords(hits: List<OcrHit>, keyword: String, screenW: Int, screenH: Int): List<OcrHit> {
        val needle = keyword.trim().lowercase(Locale.getDefault())
        if (needle.isEmpty()) return emptyList()
        val matched = hits.filter { it.text.lowercase(Locale.getDefault()).contains(needle) }
        return if (screenW > 0 && screenH > 0) {
            val cx = screenW / 2.0
            val cy = screenH / 2.0
            matched.sortedBy { hypot(it.centerX - cx, it.centerY - cy) }
        } else {
            matched
        }
    }

    fun findAnyKeyword(hits: List<OcrHit>, keywords: List<String>, screenW: Int, screenH: Int): Pair<String, OcrHit>? {
        for (kw in keywords) {
            val found = findAllKeywords(hits, kw, screenW, screenH).firstOrNull()
            if (found != null) return kw to found
        }
        return null
    }
}
