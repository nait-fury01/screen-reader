package com.fury.screenreader

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

class ScreenReaderAccessibilityService : AccessibilityService() {
    private val mainHandler = Handler(Looper.getMainLooper())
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

        if (debugOverlayEnabled) mainHandler.postDelayed(refreshOverlay, OVERLAY_REFRESH_DELAY_MS)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (debugOverlayEnabled) {
            mainHandler.removeCallbacks(refreshOverlay)
            mainHandler.postDelayed(refreshOverlay, OVERLAY_REFRESH_DELAY_MS)
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        removeOverlay()
        if (activeService === this) activeService = null
        super.onDestroy()
    }

    private fun copyCurrentScreen(): CopyRequestResult {
        val root = rootForRequestedCopy() ?: run {
            return CopyRequestResult.NO_ACCESSIBLE_TEXT
        }
        val snapshot = AccessibilityTreeReader.capture(root)
        if (debugOverlayEnabled) showOverlay(snapshot.nodes)

        val selectedNodes = ScreenCopyStrategyCatalog.select(snapshot)?.textNodes
            ?: snapshot.nodes.map(AccessibilityNodeSnapshot::accessibleText)
        if (selectedNodes.none { it.isNotBlank() }) return CopyRequestResult.NO_ACCESSIBLE_TEXT

        return if (copyToClipboard(selectedNodes)) {
            CopyRequestResult.COPIED
        } else {
            CopyRequestResult.CLIPBOARD_UNAVAILABLE
        }
    }

    private fun rootForRequestedCopy(): AccessibilityNodeInfo? {
        val activeRoot = rootInActiveWindow
        val activePackage = activeRoot?.packageName?.toString()
        if (activeRoot != null && activePackage != SYSTEM_UI_PACKAGE) return activeRoot

        val targetRoot = windows.firstNotNullOfOrNull { window ->
            val candidate = window.root ?: return@firstNotNullOfOrNull null
            if (candidate.packageName?.toString() == ScreenCopyStrategyCatalog.BETTER_APP_PACKAGE) {
                candidate
            } else {
                candidate.recycle()
                null
            }
        }
        return if (targetRoot != null) {
            activeRoot?.recycle()
            targetRoot
        } else {
            activeRoot
        }
    }

    private fun copyToClipboard(textNodes: List<String>): Boolean {
        val items = textNodes.map(String::trim).filter(String::isNotEmpty)
        if (items.isEmpty()) return false
        val clipboard = getSystemService(ClipboardManager::class.java) ?: run {
            Toast.makeText(this, "Could not access the clipboard.", Toast.LENGTH_SHORT).show()
            return false
        }
        val clip = ClipData.newPlainText("Screen text", items.first())
        items.drop(1).forEach { text -> clip.addItem(ClipData.Item(text)) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        return try {
            clipboard.setPrimaryClip(clip)
            Toast.makeText(this, "Screen text copied to clipboard.", Toast.LENGTH_SHORT).show()
            true
        } catch (_: RuntimeException) {
            Toast.makeText(this, "Could not copy screen text.", Toast.LENGTH_SHORT).show()
            false
        }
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

    enum class CopyRequestResult {
        COPIED,
        NO_ACCESSIBLE_TEXT,
        CLIPBOARD_UNAVAILABLE,
        SERVICE_UNAVAILABLE,
    }

    companion object {
        const val PREFERENCES_NAME = "screen_reader_preferences"
        const val PREFERENCE_DEBUG_OVERLAY = "debug_overlay_enabled"

        private const val OVERLAY_REFRESH_DELAY_MS = 180L
        private const val SYSTEM_UI_PACKAGE = "com.android.systemui"

        @Volatile
        private var activeService: ScreenReaderAccessibilityService? = null

        fun requestCopyNow(): CopyRequestResult =
            activeService?.copyCurrentScreen() ?: CopyRequestResult.SERVICE_UNAVAILABLE

        fun setDebugOverlayEnabled(enabled: Boolean) {
            activeService?.setDebugOverlay(enabled)
        }
    }
}
