package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class MacroAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        RuntimeBus.update {
            it.copy(
                accessibilityConnected = true,
                lastEventMessage = "AccessibilityService bağlandı"
            )
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        RuntimeBus.update { it.copy(lastWindowPackage = pkg) }
    }

    override fun onInterrupt() {
        RuntimeBus.update { it.copy(lastEventMessage = "AccessibilityService kesintiye uğradı") }
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        RuntimeBus.update {
            it.copy(
                accessibilityConnected = false,
                lastEventMessage = "AccessibilityService kapandı"
            )
        }
    }

    suspend fun dispatchTap(x: Float, y: Float, durationMs: Long = 55L): Boolean {
        val safeDuration = durationMs.coerceIn(15L, 2000L)
        val path = Path().apply {
            moveTo(x.coerceAtLeast(1f), y.coerceAtLeast(1f))
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, safeDuration))
            .build()
        return dispatchGestureSuspend(gesture)
    }

    suspend fun dispatchSwipe(
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        durationMs: Long = 300L
    ): Boolean {
        val safeDuration = durationMs.coerceIn(40L, 4000L)
        val path = Path().apply {
            moveTo(x1.coerceAtLeast(1f), y1.coerceAtLeast(1f))
            lineTo(x2.coerceAtLeast(1f), y2.coerceAtLeast(1f))
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, safeDuration))
            .build()
        return dispatchGestureSuspend(gesture)
    }

    fun findAndClickNodeByText(targetText: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val matches = root.findAccessibilityNodeInfosByText(targetText)
        for (node in matches) {
            if (clickNodeOrParent(node)) return true
        }
        return false
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo?): Boolean {
        var current = node
        var depth = 0
        while (current != null && depth < 6) {
            if (current.isClickable) {
                return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            current = current.parent
            depth++
        }
        return false
    }

    private suspend fun dispatchGestureSuspend(gesture: GestureDescription): Boolean =
        suspendCancellableCoroutine { cont ->
            val dispatched = dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null
            )
            if (!dispatched && cont.isActive) {
                cont.resume(false)
            }
        }

    companion object {
        @Volatile
        var instance: MacroAccessibilityService? = null
            private set

        fun isEnabledInSystemSettings(context: Context): Boolean {
            if (instance != null) return true
            val expected = "${context.packageName}/${MacroAccessibilityService::class.java.name}"
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return enabledServices.split(':').any { it.equals(expected, ignoreCase = true) }
        }
    }
}
