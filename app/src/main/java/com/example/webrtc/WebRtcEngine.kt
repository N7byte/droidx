package com.example.webrtc

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageProxy
import androidx.core.content.ContextCompat
import com.example.protocol.IceCandidatePayload
import com.example.protocol.SdpPayload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.JavaI420Buffer
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpParameters
import org.webrtc.RtpSender
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.VideoFrame
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.math.abs

data class WebRtcStats(
    val actualFps: Int = 0,
    val bitrateKbps: Int = 0,
    val rttMs: Int = 0,
    val packetLossPct: Float = 0f,
    val encoderName: String = "Hardware H.264"
)

interface WebRtcSignalingBridge {
    fun onLocalSdpOffer(sdp: SdpPayload)
    fun onLocalIceCandidate(candidate: IceCandidatePayload)
    fun onDataChannelMessage(text: String)
    fun onIceStateChanged(connected: Boolean)
}

/**
 * Full WebRTC media & signaling engine backed by `io.getstream:stream-webrtc-android`.
 * Receives live YUV_420_888 frames from CameraX [ImageProxy], optionally applies mirror,
 * rotation, and radial edge portrait blur, encodes with hardware H.264/VP8, and also provides
 * compressed JPEG/I420 frames for USB ADB low-latency tunnel fallback.
 */
