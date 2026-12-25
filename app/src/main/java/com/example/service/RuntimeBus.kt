package com.example.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class RuntimeSnapshot(
    val accessibilityConnected: Boolean = false,
    val mediaProjectionActive: Boolean = false,
    val foregroundServiceRunning: Boolean = false,
    val overlayActive: Boolean = false,
    val activeMacroId: String? = null,
    val activeMacroName: String? = null,
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val isRecording: Boolean = false,
    val recordedStepCount: Int = 0,
    val currentCps: Int = 0,
    val peakCps: Int = 0,
    val maxCpsLimit: Int = 180,
    val totalActionsSent: Long = 0L,
    val rateLimitHits: Int = 0,
    val policyBlocks: Int = 0,
    val lastWindowPackage: String = "—",
    val lastPixelHex: String = "#000000",
    val lastPickedCoord: String = "—",
    val lastOcrPreview: String = "—",
    val memoryUsedMb: Float = 0f,
    val lastEventMessage: String = "Hazır"
)

object RuntimeBus {
    private val _state = MutableStateFlow(RuntimeSnapshot())
    val state: StateFlow<RuntimeSnapshot> = _state.asStateFlow()

    fun update(transform: (RuntimeSnapshot) -> RuntimeSnapshot) {
        _state.update(transform)
    }

    fun refreshMemory() {
        val rt = Runtime.getRuntime()
        val usedBytes = rt.totalMemory() - rt.freeMemory()
        val usedMb = usedBytes / (1024f * 1024f)
        _state.update { it.copy(memoryUsedMb = usedMb) }
    }
}
