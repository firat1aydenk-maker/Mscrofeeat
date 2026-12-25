package com.example.domain

import com.example.data.local.MacroEntity
import org.json.JSONObject
import java.util.UUID

object MacroBackupCodec {

    fun exportMacroJson(macro: MacroEntity): String {
        return JSONObject().apply {
            put("format", "macro_harler_v1")
            put("name", macro.name)
            put("description", macro.description)
            put("category", macro.category)
            put("maxCps", macro.maxCps)
            put("blocksJson", macro.blocksJson)
            put("luaCode", macro.luaCode)
        }.toString(2)
    }

    fun importMacroJson(rawJson: String): Result<MacroEntity> {
        return runCatching {
            val obj = JSONObject(rawJson.trim())
            val name = obj.optString("name").ifBlank { throw IllegalArgumentException("Makro adı bulunamadı.") }
            val luaCode = obj.optString("luaCode")
            val blocksJson = obj.optString("blocksJson", "[]")
            val category = obj.optString("category", "AI_CUSTOM")
            val maxCps = obj.optInt("maxCps", 180).coerceIn(10, 180)
            MacroEntity(
                id = "imp_${UUID.randomUUID().toString().take(8)}",
                name = name,
                description = obj.optString("description", "JSON ile içe aktarıldı"),
                category = category,
                sourceType = "IMPORTED",
                blocksJson = blocksJson,
                luaCode = luaCode,
                maxCps = maxCps
            )
        }
    }
}
