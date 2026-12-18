package com.fury.screenreader

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import java.util.Locale

class ScreenReaderAccessibilityService : AccessibilityService() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: String? = null
    private var debugOverlayEnabled = false
    private var overlayView: NodeBoundsOverlayView? = null
    private var windowManager: WindowManager? = null

    private val refreshOverlay = Runnable { refreshOverlayFromActiveWindow() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeService = this
        windowManager = getSystemService(WindowManager::class.java)
        debugOverlayEnabled = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
            .getBoolean(PREFERENCE_DEBUG_OVERLAY, false)

        textToSpeech = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                textToSpeech?.setLanguage(Locale.getDefault())
                ttsReady = true
                pendingSpeech?.let(::speak)
                pendingSpeech = null
            }
        }

        if (debugOverlayEnabled) mainHandler.postDelayed(refreshOverlay, OVERLAY_REFRESH_DELAY_MS)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (debugOverlayEnabled) {
            mainHandler.removeCallbacks(refreshOverlay)
            mainHandler.postDelayed(refreshOverlay, OVERLAY_REFRESH_DELAY_MS)
        }
    }

    override fun onInterrupt() {
        textToSpeech?.stop()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        removeOverlay()
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
        if (activeService === this) activeService = null
        super.onDestroy()
    }

    private fun readCurrentScreen(): ReadRequestResult {
        val root = rootInActiveWindow ?: run {
            speak(getString(R.string.no_accessible_text))
            return ReadRequestResult.NO_ACCESSIBLE_TEXT
        }
        val snapshot = AccessibilityTreeReader.capture(root)
        if (debugOverlayEnabled) showOverlay(snapshot.nodes)

        if (snapshot.spokenText.isBlank()) {
            speak(getString(R.string.no_accessible_text))
            return ReadRequestResult.NO_ACCESSIBLE_TEXT
        }

        speak(snapshot.spokenText)
        return ReadRequestResult.SPOKEN
    }

    private fun speak(text: String) {
        if (!ttsReady) {
            pendingSpeech = text
            return
        }

        val chunks = splitForSpeech(text, TextToSpeech.getMaxSpeechInputLength())
        chunks.forEachIndexed { index, chunk ->
            val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            textToSpeech?.speak(chunk, queueMode, null, "$SPEECH_UTTERANCE_ID-$index")
        }
    }

    private fun splitForSpeech(text: String, maxLength: Int): List<String> {
        val chunks = mutableListOf<String>()
        var remaining = text.trim()
        while (remaining.length > maxLength) {
            val whitespace = remaining.lastIndexOf(' ', maxLength)
            val splitAt = if (whitespace > 0) whitespace else maxLength
            chunks += remaining.substring(0, splitAt).trim()
            remaining = remaining.substring(splitAt).trimStart()
        }
        if (remaining.isNotEmpty()) chunks += remaining
        return chunks
    }

    private fun setDebugOverlay(enabled: Boolean) {
        debugOverlayEnabled = enabled
        if (enabled) {
            mainHandler.removeCallbacks(refreshOverlay)
            mainHandler.post(refreshOverlay)
        } else {
            mainHandler.removeCallbacks(refreshOverlay)
            removeOverlay()
        }
    }

    private fun refreshOverlayFromActiveWindow() {
        if (!debugOverlayEnabled) return
        val root = rootInActiveWindow
        if (root == null) {
            showOverlay(emptyList())
        } else {
            showOverlay(AccessibilityTreeReader.capture(root).nodes)
        }
    }

    private fun showOverlay(nodes: List<AccessibilityNodeSnapshot>) {
        if (!debugOverlayEnabled) return
        val manager = windowManager ?: return
        val view = overlayView ?: runCatching {
            NodeBoundsOverlayView(this).also { newView ->
                val parameters = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    title = "Accessibility node bounds"
                }
                manager.addView(newView, parameters)
                overlayView = newView
            }
        }.getOrNull() ?: return
        view.showNodes(nodes)
    }

    private fun removeOverlay() {
        val view = overlayView ?: return
        overlayView = null
        runCatching { windowManager?.removeView(view) }
    }

    enum class ReadRequestResult {
        SPOKEN,
        NO_ACCESSIBLE_TEXT,
        SERVICE_UNAVAILABLE,
    }

    companion object {
        const val PREFERENCES_NAME = "screen_reader_preferences"
        const val PREFERENCE_DEBUG_OVERLAY = "debug_overlay_enabled"

        private const val SPEECH_UTTERANCE_ID = "screen_reader_current_screen"
        private const val OVERLAY_REFRESH_DELAY_MS = 180L

        @Volatile
        private var activeService: ScreenReaderAccessibilityService? = null

        fun requestReadNow(): ReadRequestResult =
            activeService?.readCurrentScreen() ?: ReadRequestResult.SERVICE_UNAVAILABLE

        fun setDebugOverlayEnabled(enabled: Boolean) {
            activeService?.setDebugOverlay(enabled)
        }
    }
}
