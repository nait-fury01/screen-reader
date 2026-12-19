package com.fury.screenreader

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityButtonController
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.pm.ApplicationInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.util.Log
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
    private var buttonController: AccessibilityButtonController? = null
    private var accessibilityButtonCallback: AccessibilityButtonController.AccessibilityButtonCallback? = null

    private val refreshOverlay = Runnable { refreshOverlayFromActiveWindow() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeService = this
        windowManager = getSystemService(WindowManager::class.java)
        debugOverlayEnabled = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
            .getBoolean(PREFERENCE_DEBUG_OVERLAY, false)
        Log.i(LOG_TAG, "Accessibility service connected")
        registerAccessibilityButtonCallback()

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
        accessibilityButtonCallback?.let { callback ->
            buttonController?.unregisterAccessibilityButtonCallback(callback)
        }
        accessibilityButtonCallback = null
        buttonController = null
        removeOverlay()
        if (activeService === this) activeService = null
        super.onDestroy()
    }

    private fun copyCurrentScreen(trigger: CopyTrigger): CopyRequestResult {
        Log.i(LOG_TAG, "Copy requested; trigger=${trigger.logName}")
        val root = rootForRequestedCopy() ?: run {
            Log.w(LOG_TAG, "No accessibility root available; trigger=${trigger.logName}")
            return reportCopyResult(
                trigger,
                CopyRequestResult.NO_ACCESSIBLE_TEXT,
                "No accessible text found to copy.",
            )
        }
        val rootPackage = root.packageName?.toString()
        val snapshot = AccessibilityTreeReader.capture(root)
        if (debugOverlayEnabled) showOverlay(snapshot.nodes)

        if (isDebuggableBuild()) logAccessibleTextNodes(snapshot)
        val selection = ScreenCopyStrategyCatalog.select(snapshot)
        val items = selection?.textNodes
            ?.map(String::trim)
            ?.filter(String::isNotEmpty)
            .orEmpty()
        Log.i(
            LOG_TAG,
            "Captured package=$rootPackage visibleNodes=${snapshot.nodes.size} " +
                "selectedNodes=${items.size} strategy=${selection?.screenType ?: "none"}",
        )
        if (selection == null) {
            Log.w(LOG_TAG, "No configured strategy matched; nothing copied; trigger=${trigger.logName}")
            return reportCopyResult(
                trigger,
                CopyRequestResult.NO_MATCHING_STRATEGY,
                "No configured text fields matched this screen.",
            )
        }
        if (items.isEmpty()) {
            Log.w(LOG_TAG, "No copyable text items; trigger=${trigger.logName}")
            return reportCopyResult(
                trigger,
                CopyRequestResult.NO_ACCESSIBLE_TEXT,
                "No accessible text found to copy.",
            )
        }

        val copiedText = items.joinToString(separator = "\n")
        if (isDebuggableBuild()) Log.d(LOG_TAG, "Selected clipboard text:\n$copiedText")
        if (!copyToClipboard(copiedText)) {
            Log.e(LOG_TAG, "Clipboard write failed; trigger=${trigger.logName} lines=${items.size}")
            return reportCopyResult(
                trigger,
                CopyRequestResult.CLIPBOARD_UNAVAILABLE,
                "Copy failed. Clipboard unavailable.",
            )
        }

        Log.i(LOG_TAG, "Clipboard write succeeded; trigger=${trigger.logName} lines=${items.size}")
        return reportCopyResult(
            trigger,
            CopyRequestResult.COPIED,
            "Screen text copied to clipboard.",
        )
    }

    private fun logAccessibleTextNodes(snapshot: AccessibilityScreenSnapshot) {
        snapshot.nodes.forEachIndexed { index, node ->
            if (node.accessibleText.isNotBlank()) {
                Log.d(
                    LOG_TAG,
                    "node[$index] package=${node.packageName} class=${node.className} " +
                        "id=${node.resourceId ?: "none"} text=${node.accessibleText}",
                )
            }
        }
    }

    private fun isDebuggableBuild(): Boolean =
        (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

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

    private fun copyToClipboard(text: String): Boolean {
        val clipboard = getSystemService(ClipboardManager::class.java) ?: run {
            Log.e(LOG_TAG, "Clipboard service unavailable")
            return false
        }
        if (text.isBlank()) return false
        val clip = ClipData.newPlainText("Screen text", text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        return try {
            clipboard.setPrimaryClip(clip)
            true
        } catch (exception: RuntimeException) {
            Log.e(LOG_TAG, "Clipboard write threw ${exception.javaClass.simpleName}")
            false
        }
    }

    private fun reportCopyResult(
        trigger: CopyTrigger,
        result: CopyRequestResult,
        message: String,
    ): CopyRequestResult {
        if (trigger.showToast) Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        Log.i(LOG_TAG, "Copy result=${result.name} trigger=${trigger.logName}")
        return result
    }

    private fun registerAccessibilityButtonCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            Log.i(LOG_TAG, "Accessibility button is unavailable before Android 8.0")
            return
        }

        val controller = accessibilityButtonController
        if (controller == null) {
            Log.w(LOG_TAG, "Accessibility button controller unavailable")
            return
        }
        buttonController = controller
        Log.i(LOG_TAG, "Accessibility button available=${controller.isAccessibilityButtonAvailable}")

        val callback = object : AccessibilityButtonController.AccessibilityButtonCallback() {
            override fun onClicked(controller: AccessibilityButtonController) {
                Log.i(LOG_TAG, "Accessibility button clicked")
                copyCurrentScreen(CopyTrigger.ACCESSIBILITY_BUTTON)
            }

            override fun onAvailabilityChanged(
                controller: AccessibilityButtonController,
                available: Boolean,
            ) {
                Log.i(LOG_TAG, "Accessibility button availability changed: $available")
            }
        }
        accessibilityButtonCallback = callback
        controller.registerAccessibilityButtonCallback(callback, mainHandler)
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
        NO_MATCHING_STRATEGY,
        CLIPBOARD_UNAVAILABLE,
        SERVICE_UNAVAILABLE,
    }

    enum class CopyTrigger(val logName: String, val showToast: Boolean) {
        APP_BUTTON("app_button", false),
        QUICK_SETTINGS_TILE("quick_settings_tile", true),
        ACCESSIBILITY_BUTTON("accessibility_button", true),
    }

    companion object {
        const val PREFERENCES_NAME = "screen_reader_preferences"
        const val PREFERENCE_DEBUG_OVERLAY = "debug_overlay_enabled"

        private const val LOG_TAG = "ScreenTextCopier"
        private const val OVERLAY_REFRESH_DELAY_MS = 180L
        private const val SYSTEM_UI_PACKAGE = "com.android.systemui"

        @Volatile
        private var activeService: ScreenReaderAccessibilityService? = null

        fun requestCopyNow(trigger: CopyTrigger): CopyRequestResult {
            val service = activeService
            if (service == null) {
                Log.w(LOG_TAG, "Copy request received while service is unavailable; trigger=${trigger.logName}")
                return CopyRequestResult.SERVICE_UNAVAILABLE
            }
            return service.copyCurrentScreen(trigger)
        }

        fun setDebugOverlayEnabled(enabled: Boolean) {
            activeService?.setDebugOverlay(enabled)
        }
    }
}
