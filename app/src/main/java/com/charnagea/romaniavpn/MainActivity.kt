package com.charnagea.romaniavpn

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val vpn get() = (application as App).vpn
    private var note by mutableStateOf<Note?>(null)

    private val askForVpn = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) vpn.connect()
        else note = Note("Android needs your OK before this app can change your IP. If no question appeared, another VPN is set to always on.", isError = true)
    }

    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importFrom(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        setContent {
            val status by vpn.status.collectAsStateWithLifecycle()
            val server by vpn.server.collectAsStateWithLifecycle()
            val ready by vpn.ready.collectAsStateWithLifecycle()
            AppTheme {
                if (ready) {
                    MainScreen(
                        status = status,
                        server = server,
                        note = note,
                        onToggle = ::toggle,
                        onPickFile = { note = null; pickFile.launch(arrayOf("*/*")) },
                        onOpenProton = { open(Intent(Intent.ACTION_VIEW, PROTON_DOWNLOADS.toUri())) },
                        onOpenVpnSettings = { open(Intent(Settings.ACTION_VPN_SETTINGS)) },
                    )
                }
            }
        }
        if (savedInstanceState == null) handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        vpn.recheck()
    }

    private fun handle(intent: Intent) {
        if (intent.action == ACTION_CONNECT && !vpn.status.value.isUp) start()
    }

    private fun toggle() {
        note = null
        if (vpn.status.value.isUp) vpn.disconnect() else start()
    }

    /** Android shows its own permission question the first time. */
    private fun start() {
        val question = VpnService.prepare(this)
        if (question == null) vpn.connect() else askForVpn.launch(question)
    }

    private fun importFrom(uri: Uri) {
        lifecycleScope.launch {
            val problem = withContext(Dispatchers.IO) {
                try {
                    val text = contentResolver.openInputStream(uri)?.use { stream ->
                        // A server file is under 1 KB. The limit keeps a wrong pick, like a video, from being read whole.
                        val buffer = ByteArray(MAX_FILE)
                        var size = 0
                        while (size < buffer.size) {
                            val read = stream.read(buffer, size, buffer.size - size)
                            if (read < 0) break
                            size += read
                        }
                        String(buffer, 0, size)
                    }
                    if (text == null) "Couldn't open that file." else vpn.import(text)
                } catch (_: Exception) {
                    "Couldn't open that file."
                }
            }
            note = if (problem != null) Note(problem, isError = true)
            else Note("Server added. You can delete the file from Downloads now.", isError = false)
        }
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            note = Note("There's no app on this phone that can open that.", isError = true)
        }
    }

    companion object {
        const val ACTION_CONNECT = "com.charnagea.romaniavpn.CONNECT"
        private const val PROTON_DOWNLOADS = "https://account.protonvpn.com/downloads"
        private const val MAX_FILE = 64 * 1024
    }
}
