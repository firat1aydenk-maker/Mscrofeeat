package com.example.domain

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class BlockType(val label: String, val badge: String) {
    OCR_FIND("OCR Metin Bul", "OCR"),
    TEMPLATE_EXISTS("Görsel Şablon Ara", "mScore"),
    TOUCH_TAP("Koordinata Tıkla", "TAP"),
    ASYNC_WAIT("Asenkron Bekle", "WAIT"),
    PIXEL_CHECK("Piksel Renk Kontrol", "RGB"),
    KV_SET("KV Veri Yaz", "KV"),
    SCHEDULE_GUARD("Saat Koşulu", "TIME"),
    MACRO_RUN("Alt Makro Çağır", "RUN"),
    LOG_MESSAGE("Konsola Yaz", "LOG")
}

data class MacroBlock(
    val id: String = UUID.randomUUID().toString().take(8),
    val type: BlockType,
    val title: String,
    val param1: String = "",
    val param2: String = "",
    val param3: String = ""
)

object MacroBlockCompiler {

    fun toJson(blocks: List<MacroBlock>): String {
        val arr = JSONArray()
        blocks.forEach { block ->
            arr.put(
                JSONObject().apply {
                    put("id", block.id)
                    put("type", block.type.name)
                    put("title", block.title)
                    put("param1", block.param1)
                    put("param2", block.param2)
                    put("param3", block.param3)
                }
            )
        }
        return arr.toString(2)
    }

    fun fromJson(json: String): List<MacroBlock> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val type = runCatching { BlockType.valueOf(obj.optString("type")) }.getOrNull()
                    ?: return@mapNotNull null
                MacroBlock(
                    id = obj.optString("id", UUID.randomUUID().toString().take(8)),
                    type = type,
                    title = obj.optString("title", type.label),
                    param1 = obj.optString("param1"),
                    param2 = obj.optString("param2"),
                    param3 = obj.optString("param3")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun compileToLua(macroName: String, blocks: List<MacroBlock>): String {
        val sb = StringBuilder()
        sb.appendLine("-- Macro Harler Derlenmiş Lua 5.2 Betiği: $macroName")
        sb.appendLine("-- ScriptPolicyGuard Sandbox Uyumlu")
        sb.appendLine("Log.info(\"Makro başlatıldı: $macroName\")")
        sb.appendLine()

        blocks.forEachIndexed { idx, block ->
            sb.appendLine("-- [${idx + 1}] ${block.title}")
            when (block.type) {
                BlockType.OCR_FIND -> {
                    val target = escapeLua(block.param1.ifBlank { "Buz Metin" })
                    sb.appendLine("local hit = OCR.find(\"$target\")")
                    sb.appendLine("if hit ~= nil then")
                    sb.appendLine("    Log.info(\"OCR bulundu: $target -> (\" .. hit.x .. \", \" .. hit.y .. \")\")")
                    sb.appendLine("    Touch.tap(hit.x, hit.y)")
                    sb.appendLine("    KV.set(\"last_target\", \"$target\")")
                    sb.appendLine("end")
                }
                BlockType.TEMPLATE_EXISTS -> {
                    val tpl = escapeLua(block.param1.ifBlank { "metin_tasi" })
                    val score = block.param2.toDoubleOrNull() ?: 0.82
                    sb.appendLine("local match = Image.exists(\"$tpl\", $score)")
                    sb.appendLine("if match ~= nil then")
                    sb.appendLine("    Log.info(\"Şablon eşleşti: $tpl skor=\" .. string.format(\"%.2f\", match.score))")
                    sb.appendLine("    Touch.tap(match.x, match.y)")
                    sb.appendLine("end")
                }
                BlockType.TOUCH_TAP -> {
                    val x = block.param1.toIntOrNull() ?: 540
                    val y = block.param2.toIntOrNull() ?: 960
                    sb.appendLine("Touch.tap($x, $y)")
                }
                BlockType.ASYNC_WAIT -> {
                    val ms = block.param1.toLongOrNull() ?: 750L
                    sb.appendLine("wait($ms)")
                }
                BlockType.PIXEL_CHECK -> {
                    val x = block.param1.toIntOrNull() ?: 120
                    val y = block.param2.toIntOrNull() ?: 180
                    val expectedHex = escapeLua(block.param3.ifBlank { "#E11D48" })
                    sb.appendLine("local c = Color.pixel($x, $y)")
                    sb.appendLine("Log.info(\"Piksel ($x,$y) RGB=\" .. c.hex .. \" hedef=$expectedHex\")")
                }
                BlockType.KV_SET -> {
                    val k = escapeLua(block.param1.ifBlank { "state" })
                    val v = escapeLua(block.param2.ifBlank { "active" })
                    sb.appendLine("KV.set(\"$k\", \"$v\")")
                }
                BlockType.SCHEDULE_GUARD -> {
                    val start = escapeLua(block.param1.ifBlank { "20:00" })
                    val end = escapeLua(block.param2.ifBlank { "22:00" })
                    sb.appendLine("Log.info(\"Etkinlik zaman penceresi: $start - $end\")")
                }
                BlockType.MACRO_RUN -> {
                    val childId = escapeLua(block.param1.ifBlank { "skill_rotation" })
                    val payload = escapeLua(block.param2.ifBlank { "target=metin" })
                    sb.appendLine("Macro.run(\"$childId\", { bundle = \"$payload\" })")
                }
                BlockType.LOG_MESSAGE -> {
                    val msg = escapeLua(block.param1.ifBlank { "Adım tamamlandı" })
                    sb.appendLine("Log.info(\"$msg\")")
                }
            }
            sb.appendLine()
        }

        sb.appendLine("Log.info(\"Döngü tamamlandı.\")")
        return sb.toString().trimEnd()
    }

    private fun escapeLua(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")
}
