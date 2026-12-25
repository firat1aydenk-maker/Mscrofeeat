package com.example.data.local

import com.example.domain.BlockType
import com.example.domain.MacroBlock
import com.example.domain.MacroBlockCompiler
import kotlinx.coroutines.flow.Flow

class MacroRepository(private val dao: MacroDao) {

    val macros: Flow<List<MacroEntity>> = dao.observeMacros()
    val allKv: Flow<List<MacroKvEntryEntity>> = dao.observeAllKv()
    val templates: Flow<List<VisualTemplateEntity>> = dao.observeTemplates()
    val schedules: Flow<List<ScheduleRuleEntity>> = dao.observeSchedules()
    val recentLogs: Flow<List<ExecutionLogEntity>> = dao.observeRecentLogs()

    fun observeKvForMacro(macroId: String): Flow<List<MacroKvEntryEntity>> =
        dao.observeKvForMacro(macroId)

    fun observeAiMessages(sessionId: String = "default"): Flow<List<AiSessionMessageEntity>> =
        dao.observeAiMessages(sessionId)

    suspend fun getAiMessages(sessionId: String = "default"): List<AiSessionMessageEntity> =
        dao.getAiMessages(sessionId)

    suspend fun insertAiMessage(message: AiSessionMessageEntity): Long =
        dao.insertAiMessage(message)

    suspend fun clearAiSession(sessionId: String = "default") =
        dao.clearAiSession(sessionId)

    suspend fun getMacroById(id: String): MacroEntity? = dao.getMacroById(id)
    suspend fun upsertMacro(macro: MacroEntity) = dao.upsertMacro(macro)
    suspend fun deleteMacro(id: String) {
        dao.deleteMacro(id)
        dao.clearKvForMacro(id)
    }

    suspend fun updateMacroStatus(id: String, status: String) =
        dao.updateMacroStatus(id, status, System.currentTimeMillis())

    suspend fun getKv(macroId: String, key: String): String? =
        dao.getKv(macroId, key)?.value

    suspend fun setKv(macroId: String, key: String, value: String, valueType: String = "STRING") =
        dao.upsertKv(MacroKvEntryEntity(macroId, key, value, valueType, System.currentTimeMillis()))

    suspend fun deleteKv(macroId: String, key: String) = dao.deleteKv(macroId, key)

    suspend fun upsertTemplate(template: VisualTemplateEntity) = dao.upsertTemplate(template)
    suspend fun findTemplateByNameOrId(name: String): VisualTemplateEntity? =
        dao.findTemplateByNameOrId(name)

    suspend fun deleteTemplate(id: String) = dao.deleteTemplate(id)

    suspend fun upsertSchedule(rule: ScheduleRuleEntity) = dao.upsertSchedule(rule)
    suspend fun getEnabledSchedules(): List<ScheduleRuleEntity> = dao.getEnabledSchedules()
    suspend fun setScheduleEnabled(id: String, enabled: Boolean) =
        dao.setScheduleEnabled(id, enabled)

    suspend fun markScheduleTriggered(id: String) =
        dao.markScheduleTriggered(id, System.currentTimeMillis())

    suspend fun deleteSchedule(id: String) = dao.deleteSchedule(id)

    suspend fun log(macroId: String, level: String, message: String) {
        dao.insertLog(
            ExecutionLogEntity(
                macroId = macroId,
                level = level,
                message = message,
                timestamp = System.currentTimeMillis()
            )
        )
    }

    suspend fun clearLogs() = dao.clearLogs()

