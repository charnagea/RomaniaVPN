package com.charnagea.romaniavpn

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.wireguard.android.backend.BackendException
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.BadConfigException
import com.wireguard.config.Config
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** The imported server. [label] is null for files that don't name it. */
data class Server(val label: String?)

class VpnController(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store = ServerStore(context)
    private val ipCheck = IpCheck(context)
    private val backend by lazy { GoBackend(context) }
    private val switching = Mutex()
    private var job: Job? = null
    @Volatile private var lastCheck = 0L
    @Volatile private var current: Config? = null

    private val _status = MutableStateFlow<Status>(Status.Off)
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _server = MutableStateFlow<Server?>(null)
    val server: StateFlow<Server?> = _server.asStateFlow()

    /** False until the saved server has been read, so the setup steps don't flash on start. */
    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private val tunnel = object : Tunnel {
        override fun getName() = "Romania"

        // Also called when Android ends the VPN, for example because another VPN app took over.
        override fun onStateChange(newState: Tunnel.State) {
            if (newState == Tunnel.State.DOWN && _status.value !is Status.Connecting) {
                job?.cancel()
                _status.value = Status.Off
            }
        }
    }

    init {
        // Android's "Always-on VPN" setting starts the service by itself, for example after a restart.
        GoBackend.setAlwaysOnCallback { connect() }
        scope.launch {
            _server.value = loadChecked()?.let { Server(it.label) }
            _ready.value = true
        }
    }

    /** Saves a server file. Returns the reason if it can't be used, or null if it was saved. */
    fun import(raw: String): String? {
        val checked = when (val result = ServerFile.check(raw)) {
            is ServerFile.Result.Rejected -> return result.why
            is ServerFile.Result.Ok -> result
        }
        try {
            parse(checked.text)
        } catch (e: BadConfigException) {
            Log.w(TAG, "Bad server file: ${e.section} ${e.location} ${e.reason}")
            return "This file is damaged (${e.location.getName().ifEmpty { "layout" }}). Download it again."
        }
        store.save(checked.text)
        _server.value = Server(checked.label)
        if (_status.value.isUp) connect() else _status.value = Status.Off
        return null
    }

    @Synchronized
    fun connect() {
        job?.cancel()
        _status.value = Status.Connecting
        job = scope.launch {
            try {
                val config = loadChecked()?.let { parse(it.text) }
                if (config == null) {
                    _status.value = Status.Failed("Add a server file first.")
                    return@launch
                }
                switching.withLock { backend.setState(tunnel, Tunnel.State.UP, config) }
                current = config
                ensureActive()
                watch(config)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't connect", e)
                _status.value = Status.Failed(explain(e))
            }
        }
    }

    @Synchronized
    fun disconnect() {
        job?.cancel()
        job = scope.launch {
            switching.withLock { backend.setState(tunnel, Tunnel.State.DOWN, null) }
            _status.value = Status.Off
        }
    }

    /** Looks again when the app is reopened, in case the server died or the address changed since. */
    @Synchronized
    fun recheck() {
        val config = current ?: return
        if (_status.value !is Status.On || SystemClock.elapsedRealtime() - lastCheck < 60_000) return
        job?.cancel()
        job = scope.launch { watch(config) }
    }

    /**
     * WireGuard says "up" as soon as the tunnel exists, even if the server is dead. So this waits for a real
     * reply, then asks which address and country the outside world sees.
     */
    private suspend fun watch(config: Config) = coroutineScope {
        // WireGuard stays silent until there is something to send. This request is also what wakes it up.
        launch {
            var unanswered = 0
            while (unanswered < 6) {
                val seen = runInterruptible { ipCheck.throughVpn() }
                lastCheck = SystemClock.elapsedRealtime()
                if (seen != null) {
                    _status.value = Status.On(seen)
                    return@launch
                }
                if (answering(config)) unanswered++
                delay(if (_status.value is Status.Connecting) 500 else 5_000)
            }
        }
        if (withTimeoutOrNull(15_000) { waitForAnswer(config) } == null) {
            _status.value = Status.NoAnswer
            waitForAnswer(config)
        }
        _status.update { if (it is Status.On) it else Status.On(null) }
    }

    private suspend fun waitForAnswer(config: Config) {
        while (!answering(config)) delay(if (_status.value is Status.NoAnswer) 2_000 else 250)
    }

    /** A live server renews its handshake at least every three minutes while there is traffic. */
    private fun answering(config: Config): Boolean {
        val stats = backend.getStatistics(tunnel)
        val oldest = System.currentTimeMillis() - 180_000
        return config.peers.any { (stats.peer(it.publicKey)?.latestHandshakeEpochMillis ?: 0) > oldest }
    }

    private fun loadChecked() = store.load()?.let { ServerFile.check(it) as? ServerFile.Result.Ok }

    private fun parse(text: String): Config = Config.parse(text.reader().buffered())

    private fun explain(e: Exception): String = when ((e as? BackendException)?.reason) {
        BackendException.Reason.VPN_NOT_AUTHORIZED -> "Android hasn't allowed this app to make a VPN yet. Tap the button again and accept."
        BackendException.Reason.DNS_RESOLUTION_FAILURE -> "Couldn't find the server. Check that the phone is online."
        else -> "Couldn't start the VPN. Tap to try again."
    }

    private companion object {
        const val TAG = "RomaniaVPN"
    }
}
