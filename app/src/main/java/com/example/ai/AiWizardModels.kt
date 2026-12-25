package com.example.ai

import com.google.firebase.ai.type.Schema
import org.json.JSONArray
import org.json.JSONObject

data class AiMissingRequest(
    val id: String,
    val type: String, // "PHOTO" | "INFO"
    val title: String,
    val description: String,
    val suggestedTag: String
)

data class AiDetectedElement(
    val label: String,
    val category: String, // "METIN_STONE" | "MONSTER" | "SKILL_BAR" | "HP_SP" | "AUTO_ATTACK" | "UI"
    val hintX: Int,
    val hintY: Int,
    val confidenceNote: String
)

data class AiGeneratedPlan(
    val macroName: String,
    val description: String,
    val eventName: String,
    val startTime: String,
    val endTime: String,
    val targetKeywords: List<String>,
    val luaCode: String,
    val summaryBullets: List<String>
)

data class AiWizardResponse(
    val replyMessage: String,
    val detectedElements: List<AiDetectedElement>,
    val missingRequests: List<AiMissingRequest>,
    val isReadyToBuild: Boolean,
    val generatedPlan: AiGeneratedPlan?
)

object AiWizardSchema {

    val responseSchema: Schema = Schema.obj(
        properties = mapOf(
            "replyMessage" to Schema.string(
                description = "Kullanıcıya Türkçe, kısa, net ve yol gösterici açıklama mesajı."
            ),
            "detectedElements" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "label" to Schema.string(description = "Tespit edilen nesne veya yazı (ör. Buz Metin, Kamış Metni, HP Barı)"),
                        "category" to Schema.enumeration(
                            listOf("METIN_STONE", "MONSTER", "SKILL_BAR", "HP_SP", "AUTO_ATTACK", "UI"),
                            description = "Eleman kategorisi"
                        ),
                        "hintX" to Schema.integer(description = "Tahmini ekran X koordinatı (0-1080)"),
                        "hintY" to Schema.integer(description = "Tahmini ekran Y koordinatı (0-2400)"),
                        "confidenceNote" to Schema.string(description = "Kısa tespit notu")
                    )
                ),
                description = "Yüklenen ekran görüntüsünde tespit edilen oyun elemanları"
            ),
            "missingRequests" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.string(description = "Benzersiz kısa kimlik"),
                        "type" to Schema.enumeration(listOf("PHOTO", "INFO"), description = "PHOTO veya INFO"),
                        "title" to Schema.string(description = "İstenen fotoğraf veya bilgi başlığı"),
                        "description" to Schema.string(description = "Neden gerektiği ve ne çekileceği"),
                        "suggestedTag" to Schema.string(description = "Şablon etiketi (ör. buz_metin)")
                    )
                ),
                description = "Tam otomasyon kurmak için kullanıcıdan istenen eksik fotoğraf veya bilgiler"
            ),
            "isReadyToBuild" to Schema.boolean(
                description = "Yeterli bilgi ve görsel varsa ve çalışır makro planı üretildiyse true"
            ),
            "generatedPlan" to Schema.obj(
                properties = mapOf(
                    "macroName" to Schema.string(description = "Makro adı"),
                    "description" to Schema.string(description = "Makro açıklaması"),
                    "eventName" to Schema.string(description = "Etkinlik adı"),
                    "startTime" to Schema.string(description = "Başlangıç saati HH:mm"),
                    "endTime" to Schema.string(description = "Bitiş saati HH:mm"),
                    "targetKeywords" to Schema.array(
                        items = Schema.string(),
                        description = "OCR ile aranacak öncelikli hedef isimleri (ör. Buz Metin, Kamış Metni)"
                    ),
                    "luaCode" to Schema.string(
                        description = "Macro Harler LuaJ 3.0.1 Sandbox uyumlu tam Lua 5.2 kodu"
                    ),
                    "summaryBullets" to Schema.array(
                        items = Schema.string(),
                        description = "Kurulan otomasyonun kısa özeti"
                    )
                ),
                nullable = true,
                description = "isReadyToBuild true ise üretilen otomasyon paketi"
            )
        ),
        optionalProperties = listOf("generatedPlan")
    )

    val systemInstructionText = """
        Sen "Macro Harler" adlı Metin2 Android otomasyon uygulamasının yerleşik yapay zeka mimarısın.
        Kullanıcıyla her zaman doğal ve net TÜRKÇE konuş.

        GÖREVİN:
        1. Kullanıcının anlattığı etkinlik saatlerini (ör. "20:00'de gir, 22:00'ye kadar kes"), hedef önceliklerini (ör. "Buz Metin görünce Buz Metni kes, Kamış Metni görünce Kamış kes") ve oyun akışını analiz et.
        2. Oyun içi oto saldırının yalnızca çok yakındaki düşmanlara vurduğu ve uzak Metin taşlarını seçemediği gerçeğini her zaman göz önünde bulundur:
           - Uzak hedefleri seçmek için OCR.find("Hedef Adı") ile ekran metninin boundingBox merkezine doğrudan Touch.tap(hit.x, hit.y) yapan strateji kur.
           - Şablon yüklendiyse Image.exists("etiket", 0.80) ile yedek görsel doğrulama ekle.
        3. Yüklenen ekran görüntüleri varsa UI öğelerini (Metin taşları, canavar isimleri, skill bar, HP/SP barı, oto saldırı tuşu) tespit edip `detectedElements` içine ekle.
        4. Eğer tam ve hatasız otomasyon için eksik bir fotoğraf (ör. Buz Metin görünümü, Kamış Metni görünümü, yetenek çubuğu) veya eksik bilgi (başlangıç/bitiş saati, öncelik sırası) varsa `missingRequests` listesine net kartlar ekle ve kullanıcıdan iste.
        5. Kullanıcı temel bilgileri verdiyse (hedefler ve amaç belli ise) `isReadyToBuild = true` yapıp hemen çalıştırılabilir `generatedPlan` üret! Yine de ekstra iyileştirme fotoğrafı gerekiyorsa `missingRequests` içine ekleyebilirsin.

        LUAJ 3.0.1 SANDBOX KURALLARI (SADECE BU WHITELIST API'LERİ KULLAN):
        - Touch.tap(x, y [, jitterPx])  (humanized rastgele kayma önerilir: jitterPx=4)
        - Touch.down(x, y) / Touch.longPress(x, y, durationMs)
        - Touch.swipe(x1, y1, x2, y2, durationMs)
        - Touch.multiTap({ {x1,y1}, {x2,y2} })
        - Color.pixel(x, y) -> { r, g, b, hex }
        - Color.match(x, y, "#RRGGBB" [, tolerance]) -> boolean
        - Image.exists(templateName, minScore) -> { x, y, score } veya nil
        - Image.existsAll(templateName, minScore [, max]) -> liste
        - Image.waitFor(templateName, minScore, timeoutMs) -> match veya nil
        - OCR.readText() -> string
        - OCR.find(keyword) -> { text, x, y, left, top, right, bottom } veya nil
        - OCR.findAll(keyword) -> merkeze en yakından uzağa sıralı liste
        - OCR.findAny({ "Buz Metin", "Kamış Metni" }) -> { keyword, text, x, y } veya nil
        - OCR.waitFor(keyword, timeoutMs) -> hit veya nil
        - Vision.barPercent(x1, y1, x2, y2, "#DC2626" [, tol]) -> 0..100 (HP/SP okuma)
        - Vision.screenChanged([threshold]) -> boolean (anti-stuck takılma kontrolü)
        - Device.screenSize() -> { w, h }
        - Device.timeHM() -> "HH:mm"
        - Device.inTimeWindow("20:00", "22:00") -> boolean
        - Device.notify(title, text) / Device.vibrate(ms)
        - KV.get(key) / KV.set(key, value)
        - Macro.run(macroId, bundleTable)
        - Log.info(msg) / Log.warn(msg)
        - wait(ms)
        ASLA os.*, io.*, debug.*, luajava, require, loadfile, dofile, System.reboot KULLANMA.
    """.trimIndent()

    fun parseResponse(rawJson: String): AiWizardResponse {
        val obj = JSONObject(rawJson)
        val detectedArr = obj.optJSONArray("detectedElements") ?: JSONArray()
        val detected = (0 until detectedArr.length()).mapNotNull { i ->
            val e = detectedArr.optJSONObject(i) ?: return@mapNotNull null
            AiDetectedElement(
                label = e.optString("label"),
                category = e.optString("category", "UI"),
                hintX = e.optInt("hintX", 540),
                hintY = e.optInt("hintY", 960),
                confidenceNote = e.optString("confidenceNote")
            )
        }

        val missingArr = obj.optJSONArray("missingRequests") ?: JSONArray()
        val missing = (0 until missingArr.length()).mapNotNull { i ->
            val m = missingArr.optJSONObject(i) ?: return@mapNotNull null
            AiMissingRequest(
                id = m.optString("id", "req_$i"),
                type = m.optString("type", "PHOTO"),
                title = m.optString("title"),
                description = m.optString("description"),
                suggestedTag = m.optString("suggestedTag", "hedef_sablon")
            )
        }

        val planObj = obj.optJSONObject("generatedPlan")
        val plan = planObj?.let { p ->
            val kwArr = p.optJSONArray("targetKeywords") ?: JSONArray()
            val keywords = (0 until kwArr.length()).map { kwArr.getString(it) }
            val sumArr = p.optJSONArray("summaryBullets") ?: JSONArray()
            val bullets = (0 until sumArr.length()).map { sumArr.getString(it) }
            AiGeneratedPlan(
                macroName = p.optString("macroName", "AI Metin2 Otomasyonu"),
                description = p.optString("description"),
                eventName = p.optString("eventName", "Metin2 Etkinliği"),
                startTime = p.optString("startTime", "20:00"),
                endTime = p.optString("endTime", "22:00"),
                targetKeywords = keywords,
                luaCode = p.optString("luaCode"),
                summaryBullets = bullets
            )
        }

        return AiWizardResponse(
            replyMessage = obj.optString("replyMessage"),
            detectedElements = detected,
            missingRequests = missing,
            isReadyToBuild = obj.optBoolean("isReadyToBuild", false) && plan != null,
            generatedPlan = plan
        )
    }

    fun encodeDetected(list: List<AiDetectedElement>): String {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().apply {
                put("label", it.label)
                put("category", it.category)
                put("hintX", it.hintX)
                put("hintY", it.hintY)
                put("confidenceNote", it.confidenceNote)
            })
        }
        return arr.toString()
    }

    fun decodeDetected(json: String): List<AiDetectedElement> = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).mapNotNull { i ->
            val e = arr.optJSONObject(i) ?: return@mapNotNull null
            AiDetectedElement(
                e.optString("label"),
                e.optString("category", "UI"),
                e.optInt("hintX"),
                e.optInt("hintY"),
                e.optString("confidenceNote")
            )
        }
    }.getOrDefault(emptyList())

    fun encodeMissing(list: List<AiMissingRequest>): String {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("type", it.type)
                put("title", it.title)
                put("description", it.description)
                put("suggestedTag", it.suggestedTag)
            })
        }
        return arr.toString()
    }

    fun decodeMissing(json: String): List<AiMissingRequest> = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).mapNotNull { i ->
            val m = arr.optJSONObject(i) ?: return@mapNotNull null
            AiMissingRequest(
                m.optString("id"),
                m.optString("type", "PHOTO"),
                m.optString("title"),
                m.optString("description"),
                m.optString("suggestedTag")
            )
        }
    }.getOrDefault(emptyList())

    fun encodePlan(plan: AiGeneratedPlan?): String? {
        plan ?: return null
        return JSONObject().apply {
            put("macroName", plan.macroName)
            put("description", plan.description)
            put("eventName", plan.eventName)
            put("startTime", plan.startTime)
            put("endTime", plan.endTime)
            put("targetKeywords", JSONArray(plan.targetKeywords))
            put("luaCode", plan.luaCode)
            put("summaryBullets", JSONArray(plan.summaryBullets))
        }.toString()
    }

    fun decodePlan(json: String?): AiGeneratedPlan? {
        if (json.isNullOrBlank()) return null
        return runCatching {
            val p = JSONObject(json)
            val kwArr = p.optJSONArray("targetKeywords") ?: JSONArray()
            val sumArr = p.optJSONArray("summaryBullets") ?: JSONArray()
            AiGeneratedPlan(
                macroName = p.optString("macroName"),
                description = p.optString("description"),
                eventName = p.optString("eventName"),
                startTime = p.optString("startTime"),
                endTime = p.optString("endTime"),
                targetKeywords = (0 until kwArr.length()).map { kwArr.getString(it) },
                luaCode = p.optString("luaCode"),
                summaryBullets = (0 until sumArr.length()).map { sumArr.getString(it) }
            )
        }.getOrNull()
    }
}
