package com.fury.screenreader

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    private var serviceEnabled by mutableStateOf(false)
    private var debugOverlayEnabled by mutableStateOf(false)
    private var message by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra(EXTRA_SERVICE_NEEDED, false)) {
            message = "Enable the Screen Reader accessibility service, then try the tile again."
        }

        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    ScreenReaderHome(
                        serviceEnabled = serviceEnabled,
                        debugOverlayEnabled = debugOverlayEnabled,
                        message = message,
                        onOpenAccessibilitySettings = {
                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        },
                        onReadScreen = ::readScreen,
                        onAddTile = ::requestTile,
                        onDebugOverlayChange = ::setDebugOverlay,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        serviceEnabled = AccessibilityServiceState.isEnabled(this)
        debugOverlayEnabled = getSharedPreferences(
            ScreenReaderAccessibilityService.PREFERENCES_NAME,
            MODE_PRIVATE,
        ).getBoolean(ScreenReaderAccessibilityService.PREFERENCE_DEBUG_OVERLAY, false)
    }

    private fun readScreen() {
        message = when (ScreenReaderAccessibilityService.requestReadNow()) {
            ScreenReaderAccessibilityService.ReadRequestResult.SPOKEN -> "Reading the visible accessibility text."
            ScreenReaderAccessibilityService.ReadRequestResult.NO_ACCESSIBLE_TEXT ->
                getString(R.string.no_accessible_text)
            ScreenReaderAccessibilityService.ReadRequestResult.SERVICE_UNAVAILABLE ->
                "Turn on the Screen Reader accessibility service first."
        }
    }

    private fun setDebugOverlay(enabled: Boolean) {
        debugOverlayEnabled = enabled
        getSharedPreferences(ScreenReaderAccessibilityService.PREFERENCES_NAME, MODE_PRIVATE)
            .edit()
            .putBoolean(ScreenReaderAccessibilityService.PREFERENCE_DEBUG_OVERLAY, enabled)
            .apply()
        ScreenReaderAccessibilityService.setDebugOverlayEnabled(enabled)
        if (enabled && !serviceEnabled) {
            message = "Turn on the accessibility service to show node bounds."
        } else if (enabled) {
            message = "Node bounds overlay enabled."
        } else {
            message = "Node bounds overlay disabled."
        }
    }

    private fun requestTile() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            message = "Open Quick Settings, choose Edit, and add the Read screen tile."
            return
        }

        val statusBar = getSystemService(StatusBarManager::class.java)
        if (statusBar == null) {
            message = "Open Quick Settings, choose Edit, and add the Read screen tile."
            return
        }

        statusBar.requestAddTileService(
            ComponentName(this, ReadScreenTileService::class.java),
            getString(R.string.tile_label),
            Icon.createWithResource(this, R.drawable.ic_read_screen),
            mainExecutor,
        ) { result ->
            message = when (result) {
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Read screen tile added."
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "Read screen tile is already added."
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> "Tile was not added. You can add it from Quick Settings edit mode."
                else -> "Android could not add the tile right now. Try Quick Settings edit mode."
            }
        }
    }

    companion object {
        const val EXTRA_SERVICE_NEEDED = "com.fury.screenreader.SERVICE_NEEDED"
    }
}

@androidx.compose.runtime.Composable
private fun ScreenReaderHome(
    serviceEnabled: Boolean,
    debugOverlayEnabled: Boolean,
    message: String,
    onOpenAccessibilitySettings: () -> Unit,
    onReadScreen: () -> Unit,
    onAddTile: () -> Unit,
    onDebugOverlayChange: (Boolean) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Screen Reader", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Read text exposed by the active screen's Android accessibility tree. No OCR is used.",
            style = MaterialTheme.typography.bodyLarge,
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Accessibility service", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (serviceEnabled) "Enabled" else "Not enabled yet",
                    color = if (serviceEnabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
                Text(
                    "Android requires you to turn this service on in Settings. It speaks only when you press Read screen or use the tile.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onOpenAccessibilitySettings,
                ) {
                    Text(if (serviceEnabled) "Manage accessibility service" else "Enable accessibility service")
                }
            }
        }

        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = onReadScreen,
        ) {
            Text("Read this screen now")
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Quick Settings", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Add the Read screen tile to trigger reading while another app is open.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onAddTile,
                ) {
                    Text("Add Quick Settings tile")
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Debug node bounds", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "Draw an outline around nodes reported by the accessibility tree.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Switch(
                    checked = debugOverlayEnabled,
                    onCheckedChange = onDebugOverlayChange,
                )
            }
        }

        if (message.isNotBlank()) {
            Text(message, style = MaterialTheme.typography.bodyMedium)
        }

        Text(
            "Screen text is read on-device and not saved by this app. Speech uses the device's selected text-to-speech engine.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
