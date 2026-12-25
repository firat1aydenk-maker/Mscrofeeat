package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.macroHarlerPrefs by preferencesDataStore(name = "macro_harler_settings")

data class AppSettings(
    val stickyModelId: String = "gemini-4-hydrogen",
    val modelOrderCsv: String = "gemini-4-hydrogen,gemini-3.8-flash,gemini-3.5-flash-lite",
    val disabledModelsCsv: String = "",
    val hudEnabled: Boolean = true,
    val hudOpacity: Float = 0.9f,
    val globalMaxCps: Int = 180,
    val schedulerEnabled: Boolean = true
)

class PreferencesStore(private val context: Context) {

    private object Keys {
        val STICKY_MODEL_ID = stringPreferencesKey("sticky_model_id")
        val MODEL_ORDER = stringPreferencesKey("model_order_csv")
        val DISABLED_MODELS = stringPreferencesKey("disabled_models_csv")
        val HUD_ENABLED = booleanPreferencesKey("hud_enabled")
        val HUD_OPACITY = intPreferencesKey("hud_opacity_pct")
        val GLOBAL_MAX_CPS = intPreferencesKey("global_max_cps")
        val SCHEDULER_ENABLED = booleanPreferencesKey("scheduler_enabled")
    }

    val settingsFlow: Flow<AppSettings> = context.macroHarlerPrefs.data.map { prefs ->
        AppSettings(
            stickyModelId = prefs[Keys.STICKY_MODEL_ID] ?: "gemini-4-hydrogen",
            modelOrderCsv = prefs[Keys.MODEL_ORDER]
                ?: "gemini-4-hydrogen,gemini-3.8-flash,gemini-3.5-flash-lite",
            disabledModelsCsv = prefs[Keys.DISABLED_MODELS] ?: "",
            hudEnabled = prefs[Keys.HUD_ENABLED] ?: true,
            hudOpacity = (prefs[Keys.HUD_OPACITY] ?: 90) / 100f,
            globalMaxCps = prefs[Keys.GLOBAL_MAX_CPS] ?: 180,
            schedulerEnabled = prefs[Keys.SCHEDULER_ENABLED] ?: true
        )
    }

    suspend fun setStickyModel(modelId: String) {
        context.macroHarlerPrefs.edit { it[Keys.STICKY_MODEL_ID] = modelId }
    }

    suspend fun setModelOrder(orderCsv: String) {
        context.macroHarlerPrefs.edit { it[Keys.MODEL_ORDER] = orderCsv }
    }

    suspend fun setDisabledModels(disabledCsv: String) {
        context.macroHarlerPrefs.edit { it[Keys.DISABLED_MODELS] = disabledCsv }
    }

    suspend fun setHudEnabled(enabled: Boolean) {
        context.macroHarlerPrefs.edit { it[Keys.HUD_ENABLED] = enabled }
    }

    suspend fun setHudOpacity(opacity: Float) {
        context.macroHarlerPrefs.edit {
            it[Keys.HUD_OPACITY] = (opacity.coerceIn(0.35f, 1.0f) * 100).toInt()
        }
    }

    suspend fun setGlobalMaxCps(maxCps: Int) {
        context.macroHarlerPrefs.edit {
            it[Keys.GLOBAL_MAX_CPS] = maxCps.coerceIn(10, 180)
        }
    }

    suspend fun setSchedulerEnabled(enabled: Boolean) {
        context.macroHarlerPrefs.edit { it[Keys.SCHEDULER_ENABLED] = enabled }
    }
}