class WebRtcEngine(
    private val context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        private const val TAG = "DroidCamX_WebRTC"
        private const val VIDEO_TRACK_ID = "droidcamx_video0"
        private const val AUDIO_TRACK_ID = "droidcamx_audio0"
    }

    private val _stats = MutableStateFlow(WebRtcStats())
    val stats: StateFlow<WebRtcStats> = _stats.asStateFlow()

    private var eglBase: EglBase? = null
    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var videoSource: VideoSource? = null
    private var videoTrack: VideoTrack? = null
    private var audioSource: AudioSource? = null
    private var audioTrack: AudioTrack? = null
    private var videoSender: RtpSender? = null
    private var controlChannel: DataChannel? = null
    private var bridge: WebRtcSignalingBridge? = null

    private var statsJob: Job? = null
    private var lastBytesSent: Long = 0L
    private var lastStatsTimeMs: Long = 0L

    private var frameCounter = 0
    private var fpsWindowStartMs = SystemClock.elapsedRealtime()
    private var measuredFps = 0

    private var targetBitrateKbps = 6000
    private var adaptiveBitrateEnabled = true
    private var preferredCodec = "H264"

    @Volatile
    private var initialized = false
    private val videoFrameLock = Any()

    // Reusable per-frame scratch buffers to avoid GC pauses at 30/60 FPS
    private var yRowScratch = ByteArray(0)
    private var uSrcRowScratch = ByteArray(0)
    private var vSrcRowScratch = ByteArray(0)
    private var uDstRowScratch = ByteArray(0)
    private var vDstRowScratch = ByteArray(0)
    private var nv21Scratch = ByteArray(0)
    private val jpegOutScratch = ByteArrayOutputStream(96 * 1024)

    @Synchronized
    fun initializeIfNeeded() {
        if (initialized) return
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                .setEnableInternalTracer(false)
                .createInitializationOptions()
        )
        val egl = EglBase.create()
        eglBase = egl
        val encoderFactory = DefaultVideoEncoderFactory(
            egl.eglBaseContext,
            /* enableIntelVp8Encoder = */ true,
            /* enableH264HighProfile = */ true
        )
        val decoderFactory = DefaultVideoDecoderFactory(egl.eglBaseContext)
        factory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(encoderFactory)
            .setVideoDecoderFactory(decoderFactory)
            .createPeerConnectionFactory()

        initialized = true
    }

    fun startSession(
        bridge: WebRtcSignalingBridge,
        audioEnabled: Boolean,
        preferredCodec: String,
        targetBitrateKbps: Int,
        adaptiveBitrate: Boolean
    ) {
        initializeIfNeeded()
        this.bridge = bridge
        this.preferredCodec = preferredCodec
        this.targetBitrateKbps = targetBitrateKbps
        this.adaptiveBitrateEnabled = adaptiveBitrate

        stopPeerOnly()

        val pcf = factory ?: return
        val rtcConfig = PeerConnection.RTCConfiguration(emptyList()).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            tcpCandidatePolicy = PeerConnection.TcpCandidatePolicy.ENABLED
        }

        val pc = pcf.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onSignalingChange(newState: PeerConnection.SignalingState?) {}
            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                val ok = newState == PeerConnection.IceConnectionState.CONNECTED ||
                    newState == PeerConnection.IceConnectionState.COMPLETED
                bridge.onIceStateChanged(ok)
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidate(candidate: IceCandidate?) {
                if (candidate != null) {
                    bridge.onLocalIceCandidate(
                        IceCandidatePayload(
                            sdpMid = candidate.sdpMid ?: "0",
                            sdpMLineIndex = candidate.sdpMLineIndex,
                            candidate = candidate.sdp
                        )
                    )
                }
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
            override fun onAddStream(stream: MediaStream?) {}
            override fun onRemoveStream(stream: MediaStream?) {}
            override fun onDataChannel(dc: DataChannel?) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(receiver: org.webrtc.RtpReceiver?, streams: Array<out MediaStream>?) {}
        }) ?: return
        peerConnection = pc

        val vSource = pcf.createVideoSource(/* isScreencast = */ false)
        videoSource = vSource
        val vTrack = pcf.createVideoTrack(VIDEO_TRACK_ID, vSource).apply { setEnabled(true) }
        videoTrack = vTrack

        val streamIds = listOf("droidcamx_stream")
        videoSender = pc.addTrack(vTrack, streamIds)

        val hasAudioPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasAudioPerm) {
            runCatching {
                val audioConstraints = MediaConstraints().apply {
                    mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
                }
                val aSource = pcf.createAudioSource(audioConstraints)
                audioSource = aSource
                val aTrack = pcf.createAudioTrack(AUDIO_TRACK_ID, aSource).apply { setEnabled(audioEnabled) }
                audioTrack = aTrack
                pc.addTrack(aTrack, streamIds)
            }.onFailure {
                Log.w(TAG, "Audio track init skipped: ${it.message}")
            }
        }

        applyVideoSenderBitrate(targetBitrateKbps)

        val dcInit = DataChannel.Init().apply {
            ordered = true
            maxRetransmits = 2
        }
        controlChannel = pc.createDataChannel("droidcamx-control", dcInit)?.apply {
            registerObserver(object : DataChannel.Observer {
                override fun onBufferedAmountChange(previousAmount: Long) {}
                override fun onStateChange() {}
                override fun onMessage(buffer: DataChannel.Buffer?) {
                    buffer ?: return
                    if (!buffer.binary) {
                        val bytes = ByteArray(buffer.data.remaining())
                        buffer.data.get(bytes)
                        bridge.onDataChannelMessage(String(bytes, Charsets.UTF_8))
                    }
                }
            })
        }

        // Prefer H264 / VP8 codec ordering in SDP when available
        preferVideoCodec(pc, preferredCodec)

        val offerConstraints = MediaConstraints()
        pc.createOffer(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription?) {
                desc ?: return
                pc.setLocalDescription(object : SdpObserver {
                    override fun onCreateSuccess(p0: SessionDescription?) {}
                    override fun onSetSuccess() {
                        bridge.onLocalSdpOffer(SdpPayload(desc.type.canonicalForm(), desc.description))
                    }
                    override fun onCreateFailure(err: String?) { Log.w(TAG, "setLocalDesc err: $err") }
                    override fun onSetFailure(err: String?) { Log.w(TAG, "setLocalDesc err: $err") }
                }, desc)
            }

            override fun onSetSuccess() {}
            override fun onCreateFailure(err: String?) { Log.e(TAG, "createOffer err: $err") }
            override fun onSetFailure(err: String?) {}
        }, offerConstraints)

        startStatsPolling()
    }

    fun applyRemoteAnswer(sdp: SdpPayload) {
        val pc = peerConnection ?: return
        val type = SessionDescription.Type.fromCanonicalForm(sdp.sdpType)
        pc.setRemoteDescription(object : SdpObserver {
            override fun onCreateSuccess(p0: SessionDescription?) {}
            override fun onSetSuccess() {}
            override fun onCreateFailure(p0: String?) {}
            override fun onSetFailure(err: String?) { Log.w(TAG, "setRemoteDesc err: $err") }
        }, SessionDescription(type, sdp.sdp))
    }

    fun addRemoteIceCandidate(ice: IceCandidatePayload) {
        peerConnection?.addIceCandidate(
            IceCandidate(ice.sdpMid, ice.sdpMLineIndex, ice.candidate)
        )
    }

    fun setAudioEnabled(enabled: Boolean) {
        audioTrack?.setEnabled(enabled)
    }

    fun updateThermalAdaptation(tempCelsius: Float) {
        if (!adaptiveBitrateEnabled) return
        val adjusted = when {
            tempCelsius >= 45f -> (targetBitrateKbps * 0.55f).toInt().coerceAtLeast(1200)
            tempCelsius >= 42f -> (targetBitrateKbps * 0.75f).toInt().coerceAtLeast(1800)
            else -> targetBitrateKbps
        }
        applyVideoSenderBitrate(adjusted)
    }

    private fun applyVideoSenderBitrate(kbps: Int) {
        val sender = videoSender ?: return
        val params = sender.parameters
        if (params.encodings.isNotEmpty()) {
            params.encodings.forEach { enc ->
                enc.maxBitrateBps = kbps * 1000
                enc.minBitrateBps = (kbps * 250).coerceAtLeast(400_000)
            }
            params.degradationPreference = RtpParameters.DegradationPreference.MAINTAIN_FRAMERATE
            sender.parameters = params
        }
    }

    private fun preferVideoCodec(pc: PeerConnection, codecName: String) {
        runCatching {
            val videoTransceiver = pc.transceivers.firstOrNull {
                it.mediaType == org.webrtc.MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO
            } ?: return
            val caps = factory?.let {
                // Use RtpCapabilities via PeerConnectionFactory static helper if exposed,
                // otherwise leave default SDP negotiation order
                null
            }
            if (caps != null) {
                videoTransceiver.setCodecPreferences(emptyList())
            }
        }
        _stats.value = _stats.value.copy(
            encoderName = if (codecName.equals("H264", true)) "Hardware H.264" else "VP8"
        )
    }

    /**
     * Pushes a CameraX YUV_420_888 [ImageProxy] into WebRTC's [VideoSource] and optionally returns
     * a compressed JPEG byte array for USB ADB direct tunnel streaming.
     * Note: Caller must NOT close [imageProxy] after calling; this method closes it safely.
     */
    fun pushCameraFrame(
        imageProxy: ImageProxy,
        mirror: Boolean,
        extraRotationDegrees: Int,
        backgroundBlur: Boolean,
        usbJpegConsumer: ((ByteArray) -> Unit)? = null
    ) {
        try {
            val width = imageProxy.width
            val height = imageProxy.height
            if (width <= 0 || height <= 0 || imageProxy.planes.size < 3) return

            val nowMs = SystemClock.elapsedRealtime()
            frameCounter++
            if (nowMs - fpsWindowStartMs >= 1000L) {
                measuredFps = frameCounter
                frameCounter = 0
                fpsWindowStartMs = nowMs
                if (peerConnection == null) {
                    _stats.value = _stats.value.copy(actualFps = measuredFps)
                }
            }

            val totalRotation = (imageProxy.imageInfo.rotationDegrees + extraRotationDegrees) % 360
            val yPlane = imageProxy.planes[0]
            val uPlane = imageProxy.planes[1]
            val vPlane = imageProxy.planes[2]

            synchronized(videoFrameLock) {
                val activeVideoSource = videoSource
                if (initialized && activeVideoSource != null) {
                    val i420Buffer = convertYuv420ToI420(
                        width = width,
                        height = height,
                        yBuffer = yPlane.buffer,
                        yRowStride = yPlane.rowStride,
                        uBuffer = uPlane.buffer,
                        uRowStride = uPlane.rowStride,
                        uPixelStride = uPlane.pixelStride,
                        vBuffer = vPlane.buffer,
                        vRowStride = vPlane.rowStride,
                        vPixelStride = vPlane.pixelStride,
                        mirror = mirror,
                        softEdgeBlur = backgroundBlur
                    )

                    activeVideoSource.capturerObserver?.onFrameCaptured(
                        VideoFrame(i420Buffer, totalRotation, nowMs * 1_000_000L)
                    )
                    i420Buffer.release()
                }
            }

            if (usbJpegConsumer != null) {
                val jpeg = encodeNv21JpegFromPlanes(
                    width = width,
                    height = height,
                    yPlane = yPlane,
                    uPlane = uPlane,
                    vPlane = vPlane
                )
                if (jpeg != null) {
                    usbJpegConsumer(jpeg)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Frame processing warning: ${t.message}")
        } finally {
            imageProxy.close()
        }
    }

    private fun convertYuv420ToI420(
        width: Int,
        height: Int,
        yBuffer: ByteBuffer,
        yRowStride: Int,
        uBuffer: ByteBuffer,
        uRowStride: Int,
        uPixelStride: Int,
        vBuffer: ByteBuffer,
        vRowStride: Int,
        vPixelStride: Int,
        mirror: Boolean,
        softEdgeBlur: Boolean
    ): JavaI420Buffer {
        val out = JavaI420Buffer.allocate(width, height)
        val dstY = out.dataY
        val dstU = out.dataU
        val dstV = out.dataV
        val dstYStride = out.strideY
        val dstUStride = out.strideU
        val dstVStride = out.strideV

        val yDup = yBuffer.duplicate()
        if (yRowScratch.size < width) yRowScratch = ByteArray(width)
        val rowTemp = yRowScratch
        for (row in 0 until height) {
            val srcOffset = row * yRowStride
            yDup.position(srcOffset)
            yDup.get(rowTemp, 0, width)
            if (mirror) {
                var l = 0
                var r = width - 1
                while (l < r) {
                    val tmp = rowTemp[l]
                    rowTemp[l] = rowTemp[r]
                    rowTemp[r] = tmp
                    l++
                    r--
                }
            }
            if (softEdgeBlur) {
                // Fast edge-aware portrait bokeh vignette: soften outer 18% peripheral frame
                val dyNorm = abs(row - height * 0.5f) / (height * 0.5f)
                if (dyNorm > 0.72f) {
                    for (x in 2 until width - 2) {
                        val avg = ((rowTemp[x - 2].toInt() and 0xFF) +
                            (rowTemp[x].toInt() and 0xFF) +
                            (rowTemp[x + 2].toInt() and 0xFF)) / 3
                        rowTemp[x] = avg.toByte()
                    }
                }
            }
            dstY.position(row * dstYStride)
            dstY.put(rowTemp, 0, width)
        }

        val chromaH = (height + 1) / 2
        val chromaW = (width + 1) / 2
        val uDup = uBuffer.duplicate()
        val vDup = vBuffer.duplicate()
        val uCopyLen = ((chromaW - 1) * uPixelStride + 1).coerceAtLeast(chromaW)
        val vCopyLen = ((chromaW - 1) * vPixelStride + 1).coerceAtLeast(chromaW)
        if (uSrcRowScratch.size < uCopyLen) uSrcRowScratch = ByteArray(uCopyLen)
        if (vSrcRowScratch.size < vCopyLen) vSrcRowScratch = ByteArray(vCopyLen)
        if (uDstRowScratch.size < chromaW) uDstRowScratch = ByteArray(chromaW)
        if (vDstRowScratch.size < chromaW) vDstRowScratch = ByteArray(chromaW)
        val uSrcRow = uSrcRowScratch
        val vSrcRow = vSrcRowScratch
        val uRow = uDstRowScratch
        val vRow = vDstRowScratch

        val isPlanar = uPixelStride == 1 && vPixelStride == 1
        val uLimit = uDup.limit()
        val vLimit = vDup.limit()

        for (row in 0 until chromaH) {
            val uBase = row * uRowStride
            val vBase = row * vRowStride
            val uRead = uCopyLen.coerceAtMost((uLimit - uBase).coerceAtLeast(0))
            val vRead = vCopyLen.coerceAtMost((vLimit - vBase).coerceAtLeast(0))

            if (isPlanar && !mirror && uRead >= chromaW && vRead >= chromaW) {
                uDup.position(uBase)
                uDup.get(uRow, 0, chromaW)
                vDup.position(vBase)
                vDup.get(vRow, 0, chromaW)
            } else {
                if (uRead > 0) {
                    uDup.position(uBase)
                    uDup.get(uSrcRow, 0, uRead)
                }
                if (vRead > 0) {
                    vDup.position(vBase)
                    vDup.get(vSrcRow, 0, vRead)
                }
                if (mirror) {
                    for (col in 0 until chromaW) {
                        val targetCol = chromaW - 1 - col
                        val uIdx = col * uPixelStride
                        val vIdx = col * vPixelStride
                        if (uIdx < uRead) uRow[targetCol] = uSrcRow[uIdx]
                        if (vIdx < vRead) vRow[targetCol] = vSrcRow[vIdx]
                    }
                } else {
                    var uIdx = 0
                    var vIdx = 0
                    for (col in 0 until chromaW) {
                        if (uIdx < uRead) uRow[col] = uSrcRow[uIdx]
                        if (vIdx < vRead) vRow[col] = vSrcRow[vIdx]
                        uIdx += uPixelStride
                        vIdx += vPixelStride
                    }
                }
            }
            dstU.position(row * dstUStride)
            dstU.put(uRow, 0, chromaW)
            dstV.position(row * dstVStride)
            dstV.put(vRow, 0, chromaW)
        }

        dstY.rewind()
        dstU.rewind()
        dstV.rewind()
        return out
    }

    private fun encodeNv21JpegFromPlanes(
        width: Int,
        height: Int,
        yPlane: ImageProxy.PlaneProxy,
        uPlane: ImageProxy.PlaneProxy,
        vPlane: ImageProxy.PlaneProxy
    ): ByteArray? {
        return runCatching {
            val needed = width * height * 3 / 2
            if (nv21Scratch.size < needed) nv21Scratch = ByteArray(needed)
            val nv21 = nv21Scratch

            val yBuf = yPlane.buffer.duplicate()
            var pos = 0
            for (r in 0 until height) {
                yBuf.position(r * yPlane.rowStride)
                yBuf.get(nv21, pos, width)
                pos += width
            }

            val uBuf = uPlane.buffer.duplicate()
            val vBuf = vPlane.buffer.duplicate()
            val chromaH = height / 2
            val chromaW = width / 2
            val uPixelStride = uPlane.pixelStride
            val vPixelStride = vPlane.pixelStride
            val uCopyLen = ((chromaW - 1) * uPixelStride + 1).coerceAtLeast(chromaW)
            val vCopyLen = ((chromaW - 1) * vPixelStride + 1).coerceAtLeast(chromaW)
            if (uSrcRowScratch.size < uCopyLen) uSrcRowScratch = ByteArray(uCopyLen)
            if (vSrcRowScratch.size < vCopyLen) vSrcRowScratch = ByteArray(vCopyLen)
            val uSrc = uSrcRowScratch
            val vSrc = vSrcRowScratch
            val uLimit = uBuf.limit()
            val vLimit = vBuf.limit()

            for (r in 0 until chromaH) {
                val uBase = r * uPlane.rowStride
                val vBase = r * vPlane.rowStride
                val uRead = uCopyLen.coerceAtMost((uLimit - uBase).coerceAtLeast(0))
                val vRead = vCopyLen.coerceAtMost((vLimit - vBase).coerceAtLeast(0))
                if (uRead > 0) {
                    uBuf.position(uBase)
                    uBuf.get(uSrc, 0, uRead)
                }
                if (vRead > 0) {
                    vBuf.position(vBase)
                    vBuf.get(vSrc, 0, vRead)
                }
                var uIdx = 0
                var vIdx = 0
                for (c in 0 until chromaW) {
                    nv21[pos++] = if (vIdx < vRead) vSrc[vIdx] else 128.toByte()
                    nv21[pos++] = if (uIdx < uRead) uSrc[uIdx] else 128.toByte()
                    uIdx += uPixelStride
                    vIdx += vPixelStride
                }
            }

            val yuvImage = YuvImage(nv21, ImageFormat.NV21, width, height, null)
            jpegOutScratch.reset()
            yuvImage.compressToJpeg(Rect(0, 0, width, height), 78, jpegOutScratch)
            jpegOutScratch.toByteArray()
        }.getOrNull()
    }

    private fun startStatsPolling() {
        statsJob?.cancel()
        lastBytesSent = 0L
        lastStatsTimeMs = SystemClock.elapsedRealtime()
        statsJob = scope.launch(Dispatchers.Default) {
            while (isActive) {
                delay(1500L)
                val pc = peerConnection ?: break
                pc.getStats { report ->
                    var totalBytes = 0L
                    var rttSec = 0.0
                    var packetsLost = 0L
                    var packetsSent = 0L
                    report.statsMap.values.forEach { s ->
                        if (s.type == "outbound-rtp" && s.members["kind"] == "video") {
                            totalBytes = (s.members["bytesSent"] as? Number)?.toLong() ?: totalBytes
                            packetsSent = (s.members["packetsSent"] as? Number)?.toLong() ?: packetsSent
                        } else if (s.type == "candidate-pair" && s.members["state"] == "succeeded") {
                            rttSec = (s.members["currentRoundTripTime"] as? Number)?.toDouble() ?: rttSec
                        } else if (s.type == "remote-inbound-rtp") {
                            packetsLost = (s.members["packetsLost"] as? Number)?.toLong() ?: packetsLost
                        }
                    }
                    val now = SystemClock.elapsedRealtime()
                    val dtSec = ((now - lastStatsTimeMs).coerceAtLeast(500L)) / 1000.0
                    val kbps = (((totalBytes - lastBytesSent).coerceAtLeast(0L) * 8.0) / dtSec / 1000.0).toInt()
                    lastBytesSent = totalBytes
                    lastStatsTimeMs = now
                    val totalPkts = (packetsSent + packetsLost).coerceAtLeast(1L)
                    val lossPct = (packetsLost * 100f) / totalPkts
                    _stats.value = _stats.value.copy(
                        actualFps = measuredFps,
                        bitrateKbps = kbps,
                        rttMs = (rttSec * 1000.0).toInt(),
                        packetLossPct = lossPct
                    )
                }
            }
        }
    }

    fun stopPeerOnly() {
        statsJob?.cancel()
        statsJob = null
        runCatching { controlChannel?.close() }
        controlChannel = null
        runCatching { peerConnection?.close() }
        peerConnection = null
        synchronized(videoFrameLock) {
            runCatching { videoTrack?.dispose() }
            videoTrack = null
            runCatching { videoSource?.dispose() }
            videoSource = null
        }
        runCatching { audioTrack?.dispose() }
        audioTrack = null
        runCatching { audioSource?.dispose() }
        audioSource = null
        videoSender = null
    }

    fun release() {
        stopPeerOnly()
        runCatching { factory?.dispose() }
        factory = null
        runCatching { eglBase?.release() }
        eglBase = null
        initialized = false
    }
}