    suspend fun seedStarterTemplatesIfEmpty() {
        if (dao.countMacros() > 0) return

        // 1. OCR Text Recognition (readText) Starter Macro
        val ocrBlocks = listOf(
            MacroBlock(
                id = "ocr_1",
                type = BlockType.SCHEDULE_GUARD,
                title = "Etkinlik Penceresi",
                param1 = "20:00",
                param2 = "22:00"
            ),
            MacroBlock(
                id = "ocr_2",
                type = BlockType.OCR_FIND,
                title = "Buz Metin Ara ve Seç",
                param1 = "Buz Metin"
            ),
            MacroBlock(
                id = "ocr_3",
                type = BlockType.OCR_FIND,
                title = "Kamış Metni Ara ve Seç",
                param1 = "Kamış Metni"
            ),
            MacroBlock(
                id = "ocr_4",
                type = BlockType.ASYNC_WAIT,
                title = "Hedef Kilit Bekleme",
                param1 = "850"
            ),
            MacroBlock(
                id = "ocr_5",
                type = BlockType.KV_SET,
                title = "Son Hedefi Kaydet",
                param1 = "last_mode",
                param2 = "OCR_REMOTE_SELECT"
            )
        )
        val ocrLua = """
            -- Metin2 OCR Uzak Hedef Seçici (readText + boundingBox)
            -- Oto saldırının seçemediği uzak Metin taşlarını yazısından bulur
            local targets = { "Buz Metin", "Kamış Metni" }
            local rawText = OCR.readText()
            Log.info("OCR tarama çıktısı: " .. string.sub(rawText, 1, 80))

            for _, target in ipairs(targets) do
                local hit = OCR.find(target)
                if hit ~= nil then
                    Log.info("Uzak hedef bulundu: " .. target .. " (" .. hit.x .. "," .. hit.y .. ")")
                    Touch.tap(hit.x, hit.y)
                    KV.set("last_target", target)
                    KV.set("hit_count", tostring((tonumber(KV.get("hit_count") or "0") or 0) + 1))
                    wait(900)
                    break
                end
            end
            wait(500)
        """.trimIndent()

        // 2. Skill & Key Rotation (async wait) Starter Macro
        val rotationBlocks = listOf(
            MacroBlock(
                id = "rot_1",
                type = BlockType.LOG_MESSAGE,
                title = "Döngü Başlat",
                param1 = "Yetenek rotasyonu çalışıyor"
            ),
            MacroBlock(
                id = "rot_2",
                type = BlockType.TOUCH_TAP,
                title = "Yetenek Slot 1",
                param1 = "860",
                param2 = "940"
            ),
            MacroBlock(
                id = "rot_3",
                type = BlockType.ASYNC_WAIT,
                title = "Asenkron Soğuma Bekle",
                param1 = "650"
            ),
            MacroBlock(
                id = "rot_4",
                type = BlockType.TOUCH_TAP,
                title = "Yetenek Slot 2",
                param1 = "940",
                param2 = "860"
            ),
            MacroBlock(
                id = "rot_5",
                type = BlockType.ASYNC_WAIT,
                title = "Animasyon Bekle",
                param1 = "1200"
            )
        )
        val rotationLua = """
            -- Metin2 Yetenek ve Tuş Döngüsü (Async Event Loop wait)
            -- Thread.sleep yerine iptal edilebilir Coroutine kuyruğu kullanır
            local cycle = tonumber(KV.get("cycle") or "0") or 0
            local slots = {
                { name = "Hava Kılıcı", x = 860, y = 940, cd = 650 },
                { name = "Kılıç Çevirme", x = 940, y = 860, cd = 1100 },
                { name = "Hamle", x = 990, y = 780, cd = 700 }
            }

            for i = 1, 2 do
                cycle = cycle + 1
                for _, skill in ipairs(slots) do
                    Log.info("Yetenek: " .. skill.name .. " [Tur " .. cycle .. "]")
                    Touch.tap(skill.x, skill.y)
                    wait(skill.cd)
                end
                KV.set("cycle", tostring(cycle))
            end
            Log.info("Yetenek rotasyonu tamamlandı. Toplam tur: " .. cycle)
        """.trimIndent()

        // 3. Visual Template Matching (mScore) Starter Macro
        val templateBlocks = listOf(
            MacroBlock(
                id = "tpl_1",
                type = BlockType.TEMPLATE_EXISTS,
                title = "Hedef Taş Şablonu Ara",
                param1 = "metin_tasi",
                param2 = "0.82"
            ),
            MacroBlock(
                id = "tpl_2",
                type = BlockType.PIXEL_CHECK,
                title = "HP Bar Piksel Kontrol",
                param1 = "140",
                param2 = "72",
                param3 = "#DC2626"
            ),
            MacroBlock(
                id = "tpl_3",
                type = BlockType.ASYNC_WAIT,
                title = "Tarama Aralığı",
                param1 = "700"
            )
        )
        val templateLua = """
            -- Görsel Şablon Eşleştirme (Sliding Window + mScore)
            local minScore = 0.82
            local match = Image.exists("metin_tasi", minScore)
            if match ~= nil then
                Log.info("Şablon eşleşti skor=" .. string.format("%.2f", match.score))
                Touch.tap(match.x, match.y)
                KV.set("last_score", string.format("%.2f", match.score))
            else
                Log.info("Hedef şablon bulunamadı (mScore >= " .. minScore .. ")")
            end
            local px = Color.pixel(140, 72)
            Log.info("HP piksel örneği: " .. px.hex)
            wait(700)
        """.trimIndent()

        val now = System.currentTimeMillis()
        dao.upsertMacro(
            MacroEntity(
                id = "tpl_ocr_target",
                name = "OCR Metin Okuma (readText)",
                description = "Ekranda 'Buz Metin' veya 'Kamış Metni' yazılarını okuyup oto saldırının seçemediği uzak taşlara tıklar.",
                category = "OCR",
                sourceType = "TEMPLATE",
                blocksJson = MacroBlockCompiler.toJson(ocrBlocks),
                luaCode = ocrLua,
                createdAt = now - 3000,
                updatedAt = now - 1000
            )
        )
        dao.upsertMacro(
            MacroEntity(
                id = "tpl_skill_rotation",
                name = "Yetenek ve Tuş Döngüsü",
                description = "Async Event Loop wait() kuyruğu ile arayüzü dondurmadan yetenek rotasyonu çalıştırır.",
                category = "ROTATION",
                sourceType = "TEMPLATE",
                blocksJson = MacroBlockCompiler.toJson(rotationBlocks),
                luaCode = rotationLua,
                createdAt = now - 2000,
                updatedAt = now - 2000
            )
        )
        dao.upsertMacro(
            MacroEntity(
                id = "tpl_mscore_match",
                name = "Görsel Şablon Eşleştirme (mScore)",
                description = "Kaydırmalı pencere taraması ve mScore eşiğiyle hedef şablonu arayıp piksel durumu kontrol eder.",
                category = "TEMPLATE",
                sourceType = "TEMPLATE",
                blocksJson = MacroBlockCompiler.toJson(templateBlocks),
                luaCode = templateLua,
                createdAt = now - 1000,
                updatedAt = now - 3000
            )
        )

        // Seed isolated KV samples
        dao.upsertKv(MacroKvEntryEntity("tpl_ocr_target", "target_list", "Buz Metin,Kamış Metni", "STRING"))
        dao.upsertKv(MacroKvEntryEntity("tpl_ocr_target", "hit_count", "0", "NUMBER"))
        dao.upsertKv(MacroKvEntryEntity("tpl_skill_rotation", "cycle", "0", "NUMBER"))
        dao.upsertKv(MacroKvEntryEntity("tpl_mscore_match", "min_score", "0.82", "NUMBER"))

        // Seed starter event schedule
        dao.upsertSchedule(
            ScheduleRuleEntity(
                id = "sched_buz_metin",
                macroId = "tpl_ocr_target",
                eventName = "Buz & Kamış Metin Etkinliği",
                startTime = "20:00",
                endTime = "22:00",
                daysCsv = "1,2,3,4,5,6,7",
                targetKeywordsCsv = "Buz Metin,Kamış Metni",
                isEnabled = true
            )
        )

        dao.insertLog(
            ExecutionLogEntity(
                macroId = "SYSTEM",
                level = "INFO",
                message = "Macro Harler hazır. Metin2 şablonları ve ScriptPolicyGuard yüklendi."
            )
        )
    }

