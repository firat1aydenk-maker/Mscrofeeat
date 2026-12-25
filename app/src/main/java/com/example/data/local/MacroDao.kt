package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MacroDao {
    @Query("SELECT * FROM macros ORDER BY updatedAt DESC")
    fun observeMacros(): Flow<List<MacroEntity>>

    @Query("SELECT * FROM macros WHERE id = :id LIMIT 1")
    suspend fun getMacroById(id: String): MacroEntity?

    @Query("SELECT COUNT(*) FROM macros")
    suspend fun countMacros(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMacro(macro: MacroEntity)

    @Query("DELETE FROM macros WHERE id = :id")
    suspend fun deleteMacro(id: String)

    @Query("UPDATE macros SET lastStatus = :status, lastRunAt = :runAt WHERE id = :id")
    suspend fun updateMacroStatus(id: String, status: String, runAt: Long)

    // Isolated Key-Value Store per macroId
    @Query("SELECT * FROM macro_kv_entries WHERE macroId = :macroId ORDER BY key ASC")
    fun observeKvForMacro(macroId: String): Flow<List<MacroKvEntryEntity>>

    @Query("SELECT * FROM macro_kv_entries ORDER BY macroId ASC, key ASC")
    fun observeAllKv(): Flow<List<MacroKvEntryEntity>>

    @Query("SELECT * FROM macro_kv_entries WHERE macroId = :macroId AND key = :key LIMIT 1")
    suspend fun getKv(macroId: String, key: String): MacroKvEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertKv(entry: MacroKvEntryEntity)

    @Query("DELETE FROM macro_kv_entries WHERE macroId = :macroId AND key = :key")
    suspend fun deleteKv(macroId: String, key: String)

    @Query("DELETE FROM macro_kv_entries WHERE macroId = :macroId")
    suspend fun clearKvForMacro(macroId: String)

    // Visual templates
    @Query("SELECT * FROM visual_templates ORDER BY createdAt DESC")
    fun observeTemplates(): Flow<List<VisualTemplateEntity>>

    @Query("SELECT * FROM visual_templates WHERE name = :name OR id = :name LIMIT 1")
    suspend fun findTemplateByNameOrId(name: String): VisualTemplateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTemplate(template: VisualTemplateEntity)

    @Query("DELETE FROM visual_templates WHERE id = :id")
    suspend fun deleteTemplate(id: String)

    // Schedule rules
    @Query("SELECT * FROM schedule_rules ORDER BY startTime ASC")
    fun observeSchedules(): Flow<List<ScheduleRuleEntity>>

    @Query("SELECT * FROM schedule_rules WHERE isEnabled = 1")
    suspend fun getEnabledSchedules(): List<ScheduleRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSchedule(rule: ScheduleRuleEntity)

    @Query("DELETE FROM schedule_rules WHERE id = :id")
    suspend fun deleteSchedule(id: String)

    @Query("UPDATE schedule_rules SET isEnabled = :enabled WHERE id = :id")
    suspend fun setScheduleEnabled(id: String, enabled: Boolean)

    @Query("UPDATE schedule_rules SET lastTriggeredAt = :triggeredAt WHERE id = :id")
    suspend fun markScheduleTriggered(id: String, triggeredAt: Long)

    // AI session messages
    @Query("SELECT * FROM ai_session_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC, id ASC")
    fun observeAiMessages(sessionId: String = "default"): Flow<List<AiSessionMessageEntity>>

    @Query("SELECT * FROM ai_session_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC, id ASC")
    suspend fun getAiMessages(sessionId: String = "default"): List<AiSessionMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAiMessage(message: AiSessionMessageEntity): Long

    @Query("DELETE FROM ai_session_messages WHERE sessionId = :sessionId")
    suspend fun clearAiSession(sessionId: String = "default")

    // Logs
    @Query("SELECT * FROM execution_logs ORDER BY timestamp DESC, id DESC LIMIT :limit")
    fun observeRecentLogs(limit: Int = 200): Flow<List<ExecutionLogEntity>>

    @Insert
    suspend fun insertLog(log: ExecutionLogEntity)

    @Query("DELETE FROM execution_logs")
    suspend fun clearLogs()
}
