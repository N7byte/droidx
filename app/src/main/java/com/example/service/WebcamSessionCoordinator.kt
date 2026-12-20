package com.example.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.camera.CameraController
import com.example.camera.DeviceHealthTelemetry
import com.example.camera.DeviceTelemetryMonitor
import com.example.connection.BluetoothCompanionManager
import com.example.connection.ConnectionMode
import com.example.connection.DiscoveredPc
import com.example.connection.SignalingClient
import com.example.connection.SignalingListener
import com.example.connection.StreamConnectionState
import com.example.connection.UsbTunnelServer
import com.example.connection.WifiDiscoveryManager
import com.example.data.AppDatabase
import com.example.data.AppSettings
import com.example.data.ConnectionHistoryEntity
import com.example.data.ConnectionHistoryRepository
import com.example.data.PairedDeviceEntity
import com.example.data.SettingsRepository
import com.example.data.TransportPreference
import com.example.protocol.IceCandidatePayload
import com.example.protocol.ProtocolConstants
import com.example.protocol.QrPairingPayload
import com.example.protocol.RemoteControlPayload
import com.example.protocol.SdpPayload
import com.example.protocol.StreamConfigPayload
import com.example.protocol.TelemetryPayload
import com.example.webrtc.WebRtcEngine
import com.example.webrtc.WebRtcSignalingBridge
import com.example.webrtc.WebRtcStats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class WebcamUiBanner(
    val message: String,
    val isWarning: Boolean = false
)

data class SessionRuntimeState(
    val mode: ConnectionMode = ConnectionMode.WIFI,
    val connectionState: StreamConnectionState = StreamConnectionState.IDLE,
    val connectedPcName: String = "",
    val targetHost: String = "",
    val targetPort: Int = ProtocolConstants.DEFAULT_WS_PORT,
    val pairingToken: String = "",
    val sessionDurationSeconds: Long = 0L,
    val statusDetail: String = "Select a PC or tap Start Webcam",
    val banner: WebcamUiBanner? = null
)

object WebcamSessionHolder {
    @Volatile
    var coordinatorOrNull: WebcamSessionCoordinator? = null
        private set

    fun getOrCreate(context: Context): WebcamSessionCoordinator {
        return coordinatorOrNull ?: synchronized(this) {
            coordinatorOrNull ?: WebcamSessionCoordinator(context.applicationContext).also {
                coordinatorOrNull = it
            }
        }
    }
}

/**
 * Central application-scoped coordinator orchestrating CameraX, WebRTC, Wi-Fi NSD/WebSocket,
 * USB ADB Tunnel, Bluetooth Companion, DataStore settings, Room history, and ForegroundService.
 */
