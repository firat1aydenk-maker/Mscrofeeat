package com.example.engine

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.data.local.MacroEntity
import com.example.data.local.MacroRepository
import com.example.service.MacroAccessibilityService
import com.example.service.MacroForegroundService
import com.example.service.RuntimeBus
import com.example.service.ScreenCaptureManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.luaj.vm2.Globals
import org.luaj.vm2.LoadState
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.compiler.LuaC
import org.luaj.vm2.lib.BaseLib
import org.luaj.vm2.lib.Bit32Lib
import org.luaj.vm2.lib.CoroutineLib
import org.luaj.vm2.lib.OneArgFunction
import org.luaj.vm2.lib.StringLib
import org.luaj.vm2.lib.TableLib
import org.luaj.vm2.lib.TwoArgFunction
import org.luaj.vm2.lib.VarArgFunction
import org.luaj.vm2.lib.ZeroArgFunction
import org.luaj.vm2.lib.jse.JseMathLib
import java.io.File
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.random.Random

class LuaSandboxEngine(
    private val context: Context,
    private val repository: MacroRepository,
    val rateLimiter: ActionRateLimiter = ActionRateLimiter(180)
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null
    private var metricsJob: Job? = null
    @Volatile private var paused: Boolean = false
    @Volatile private var lastSignature: IntArray? = null

    private val safeHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    fun setPaused(pause: Boolean) {
        paused = pause
        RuntimeBus.update {
            it.copy(
                isPaused = pause,
                lastEventMessage = if (pause) "Makro duraklatıldı" else "Makro devam ediyor"
            )
        }
    }

    fun startMacro(macro: MacroEntity, params: Bundle = Bundle(), depth: Int = 0) {
        if (depth == 0) {
            stopActiveMacro()
            paused = false
            lastSignature = null
        }
        rateLimiter.maxActionsPerSecond = macro.maxCps.coerceIn(10, 180)

        activeJob = scope.launch {
            startMetricsTicker()
            RuntimeBus.update {
                it.copy(
                    isRunning = true,
                    isPaused = false,
                    activeMacroId = macro.id,
                    activeMacroName = macro.name,
                    maxCpsLimit = rateLimiter.maxActionsPerSecond,
                    lastEventMessage = "Çalışıyor: ${macro.name}"
                )
            }
            repository.updateMacroStatus(macro.id, "ÇALIŞIYOR")
            repository.log(macro.id, "INFO", "LuaJ 3.0.1 Sandbox başlatıldı: ${macro.name}")

            try {
                val violations = ScriptPolicyGuard.scanScript(macro.luaCode)
                if (violations.isNotEmpty()) {
                    val v = violations.first()
                    RuntimeBus.update {
                        it.copy(
                            policyBlocks = it.policyBlocks + violations.size,
                            lastEventMessage = "POLİTİKA ENGELİ: ${v.detail}"
                        )
                    }
                    repository.log(macro.id, "POLICY_BLOCK", "Satır ${v.lineNumber}: ${v.detail}")
                    repository.updateMacroStatus(macro.id, "HATA")
                    return@launch
                }

                val scriptJob = coroutineContext[Job]
                val globals = createSandboxedGlobals(macro, params, depth, scriptJob)
                val chunk = globals.load(macro.luaCode, macro.name)
                chunk.call()

                repository.updateMacroStatus(macro.id, "HAZIR")
                repository.log(macro.id, "INFO", "Makro başarıyla tamamlandı: ${macro.name}")
                RuntimeBus.update { it.copy(lastEventMessage = "Tamamlandı: ${macro.name}") }
            } catch (e: CancellationException) {
                repository.updateMacroStatus(macro.id, "DURDURULDU")
                repository.log(macro.id, "WARN", "Makro kullanıcı tarafından durduruldu.")
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Bilinmeyen Lua çalışma zamanı hatası"
                repository.updateMacroStatus(macro.id, "HATA")
                repository.log(macro.id, "ERROR", "Çalışma hatası: $msg")
                RuntimeBus.update { it.copy(lastEventMessage = "Hata: $msg") }
            } finally {
                if (depth == 0) {
                    metricsJob?.cancel()
                    paused = false
                    RuntimeBus.update {
                        it.copy(
                            isRunning = false,
                            isPaused = false,
                            activeMacroId = null,
                            activeMacroName = null,
                            currentCps = 0
                        )
                    }
                    RuntimeBus.refreshMemory()
                }
            }
        }
    }

    fun stopActiveMacro() {
        paused = false
        activeJob?.cancel()
        activeJob = null
        metricsJob?.cancel()
        metricsJob = null
        rateLimiter.reset()
        RuntimeBus.update {
            it.copy(
                isRunning = false,
                isPaused = false,
                activeMacroId = null,
                activeMacroName = null,
                currentCps = 0,
                lastEventMessage = "Durduruldu"
            )
        }
    }

    private fun startMetricsTicker() {
        metricsJob?.cancel()
        metricsJob = scope.launch {
            while (isActive) {
                val cps = rateLimiter.currentCps()
                RuntimeBus.update {
                    it.copy(currentCps = cps, peakCps = maxOf(it.peakCps, cps))
                }
                RuntimeBus.refreshMemory()
                delay(250L)
            }
        }
    }

    private fun waitRespectingPause(ms: Long, scriptJob: Job?) {
        runBlocking {
            scriptJob?.ensureActive()
            var remaining = ms.coerceIn(1L, 60_000L)
            while (remaining > 0L) {
                currentCoroutineContext().ensureActive()
                scriptJob?.ensureActive()
                if (paused) {
                    delay(120L)
                    continue
                }
                val slice = minOf(remaining, 80L)
                delay(slice)
                remaining -= slice
            }
        }
    }

    private fun createSandboxedGlobals(
        macro: MacroEntity,
        params: Bundle,
        depth: Int,
        scriptJob: Job?
    ): Globals {
        val globals = Globals()
        globals.load(BaseLib())
        globals.load(Bit32Lib())
        globals.load(TableLib())
        globals.load(StringLib())
        globals.load(CoroutineLib())
        globals.load(JseMathLib())
        LoadState.install(globals)
        LuaC.install(globals)

        globals.set("dofile", LuaValue.NIL)
        globals.set("loadfile", LuaValue.NIL)
        globals.set("require", LuaValue.NIL)
        globals.set("load", LuaValue.NIL)

        val paramsTable = LuaTable()
        for (key in params.keySet()) {
            paramsTable.set(key, LuaValue.valueOf(params.getString(key).orEmpty()))
        }
        globals.set("PARAMS", paramsTable)

        globals.set("wait", object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue {
                waitRespectingPause(arg.tolong(), scriptJob)
                return LuaValue.TRUE
            }
        })

        // Log
        val logTable = LuaTable()
        logTable.set("info", object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue {
                val msg = arg.tojstring()
                runBlocking { repository.log(macro.id, "INFO", msg) }
                RuntimeBus.update { it.copy(lastEventMessage = msg) }
                return LuaValue.NIL
            }
        })
        logTable.set("warn", object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue {
                val msg = arg.tojstring()
                runBlocking { repository.log(macro.id, "WARN", msg) }
                RuntimeBus.update { it.copy(lastEventMessage = msg) }
                return LuaValue.NIL
            }
        })
        globals.set("Log", logTable)

        // Touch (with optional humanized jitter, longPress, multiTap)
        val touchTable = LuaTable()
        touchTable.set("tap", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                enforceRateLimit(macro.id)
                waitRespectingPause(1L, scriptJob)
                val baseX = args.checkdouble(1).toFloat()
                val baseY = args.checkdouble(2).toFloat()
                val jitter = if (args.narg() >= 3) args.checkint(3).coerceIn(0, 40) else 0
                val x = baseX + if (jitter > 0) Random.nextInt(-jitter, jitter + 1) else 0
                val y = baseY + if (jitter > 0) Random.nextInt(-jitter, jitter + 1) else 0
                val dur = if (jitter > 0) Random.nextLong(42L, 86L) else 55L
                val svc = MacroAccessibilityService.instance
                val ok = if (svc != null) {
                    runBlocking { svc.dispatchTap(x, y, dur) }
                } else {
                    runBlocking {
                        repository.log(macro.id, "WARN", "AccessibilityService bağlı değil; sanal dokunma (${x.toInt()},${y.toInt()})")
                    }
                    true
                }
                RuntimeBus.update { it.copy(totalActionsSent = it.totalActionsSent + 1L) }
                return LuaValue.valueOf(ok)
            }
        })
        touchTable.set("down", object : TwoArgFunction() {
            override fun call(xArg: LuaValue, yArg: LuaValue): LuaValue {
                enforceRateLimit(macro.id)
                val svc = MacroAccessibilityService.instance
                val ok = if (svc != null) runBlocking { svc.dispatchTap(xArg.tofloat(), yArg.tofloat(), 160L) } else true
                RuntimeBus.update { it.copy(totalActionsSent = it.totalActionsSent + 1L) }
                return LuaValue.valueOf(ok)
            }
        })
        touchTable.set("longPress", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                enforceRateLimit(macro.id)
                val x = args.checkdouble(1).toFloat()
                val y = args.checkdouble(2).toFloat()
                val dur = if (args.narg() >= 3) args.checklong(3).coerceIn(100L, 4000L) else 650L
                val svc = MacroAccessibilityService.instance
                val ok = if (svc != null) runBlocking { svc.dispatchTap(x, y, dur) } else true
                RuntimeBus.update { it.copy(totalActionsSent = it.totalActionsSent + 1L) }
                return LuaValue.valueOf(ok)
            }
        })
        touchTable.set("swipe", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                enforceRateLimit(macro.id)
                val x1 = args.checkdouble(1).toFloat()
                val y1 = args.checkdouble(2).toFloat()
                val x2 = args.checkdouble(3).toFloat()
                val y2 = args.checkdouble(4).toFloat()
                val dur = if (args.narg() >= 5) args.checklong(5) else 300L
                val svc = MacroAccessibilityService.instance
                val ok = if (svc != null) runBlocking { svc.dispatchSwipe(x1, y1, x2, y2, dur) } else true
                RuntimeBus.update { it.copy(totalActionsSent = it.totalActionsSent + 1L) }
                return LuaValue.valueOf(ok)
            }
        })
        touchTable.set("multiTap", object : OneArgFunction() {
            override fun call(tblArg: LuaValue): LuaValue {
                if (!tblArg.istable()) return LuaValue.FALSE
                val tbl = tblArg.checktable()
                var count = 0
                var i = 1
                while (true) {
                    val pt = tbl.get(i)
                    if (!pt.istable()) break
                    enforceRateLimit(macro.id)
                    val x = pt.get(1).tofloat()
                    val y = pt.get(2).tofloat()
                    val svc = MacroAccessibilityService.instance
                    if (svc != null) runBlocking { svc.dispatchTap(x, y, 50L) }
                    RuntimeBus.update { it.copy(totalActionsSent = it.totalActionsSent + 1L) }
                    count++
                    waitRespectingPause(45L, scriptJob)
                    i++
                }
                return LuaValue.valueOf(count)
            }
        })
        globals.set("Touch", touchTable)

        // Color
        val colorTable = LuaTable()
        colorTable.set("pixel", object : TwoArgFunction() {
            override fun call(xArg: LuaValue, yArg: LuaValue): LuaValue {
                val frame = ScreenCaptureManager.getCurrentFrame()
                    ?: return LuaTable().apply { set("r", 0); set("g", 0); set("b", 0); set("hex", "#000000") }
                val sample = VisionEngine.samplePixel(frame, xArg.toint(), yArg.toint())
                RuntimeBus.update { it.copy(lastPixelHex = sample.hex) }
                return LuaTable().apply {
                    set("r", sample.r); set("g", sample.g); set("b", sample.b); set("hex", sample.hex)
                }
            }
        })
        colorTable.set("match", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val frame = ScreenCaptureManager.getCurrentFrame() ?: return LuaValue.FALSE
                val x = args.checkint(1)
                val y = args.checkint(2)
                val hex = args.checkjstring(3)
                val tol = if (args.narg() >= 4) args.checkint(4) else 35
                val sample = VisionEngine.samplePixel(frame, x, y)
                return LuaValue.valueOf(VisionEngine.colorMatch(sample, hex, tol))
            }
        })
        globals.set("Color", colorTable)

        // Image (exists, existsAll, waitFor)
        val imageTable = LuaTable()
        fun runTemplateSearch(name: String, minScoreArg: Double?, maxRes: Int): List<TemplateMatchResult> {
            val frame = ScreenCaptureManager.getCurrentFrame() ?: return emptyList()
            val tplEntity = runBlocking { repository.findTemplateByNameOrId(name) } ?: return emptyList()
            val minScore = minScoreArg ?: tplEntity.minScore.toDouble()
            val file = File(tplEntity.imagePath)
            if (!file.exists()) return emptyList()
            val tplBmp = BitmapFactory.decodeFile(file.absolutePath) ?: return emptyList()
            val roi = if (tplEntity.roiWidth > 0 && tplEntity.roiHeight > 0) {
                Rect(tplEntity.roiX, tplEntity.roiY, tplEntity.roiX + tplEntity.roiWidth, tplEntity.roiY + tplEntity.roiHeight)
            } else null
            val list = VisionEngine.matchTemplateAll(frame, tplBmp, minScore, roi, maxRes)
            tplBmp.recycle()
            return list
        }
        imageTable.set("exists", object : TwoArgFunction() {
            override fun call(nameArg: LuaValue, scoreArg: LuaValue): LuaValue {
                val name = nameArg.tojstring()
                val res = runTemplateSearch(name, if (scoreArg.isnumber()) scoreArg.todouble() else null, 1).firstOrNull()
                    ?: return LuaValue.NIL
                runBlocking { repository.log(macro.id, "MATCH", "exists('$name') -> found=${res.found}, mScore=${"%.2f".format(res.score)}") }
                return if (res.found) matchToLua(res) else LuaValue.NIL
            }
        })
        imageTable.set("existsAll", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val name = args.checkjstring(1)
                val minScore = if (args.narg() >= 2 && args.isnumber(2)) args.checkdouble(2) else null
                val maxRes = if (args.narg() >= 3) args.checkint(3).coerceIn(1, 10) else 5
                val matches = runTemplateSearch(name, minScore, maxRes).filter { it.found }
                val out = LuaTable()
                matches.forEachIndexed { idx, m -> out.set(idx + 1, matchToLua(m)) }
                return out
            }
        })
        imageTable.set("waitFor", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val name = args.checkjstring(1)
                val minScore = if (args.narg() >= 2 && args.isnumber(2)) args.checkdouble(2) else null
                val timeoutMs = if (args.narg() >= 3) args.checklong(3).coerceIn(250L, 30_000L) else 5000L
                val deadline = System.currentTimeMillis() + timeoutMs
                while (System.currentTimeMillis() < deadline) {
                    val m = runTemplateSearch(name, minScore, 1).firstOrNull()
                    if (m != null && m.found) return matchToLua(m)
                    waitRespectingPause(280L, scriptJob)
                }
                return LuaValue.NIL
            }
        })
        globals.set("Image", imageTable)

        // OCR (readText, find, findAll, findAny, waitFor)
        val ocrTable = LuaTable()
        ocrTable.set("readText", object : ZeroArgFunction() {
            override fun call(): LuaValue {
                val frame = ScreenCaptureManager.getCurrentFrame() ?: return LuaValue.valueOf("")
                val (text, _) = runBlocking { VisionEngine.recognizeText(frame) }
                RuntimeBus.update { it.copy(lastOcrPreview = text.take(80).ifBlank { "Metin bulunamadı" }) }
                runBlocking { repository.log(macro.id, "OCR", "readText(): ${text.replace('\n', ' ').take(90)}") }
                return LuaValue.valueOf(text)
            }
        })
        ocrTable.set("find", object : OneArgFunction() {
            override fun call(keywordArg: LuaValue): LuaValue {
                val frame = ScreenCaptureManager.getCurrentFrame() ?: return LuaValue.NIL
                val (_, hits) = runBlocking { VisionEngine.recognizeText(frame) }
                val match = VisionEngine.findAllKeywords(hits, keywordArg.tojstring(), frame.width, frame.height).firstOrNull()
                    ?: return LuaValue.NIL
                runBlocking { repository.log(macro.id, "OCR", "OCR.find('${keywordArg.tojstring()}') -> (${match.centerX}, ${match.centerY})") }
                return ocrHitToLua(match)
            }
        })
        ocrTable.set("findAll", object : OneArgFunction() {
            override fun call(keywordArg: LuaValue): LuaValue {
                val frame = ScreenCaptureManager.getCurrentFrame() ?: return LuaTable()
                val (_, hits) = runBlocking { VisionEngine.recognizeText(frame) }
                val all = VisionEngine.findAllKeywords(hits, keywordArg.tojstring(), frame.width, frame.height)
                val out = LuaTable()
                all.forEachIndexed { idx, h -> out.set(idx + 1, ocrHitToLua(h)) }
                return out
            }
        })
        ocrTable.set("findAny", object : OneArgFunction() {
            override fun call(tblArg: LuaValue): LuaValue {
                if (!tblArg.istable()) return LuaValue.NIL
                val frame = ScreenCaptureManager.getCurrentFrame() ?: return LuaValue.NIL
                val keywords = mutableListOf<String>()
                val tbl = tblArg.checktable()
                var i = 1
                while (true) {
                    val v = tbl.get(i)
                    if (v.isnil()) break
                    keywords.add(v.tojstring())
                    i++
                }
                val (_, hits) = runBlocking { VisionEngine.recognizeText(frame) }
                val found = VisionEngine.findAnyKeyword(hits, keywords, frame.width, frame.height) ?: return LuaValue.NIL
                val res = ocrHitToLua(found.second)
                res.set("keyword", found.first)
                runBlocking { repository.log(macro.id, "OCR", "OCR.findAny -> '${found.first}' (${found.second.centerX},${found.second.centerY})") }
                return res
            }
        })
        ocrTable.set("waitFor", object : TwoArgFunction() {
            override fun call(keywordArg: LuaValue, timeoutArg: LuaValue): LuaValue {
                val keyword = keywordArg.tojstring()
                val timeoutMs = timeoutArg.tolong().coerceIn(250L, 30_000L)
                val deadline = System.currentTimeMillis() + timeoutMs
                while (System.currentTimeMillis() < deadline) {
                    val frame = ScreenCaptureManager.getCurrentFrame()
                    if (frame != null) {
                        val (_, hits) = runBlocking { VisionEngine.recognizeText(frame) }
                        val m = VisionEngine.findAllKeywords(hits, keyword, frame.width, frame.height).firstOrNull()
                        if (m != null) return ocrHitToLua(m)
                    }
                    waitRespectingPause(350L, scriptJob)
                }
                return LuaValue.NIL
            }
        })
        globals.set("OCR", ocrTable)

        // Vision (barPercent, screenChanged)
        val visionTable = LuaTable()
        visionTable.set("barPercent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val frame = ScreenCaptureManager.getCurrentFrame() ?: return LuaValue.valueOf(0.0)
                val x1 = args.checkint(1)
                val y1 = args.checkint(2)
                val x2 = args.checkint(3)
                val y2 = args.checkint(4)
                val hex = args.checkjstring(5)
                val tol = if (args.narg() >= 6) args.checkint(6) else 65
                val pct = VisionEngine.readBarPercent(frame, x1, y1, x2, y2, hex, tol)
                return LuaValue.valueOf(pct)
            }
        })
        visionTable.set("screenChanged", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val frame = ScreenCaptureManager.getCurrentFrame() ?: return LuaValue.TRUE
                val threshold = if (args.narg() >= 1) args.checkdouble(1) else 0.03
                val sig = VisionEngine.computeSignature(frame)
                val prev = lastSignature
                lastSignature = sig
                if (prev == null) return LuaValue.TRUE
                return LuaValue.valueOf(VisionEngine.diffRatio(prev, sig) >= threshold)
            }
        })
        globals.set("Vision", visionTable)

        // Device (screenSize, timeHM, inTimeWindow, notify, vibrate)
        val deviceTable = LuaTable()
        deviceTable.set("screenSize", object : ZeroArgFunction() {
            override fun call(): LuaValue {
                val dm = context.resources.displayMetrics
                return LuaTable().apply { set("w", dm.widthPixels); set("h", dm.heightPixels) }
            }
        })
        deviceTable.set("timeHM", object : ZeroArgFunction() {
            override fun call(): LuaValue {
                val cal = Calendar.getInstance()
                val str = String.format(Locale.US, "%02d:%02d", cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
                return LuaValue.valueOf(str)
            }
        })
        deviceTable.set("inTimeWindow", object : TwoArgFunction() {
            override fun call(startArg: LuaValue, endArg: LuaValue): LuaValue {
                val cal = Calendar.getInstance()
                val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
                val startMin = parseMinutes(startArg.tojstring())
                val endMin = parseMinutes(endArg.tojstring())
                val inside = if (startMin <= endMin) {
                    nowMin in startMin..endMin
                } else {
                    nowMin >= startMin || nowMin <= endMin
                }
                return LuaValue.valueOf(inside)
            }
        })
        deviceTable.set("notify", object : TwoArgFunction() {
            override fun call(titleArg: LuaValue, bodyArg: LuaValue): LuaValue {
                MacroForegroundService.postAlertNotification(context, titleArg.tojstring(), bodyArg.tojstring())
                return LuaValue.TRUE
            }
        })
        deviceTable.set("vibrate", object : OneArgFunction() {
            override fun call(msArg: LuaValue): LuaValue {
                val ms = msArg.tolong().coerceIn(15L, 800L)
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                        vm.defaultVibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
                    } else {
                        @Suppress("DEPRECATION")
                        val v = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
                        } else {
                            @Suppress("DEPRECATION")
                            v.vibrate(ms)
                        }
                    }
                }
                return LuaValue.TRUE
            }
        })
        globals.set("Device", deviceTable)

        // Isolated KV store
        val kvTable = LuaTable()
        kvTable.set("get", object : OneArgFunction() {
            override fun call(keyArg: LuaValue): LuaValue {
                val v = runBlocking { repository.getKv(macro.id, keyArg.tojstring()) }
                return if (v != null) LuaValue.valueOf(v) else LuaValue.NIL
            }
        })
        kvTable.set("set", object : TwoArgFunction() {
            override fun call(keyArg: LuaValue, valArg: LuaValue): LuaValue {
                runBlocking { repository.setKv(macro.id, keyArg.tojstring(), valArg.tojstring()) }
                return LuaValue.TRUE
            }
        })
        globals.set("KV", kvTable)

        // Macro.run
        val macroTable = LuaTable()
        macroTable.set("run", object : TwoArgFunction() {
            override fun call(targetArg: LuaValue, bundleArg: LuaValue): LuaValue {
                if (depth >= 3) throw IllegalStateException("Maksimum iç içe makro derinliği (3) aşıldı.")
                val child = runBlocking { repository.getMacroById(targetArg.tojstring()) } ?: return LuaValue.FALSE
                val bundle = Bundle()
                if (bundleArg.istable()) {
                    val tbl = bundleArg.checktable()
                    var k = LuaValue.NIL
                    while (true) {
                        val n = tbl.next(k)
                        k = n.arg1()
                        if (k.isnil()) break
                        bundle.putString(k.tojstring(), n.arg(2).tojstring())
                    }
                }
                runBlocking { repository.log(macro.id, "INFO", "Macro.run -> ${child.name} (Bundle: ${bundle.size()} alan)") }
                startMacro(child, bundle, depth + 1)
                return LuaValue.TRUE
            }
        })
        globals.set("Macro", macroTable)

        // SSRF-guarded Request.get
        val requestTable = LuaTable()
        requestTable.set("get", object : OneArgFunction() {
            override fun call(urlArg: LuaValue): LuaValue {
                var currentUrl = urlArg.tojstring()
                repeat(4) { hop ->
                    val uri = ScriptPolicyGuard.validateOutboundUrl(currentUrl).getOrElse { ex ->
                        RuntimeBus.update { it.copy(policyBlocks = it.policyBlocks + 1) }
                        runBlocking { repository.log(macro.id, "POLICY_BLOCK", ex.message ?: "URL engellendi") }
                        throw SecurityException(ex.message)
                    }
                    val req = Request.Builder().url(uri.toString()).get().build()
                    safeHttpClient.newCall(req).execute().use { resp ->
                        if (resp.isRedirect && hop < 3) {
                            val loc = resp.header("Location") ?: return LuaValue.valueOf("")
                            currentUrl = uri.resolve(loc).toString()
                        } else {
                            return LuaValue.valueOf(resp.body?.string().orEmpty().take(16_384))
                        }
                    }
                }
                throw SecurityException("Çok fazla yönlendirme (redirect) engellendi")
            }
        })
        globals.set("Request", requestTable)

        return globals
    }

    private fun matchToLua(m: TemplateMatchResult): LuaTable = LuaTable().apply {
        set("x", m.x); set("y", m.y); set("score", m.score); set("width", m.width); set("height", m.height)
    }

    private fun ocrHitToLua(h: OcrHit): LuaTable = LuaTable().apply {
        set("text", h.text); set("x", h.centerX); set("y", h.centerY)
        set("left", h.left); set("top", h.top); set("right", h.right); set("bottom", h.bottom)
    }

    private fun parseMinutes(hm: String): Int {
        val parts = hm.trim().split(":")
        val h = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 0
        val m = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        return h * 60 + m
    }

    private fun enforceRateLimit(macroId: String) {
        if (!rateLimiter.tryAcquire()) {
            RuntimeBus.update {
                it.copy(
                    rateLimitHits = it.rateLimitHits + 1,
                    lastEventMessage = "RATE_LIMIT: ${rateLimiter.maxActionsPerSecond} CPS aşıldı!"
                )
            }
            runBlocking { repository.log(macroId, "RATE_LIMIT", "RATE_LIMIT: Saniyede ${rateLimiter.maxActionsPerSecond} aksiyon sınırı aşıldı.") }
            throw IllegalStateException("RATE_LIMIT: Saniyede ${rateLimiter.maxActionsPerSecond} tıklama limiti aşıldı.")
        }
    }
}