    suspend fun ensureMasterPresetExists() {
        val masterId = "tpl_full_autofarm_master"
        if (dao.getMacroById(masterId) != null) return
        val masterBlocks = listOf(
            MacroBlock(type = BlockType.SCHEDULE_GUARD, title = "Etkinlik Saat Kontrol", param1 = "20:00", param2 = "23:59"),
            MacroBlock(type = BlockType.OCR_FIND, title = "Öncelikli Hedef (Buz/Kamış)", param1 = "Buz Metin"),
            MacroBlock(type = BlockType.PIXEL_CHECK, title = "HP Bar % Kontrol", param1 = "80", param2 = "72", param3 = "#DC2626"),
            MacroBlock(type = BlockType.ASYNC_WAIT, title = "Döngü Bekle", param1 = "800")
        )
        val masterLua = """
            -- Macro Harler TAM OTOMASYON ŞABLONU
            -- HP/SP izleme + Çoklu OCR öncelikli uzak hedef seçimi + Anti-Stuck kamera dönüşü
            local targets = { "Buz Metin", "Kamış Metni", "Kıskançlık Metni" }
            local stuckCount = tonumber(KV.get("stuck_count") or "0") or 0

            if not Device.inTimeWindow("00:00", "23:59") then
                Log.info("Etkinlik saati bekleniyor: " .. Device.timeHM())
                wait(5000)
                return
            end

            -- 1. HP Bar Kontrolü (düşükse iksir slotuna humanized bas)
            local hp = Vision.barPercent(60, 72, 320, 72, "#DC2626", 75)
            Log.info("HP Bar: %" .. string.format("%.0f", hp))
            if hp > 0 and hp < 45 then
                Log.warn("HP düşük! Kırmızı iksir basılıyor...")
                Touch.tap(110, 960, 6)
                wait(250)
            end

            -- 2. Uzaktaki hedefi OCR öncelik sırası ve merkeze en yakın kuralıyla seç
            local hit = OCR.findAny(targets)
            if hit ~= nil then
                Log.info("Hedef seçildi [" .. hit.keyword .. "] (" .. hit.x .. "," .. hit.y .. ")")
                Touch.tap(hit.x, hit.y, 4)
                KV.set("last_target", hit.keyword)
                Device.vibrate(30)
                stuckCount = 0
                wait(1200)
            else
                -- 3. Şablon yedeği
                local m = Image.exists("metin_tasi", 0.80)
                if m ~= nil then
                    Log.info("Şablon eşleşti skor=" .. string.format("%.2f", m.score))
                    Touch.tap(m.x, m.y, 4)
                    stuckCount = 0
                    wait(1000)
                end
            end

            -- 4. Anti-Stuck: ekran değişmiyorsa kamerayı kaydırıp yeni alan tara
            if not Vision.screenChanged(0.025) then
                stuckCount = stuckCount + 1
                Log.warn("Anti-Stuck tetiklendi (" .. stuckCount .. ")")
                if stuckCount >= 3 then
                    local sz = Device.screenSize()
                    Touch.swipe(sz.w * 0.65, sz.h * 0.45, sz.w * 0.30, sz.h * 0.45, 380)
                    Device.notify("Macro Harler", "Anti-Stuck kamera döndürüldü")
                    stuckCount = 0
                end
            end
            KV.set("stuck_count", tostring(stuckCount))
            wait(550)
        """.trimIndent()

        dao.upsertMacro(
            MacroEntity(
                id = masterId,
                name = "Tam Oto Farm (HP/SP + Anti-Stuck)",
                description = "Uzak Buz/Kamış Metin seçimi, HP bar iksir kontrolü, zaman penceresi ve takılma kurtarma (Anti-Stuck) içeren tam sürüm şablonu.",
                category = "OCR",
                sourceType = "MASTER",
                blocksJson = MacroBlockCompiler.toJson(masterBlocks),
                luaCode = masterLua,
                createdAt = System.currentTimeMillis()
            )
        )
        dao.upsertKv(MacroKvEntryEntity(masterId, "stuck_count", "0", "NUMBER"))
    }
}