class WebcamSessionCoordinator(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val settingsRepository = SettingsRepository(appContext)
    private val database = AppDatabase.getInstance(appContext)
    val historyRepository = ConnectionHistoryRepository(database.webcamDao())

    val cameraController = CameraController(appContext)
    val telemetryMonitor = DeviceTelemetryMonitor(appContext)
    val wifiDiscovery = WifiDiscoveryManager(appContext, scope)
    val usbTunnelServer = UsbTunnelServer(appContext, scope)
    val bluetoothManager = BluetoothCompanionManager(appContext, scope)
    val webRtcEngine = WebRtcEngine(appContext, scope)

    val settings: StateFlow<AppSettings> = settingsRepository.settingsFlow
        .stateIn(scope, SharingStarted.Eagerly, AppSettings())

    val pairedDevices: StateFlow<List<PairedDeviceEntity>> = historyRepository.pairedDevices
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val historyEntries: StateFlow<List<ConnectionHistoryEntity>> = historyRepository.history
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val webRtcStats: StateFlow<WebRtcStats> = webRtcEngine.stats
    val deviceHealth: StateFlow<DeviceHealthTelemetry> = telemetryMonitor.telemetry

    private val _session = MutableStateFlow(SessionRuntimeState())
    val session: StateFlow<SessionRuntimeState> = _session.asStateFlow()

    private var signalingClient: SignalingClient? = null
    private var timerJob: Job? = null
    private var sessionStartedAtMs: Long = 0L
    private var lastTelemetrySentMs: Long = 0L

    init {
        telemetryMonitor.start()
        setupFramePipeline()
        setupUsbCallbacks()
        setupBluetoothCallbacks()
        observeSettingsSync()
    }

    private fun observeSettingsSync() {
        scope.launch {
            settings.collect { s ->
                cameraController.setMirrorVideo(s.mirrorVideo)
                cameraController.setRotationDegrees(s.rotationDegrees)
                cameraController.setBackgroundBlur(s.backgroundBlur)
                cameraController.setMicEnabled(s.micEnabledByDefault)
                cameraController.updateStreamConfig(s.resolutionPreset, s.frameRate.fps)
                webRtcEngine.setAudioEnabled(s.micEnabledByDefault)
                val mappedMode = when (s.preferredTransport) {
                    TransportPreference.WIFI -> ConnectionMode.WIFI
                    TransportPreference.USB -> ConnectionMode.USB
                    TransportPreference.BLUETOOTH -> ConnectionMode.BLUETOOTH
                }
                if (_session.value.connectionState == StreamConnectionState.IDLE) {
                    _session.update { it.copy(mode = mappedMode) }
                }
            }
        }
        scope.launch {
            deviceHealth.collect { health ->
                webRtcEngine.updateThermalAdaptation(health.temperatureCelsius)
            }
        }
    }

    private fun setupFramePipeline() {
        cameraController.setFrameListener { imageProxy ->
            val camState = cameraController.state.value
            val rt = _session.value
            val sendUsbJpeg = rt.connectionState == StreamConnectionState.STREAMING &&
                rt.mode == ConnectionMode.USB &&
                usbTunnelServer.status.value.desktopConnected

            webRtcEngine.pushCameraFrame(
                imageProxy = imageProxy,
                mirror = camState.mirrorVideo,
                extraRotationDegrees = camState.rotationDegrees,
                backgroundBlur = camState.backgroundBlur,
                usbJpegConsumer = if (sendUsbJpeg) { bytes ->
                    usbTunnelServer.sendVideoJpegFrame(bytes)
                } else null
            )

            val now = System.currentTimeMillis()
            if (rt.connectionState == StreamConnectionState.STREAMING && now - lastTelemetrySentMs > 2000L) {
                lastTelemetrySentMs = now
                pushLiveTelemetry()
            }
        }
    }

    private fun setupUsbCallbacks() {
        usbTunnelServer.setCallbacks(
            onRemoteControl = { handleRemoteControl(it) },
            onClientStateChanged = { connected ->
                if (connected && _session.value.mode == ConnectionMode.USB) {
                    onStreamingEstablished("Windows PC (USB ADB)", "127.0.0.1", ProtocolConstants.USB_ADB_PORT)
                } else if (!connected && _session.value.mode == ConnectionMode.USB &&
                    _session.value.connectionState == StreamConnectionState.STREAMING
                ) {
                    _session.update {
                        it.copy(
                            connectionState = StreamConnectionState.RECONNECTING,
                            statusDetail = "USB ADB tunnel interrupted — waiting for desktop"
                        )
                    }
                }
            }
        )
    }

    private fun setupBluetoothCallbacks() {
        bluetoothManager.setCallbacks(
            onHandshake = { hs ->
                _session.update {
                    it.copy(
                        banner = WebcamUiBanner(
                            "Bluetooth paired with ${hs.pcName}. Switch to Wi-Fi (${hs.wifiIp}) or USB for HD video.",
                            isWarning = false
                        ),
                        targetHost = hs.wifiIp,
                        targetPort = hs.wsPort,
                        pairingToken = hs.pairingToken,
                        connectedPcName = hs.pcName
                    )
                }
            },
            onRemoteCommand = { handleRemoteControl(it) }
        )
    }

    fun selectMode(mode: ConnectionMode) {
        _session.update { it.copy(mode = mode) }
        scope.launch {
            val pref = when (mode) {
                ConnectionMode.WIFI -> TransportPreference.WIFI
                ConnectionMode.USB -> TransportPreference.USB
                ConnectionMode.BLUETOOTH -> TransportPreference.BLUETOOTH
            }
            settingsRepository.updatePreferredTransport(pref)
        }
        if (mode == ConnectionMode.USB) {
            usbTunnelServer.startServer()
        } else if (mode == ConnectionMode.WIFI) {
            wifiDiscovery.startDiscovery()
        }
    }

    fun dismissBanner() {
        _session.update { it.copy(banner = null) }
    }

    fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun connectWithQr(payload: QrPairingPayload) {
        _session.update {
            it.copy(
                mode = ConnectionMode.WIFI,
                targetHost = payload.host,
                targetPort = payload.port,
                pairingToken = payload.token,
                connectedPcName = payload.pcName
            )
        }
        startWifiStream(payload.host, payload.port, payload.token, payload.pcName)
    }

    fun connectToDiscoveredPc(pc: DiscoveredPc, tokenOverride: String = "") {
        val token = tokenOverride.ifBlank { pc.pairingToken }
        _session.update {
            it.copy(
                mode = ConnectionMode.WIFI,
                targetHost = pc.hostIp,
                targetPort = pc.port,
                pairingToken = token,
                connectedPcName = pc.name
            )
        }
        startWifiStream(pc.hostIp, pc.port, token, pc.name)
    }

    fun connectManualIp(host: String, port: Int, token: String, pcName: String = "Windows PC"): Boolean {
        val cleanHost = host.trim()
        if (cleanHost.isBlank()) {
            _session.update { it.copy(banner = WebcamUiBanner("Enter a valid Windows PC IP address", true)) }
            return false
        }
        if (port !in 1..65535) {
            _session.update { it.copy(banner = WebcamUiBanner("Enter a valid port between 1 and 65535", true)) }
            return false
        }
        startWifiStream(cleanHost, port, token.trim(), pcName.ifBlank { cleanHost })
        return true
    }

    fun startPrimaryWebcamAction() {
        val current = _session.value
        if (current.connectionState == StreamConnectionState.STREAMING ||
            current.connectionState == StreamConnectionState.CONNECTING ||
            current.connectionState == StreamConnectionState.RECONNECTING
        ) {
            stopWebcam()
            return
        }

        when (current.mode) {
            ConnectionMode.WIFI -> {
                val host = current.targetHost.ifBlank {
                    wifiDiscovery.discoveredPcs.value.firstOrNull()?.hostIp
                        ?: pairedDevices.value.firstOrNull()?.hostIp.orEmpty()
                }
                val pcName = current.connectedPcName.ifBlank {
                    wifiDiscovery.discoveredPcs.value.firstOrNull()?.name
                        ?: pairedDevices.value.firstOrNull()?.pcName
                        ?: "Windows PC"
                }
                val port = current.targetPort.takeIf { it > 0 } ?: ProtocolConstants.DEFAULT_WS_PORT
                if (host.isBlank()) {
                    _session.update {
                        it.copy(
                            connectionState = StreamConnectionState.DISCOVERING,
                            statusDetail = "Scanning Wi-Fi for DroidCamX Desktop…",
                            banner = WebcamUiBanner(
                                "No PC selected yet. Open Connect to scan QR or enter PC IP.",
                                isWarning = true
                            )
                        )
                    }
                    wifiDiscovery.startDiscovery()
                } else {
                    startWifiStream(host, port, current.pairingToken, pcName)
                }
            }

            ConnectionMode.USB -> {
                startUsbStream()
            }

            ConnectionMode.BLUETOOTH -> {
                _session.update {
                    it.copy(
                        banner = WebcamUiBanner(
                            "Bluetooth handles discovery & remote control only. Switching to Wi-Fi or USB is recommended for HD video.",
                            isWarning = true
                        )
                    )
                }
                val btPeer = bluetoothManager.connectedPeer.value
                if (btPeer?.discoveredWifiIp != null) {
                    _session.update { it.copy(mode = ConnectionMode.WIFI) }
                    startWifiStream(
                        host = btPeer.discoveredWifiIp,
                        port = btPeer.discoveredWsPort ?: ProtocolConstants.DEFAULT_WS_PORT,
                        token = current.pairingToken,
                        pcName = btPeer.name
                    )
                }
            }
        }
    }

    fun startUsbStream() {
        usbTunnelServer.startServer()
        if (!hasCameraPermission()) {
            _session.update {
                it.copy(
                    mode = ConnectionMode.USB,
                    connectionState = StreamConnectionState.IDLE,
                    connectedPcName = "Windows PC (USB ADB)",
                    targetHost = "127.0.0.1",
                    targetPort = ProtocolConstants.USB_ADB_PORT,
                    statusDetail = "Grant camera permission to start USB webcam",
                    banner = WebcamUiBanner("Allow Camera access in Studio before starting USB stream.", true)
                )
            }
            return
        }
        _session.update {
            it.copy(
                mode = ConnectionMode.USB,
                connectionState = if (usbTunnelServer.status.value.desktopConnected) {
                    StreamConnectionState.STREAMING
                } else {
                    StreamConnectionState.CONNECTING
                },
                connectedPcName = "Windows PC (USB ADB)",
                targetHost = "127.0.0.1",
                targetPort = ProtocolConstants.USB_ADB_PORT,
                statusDetail = if (usbTunnelServer.status.value.desktopConnected) {
                    "USB ADB streaming active"
                } else {
                    "USB listener ready on port ${ProtocolConstants.USB_ADB_PORT} — waiting for Windows ADB forward"
                }
            )
        }
        WebcamForegroundService.start(appContext, "USB Webcam Ready (ADB :${ProtocolConstants.USB_ADB_PORT})")
        if (usbTunnelServer.status.value.desktopConnected) {
            onStreamingEstablished("Windows PC (USB ADB)", "127.0.0.1", ProtocolConstants.USB_ADB_PORT)
        }
    }

    private fun startWifiStream(host: String, port: Int, token: String, pcName: String) {
        signalingClient?.disconnect()
        if (!hasCameraPermission()) {
            _session.update {
                it.copy(
                    mode = ConnectionMode.WIFI,
                    connectionState = StreamConnectionState.IDLE,
                    targetHost = host,
                    targetPort = port,
                    pairingToken = token,
                    connectedPcName = pcName,
                    statusDetail = "PC paired ($pcName) — grant camera access to stream",
                    banner = WebcamUiBanner("PC saved! Grant Camera permission in Studio and tap Start Webcam.", true)
                )
            }
            return
        }
        _session.update {
            it.copy(
                mode = ConnectionMode.WIFI,
                connectionState = StreamConnectionState.CONNECTING,
                targetHost = host,
                targetPort = port,
                pairingToken = token,
                connectedPcName = pcName,
                statusDetail = "Connecting to $pcName ($host:$port)…"
            )
        }

        WebcamForegroundService.start(appContext, "Connecting to $pcName…")

        val client = SignalingClient(scope, object : SignalingListener {
            override fun onAuthenticated(sessionId: String, serverName: String, preferredCodec: String) {
                val cfg = settings.value
                val resolvedName = serverName.ifBlank { pcName }
                _session.update {
                    it.copy(
                        connectionState = StreamConnectionState.CONNECTING,
                        connectedPcName = resolvedName,
                        statusDetail = "Negotiating WebRTC ($preferredCodec)…",
                        banner = null
                    )
                }
                val streamCfg = StreamConfigPayload(
                    width = cfg.resolutionPreset.width,
                    height = cfg.resolutionPreset.height,
                    fps = cfg.frameRate.fps,
                    codec = cfg.codecPreference.mimeName,
                    maxBitrateKbps = cfg.resolutionPreset.defaultBitrateKbps,
                    audioEnabled = cameraController.state.value.micEnabled,
                    mirror = cameraController.state.value.mirrorVideo,
                    rotationDegrees = cameraController.state.value.rotationDegrees,
                    transport = "WEBRTC"
                )
                signalingClient?.sendStreamConfig(streamCfg)

                webRtcEngine.startSession(
                    bridge = object : WebRtcSignalingBridge {
                        override fun onLocalSdpOffer(sdp: SdpPayload) {
                            signalingClient?.sendSdpOffer(sdp)
                        }

                        override fun onLocalIceCandidate(candidate: IceCandidatePayload) {
                            signalingClient?.sendIceCandidate(candidate)
                        }

                        override fun onDataChannelMessage(text: String) {
                            runCatching {
                                val cmd = ProtocolConstants.json.decodeFromString<RemoteControlPayload>(text)
                                handleRemoteControl(cmd)
                            }
                        }

                        override fun onIceStateChanged(connected: Boolean) {
                            if (connected) {
                                onStreamingEstablished(resolvedName, host, port)
                            }
                        }
                    },
                    audioEnabled = cameraController.state.value.micEnabled,
                    preferredCodec = cfg.codecPreference.mimeName,
                    targetBitrateKbps = cfg.resolutionPreset.defaultBitrateKbps,
                    adaptiveBitrate = cfg.adaptiveBitrate
                )
            }

            override fun onSdpAnswer(sdp: SdpPayload) {
                webRtcEngine.applyRemoteAnswer(sdp)
            }

            override fun onRemoteIceCandidate(candidate: IceCandidatePayload) {
                webRtcEngine.addRemoteIceCandidate(candidate)
            }

            override fun onRemoteControl(command: RemoteControlPayload) {
                handleRemoteControl(command)
            }

            override fun onDisconnected(reason: String, willRetry: Boolean) {
                val friendlyHint = when {
                    reason.contains("Failed to connect", ignoreCase = true) ||
                        reason.contains("ECONNREFUSED", ignoreCase = true) ||
                        reason.contains("timeout", ignoreCase = true) ->
                        "Cannot reach $host:$port. Check same Wi-Fi, Windows Firewall (TCP 47471), and DroidCamX Desktop is open."
                    else -> reason
                }
                if (willRetry) {
                    _session.update {
                        it.copy(
                            connectionState = StreamConnectionState.RECONNECTING,
                            statusDetail = "Reconnecting ($reason)…",
                            banner = WebcamUiBanner(friendlyHint, isWarning = true)
                        )
                    }
                    WebcamForegroundService.updateStatus(appContext, "Reconnecting to $pcName…")
                } else {
                    finishHistoryRecord("Disconnected: $reason")
                    webRtcEngine.stopPeerOnly()
                    timerJob?.cancel()
                    _session.update {
                        it.copy(
                            connectionState = StreamConnectionState.IDLE,
                            sessionDurationSeconds = 0L,
                            statusDetail = friendlyHint,
                            banner = WebcamUiBanner(friendlyHint, isWarning = true)
                        )
                    }
                    WebcamForegroundService.stop(appContext)
                }
            }
        })
        signalingClient = client
        client.connect(
            host = host,
            port = port,
            pairingToken = token,
            transportMode = "WIFI",
            autoReconnect = settings.value.autoReconnect
        )
    }

    private fun onStreamingEstablished(pcName: String, host: String, port: Int) {
        if (_session.value.connectionState == StreamConnectionState.STREAMING) return
        sessionStartedAtMs = System.currentTimeMillis()
        _session.update {
            it.copy(
                connectionState = StreamConnectionState.STREAMING,
                connectedPcName = pcName,
                statusDetail = "Live • ${settings.value.resolutionPreset.label} ${settings.value.frameRate.fps} FPS"
            )
        }
        WebcamForegroundService.updateStatus(appContext, "Streaming to $pcName")

        scope.launch {
            historyRepository.savePairedDevice(
                PairedDeviceEntity(
                    deviceKey = "$host:$port",
                    pcName = pcName,
                    hostIp = host,
                    port = port,
                    pairingToken = _session.value.pairingToken,
                    lastMode = _session.value.mode.name,
                    lastConnectedAtMs = System.currentTimeMillis()
                )
            )
        }

        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive) {
                delay(1000L)
                val elapsed = (System.currentTimeMillis() - sessionStartedAtMs) / 1000L
                _session.update { it.copy(sessionDurationSeconds = elapsed) }
            }
        }
    }

    fun stopWebcam() {
        val wasActive = _session.value.connectionState != StreamConnectionState.IDLE
        if (wasActive) {
            finishHistoryRecord("Completed")
        }
        timerJob?.cancel()
        timerJob = null
        signalingClient?.disconnect()
        signalingClient = null
        webRtcEngine.stopPeerOnly()
        if (_session.value.mode == ConnectionMode.USB) {
            usbTunnelServer.stopServer()
        }
        WebcamForegroundService.stop(appContext)
        _session.update {
            it.copy(
                connectionState = StreamConnectionState.IDLE,
                sessionDurationSeconds = 0L,
                statusDetail = "Ready to stream"
            )
        }
    }

    private fun finishHistoryRecord(statusNote: String) {
        if (sessionStartedAtMs <= 0L) return
        val started = sessionStartedAtMs
        sessionStartedAtMs = 0L
        val duration = ((System.currentTimeMillis() - started) / 1000L).coerceAtLeast(1L)
        val rt = _session.value
        val cfg = settings.value
        val stats = webRtcStats.value
        scope.launch {
            historyRepository.recordSession(
                ConnectionHistoryEntity(
                    pcName = rt.connectedPcName.ifBlank { "Windows PC" },
                    hostAddress = "${rt.targetHost}:${rt.targetPort}",
                    mode = rt.mode.name,
                    resolutionLabel = cfg.resolutionPreset.label,
                    targetFps = cfg.frameRate.fps,
                    avgBitrateKbps = stats.bitrateKbps.takeIf { it > 0 }
                        ?: cfg.resolutionPreset.defaultBitrateKbps,
                    durationSeconds = duration,
                    startedAtMs = started,
                    statusNote = statusNote
                )
            )
        }
    }

    private fun pushLiveTelemetry() {
        val health = deviceHealth.value
        val rtc = webRtcStats.value
        val payload = TelemetryPayload(
            batteryPercent = health.batteryPercent,
            batteryTempCelsius = health.temperatureCelsius,
            isCharging = health.isCharging,
            actualFps = rtc.actualFps,
            bitrateKbps = rtc.bitrateKbps,
            rttMs = rtc.rttMs,
            packetLossPct = rtc.packetLossPct,
            encoderName = rtc.encoderName
        )
        if (_session.value.mode == ConnectionMode.USB) {
            usbTunnelServer.sendTelemetry(payload)
        } else {
            signalingClient?.sendTelemetry(payload)
        }
    }

    private fun handleRemoteControl(cmd: RemoteControlPayload) {
        scope.launch(Dispatchers.Main.immediate) {
            when (cmd.command) {
                "SHUTTER" -> cameraController.captureRemoteShutter { ok, path ->
                    _session.update {
                        it.copy(
                            banner = WebcamUiBanner(
                                if (ok) "Snapshot saved: $path" else "Shutter error: $path",
                                !ok
                            )
                        )
                    }
                }
                "SWITCH_CAMERA" -> cameraController.switchFrontBack()
                "TOGGLE_TORCH" -> cameraController.toggleTorch()
                "TOGGLE_MIC" -> {
                    val next = !cameraController.state.value.micEnabled
                    cameraController.setMicEnabled(next)
                    webRtcEngine.setAudioEnabled(next)
                }
                "TOGGLE_MIRROR" -> {
                    val next = !cameraController.state.value.mirrorVideo
                    cameraController.setMirrorVideo(next)
                    scope.launch { settingsRepository.updateMirror(next) }
                }
                "ROTATE_VIDEO" -> {
                    val next = (cameraController.state.value.rotationDegrees + 90) % 360
                    cameraController.setRotationDegrees(next)
                    scope.launch { settingsRepository.updateRotation(next) }
                }
                "SET_ZOOM" -> cameraController.setZoomRatio(cmd.floatArg)
                "STOP_STREAM" -> stopWebcam()
            }
        }
    }

    fun triggerRemoteShutter() {
        cameraController.captureRemoteShutter { ok, path ->
            _session.update {
                it.copy(
                    banner = WebcamUiBanner(
                        if (ok) "Saved snapshot: $path" else "Snapshot failed: $path",
                        !ok
                    )
                )
            }
        }
        bluetoothManager.sendRemoteCommand(RemoteControlPayload("SHUTTER"))
    }
}
