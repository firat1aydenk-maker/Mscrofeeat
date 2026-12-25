package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "macros")
data class MacroEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val category: String, // "OCR", "ROTATION", "TEMPLATE", "AI_CUSTOM"
    val sourceType: String, // "TEMPLATE", "USER", "AI_GENERATED"
    val blocksJson: String,
    val luaCode: String,
    val maxCps: Int = 180,
    val lastStatus: String = "HAZIR", // "HAZIR", "ÇALIŞIYOR", "DURDURULDU", "HATA"
    val lastRunAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "macro_kv_entries",
    primaryKeys = ["macroId", "key"],
    indices = [Index(value = ["macroId"])]
)
data class MacroKvEntryEntity(
    val macroId: String,
    val key: String,
    val value: String,
    val valueType: String = "STRING", // "STRING", "NUMBER", "BOOLEAN", "JSON"
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "visual_templates")
data class VisualTemplateEntity(
    @PrimaryKey val id: String,
    val name: String,
    val tag: String,
    val imagePath: String,
    val minScore: Float = 0.82f,
    val roiX: Int = 0,
    val roiY: Int = 0,
    val roiWidth: Int = 0,
    val roiHeight: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "schedule_rules")
data class ScheduleRuleEntity(
    @PrimaryKey val id: String,
    val macroId: String,
    val eventName: String,
    val startTime: String, // "HH:mm"
    val endTime: String,   // "HH:mm"
    val daysCsv: String,   // "1,2,3,4,5,6,7"
    val targetKeywordsCsv: String, // "Buz Metin,Kamış Metni"
    val isEnabled: Boolean = true,
    val lastTriggeredAt: Long = 0L
)

@Entity(tableName = "ai_session_messages")
data class AiSessionMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String = "default",
    val role: String, // "USER", "MODEL", "SYSTEM"
    val text: String,
    val imagePath: String? = null,
    val imageLabel: String? = null,
    val modelUsed: String? = null,
    val detectedElementsJson: String = "[]",
    val missingRequestsJson: String = "[]",
    val generatedPlanJson: String? = null,
    val isReadyToBuild: Boolean = false,
    val latencyMs: Long = 0L,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "execution_logs")
data class ExecutionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val macroId: String,
    val level: String, // "INFO", "MATCH", "OCR", "AI", "SCHEDULE", "WARN", "RATE_LIMIT", "POLICY_BLOCK", "ERROR"
    val message: String,
    val timestamp: Long = System.currentTimeMillis()
)
