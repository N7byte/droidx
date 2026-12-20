package com.example.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Surface
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.example.data.ResolutionPreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Production CameraX + Camera2Interop controller owning the device camera hardware.
 * Feeds live frames to [PreviewView] and to the streaming pipeline ([onFrameAvailable])
 * without dual-camera resource conflicts, while exposing zoom, exposure, AF/MF, torch,
 * multi-lens selection, and MediaStore snapshot capture.
 */
@OptIn(ExperimentalCamera2Interop::class)
class CameraController(private val context: Context) {

    companion object {
        private const val TAG = "DroidCamX_Camera"
    }

    private val _state = MutableStateFlow(CameraControlsState())
    val state: StateFlow<CameraControlsState> = _state.asStateFlow()

    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    private var cameraProvider: ProcessCameraProvider? = null
    private var boundCamera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var previewView: PreviewView? = null
    private var lifecycleOwner: LifecycleOwner? = null

    private var currentResolution: ResolutionPreset = ResolutionPreset.FHD_1080P
    private var currentTargetFps: Int = 30
    private var frameListener: ((ImageProxy) -> Unit)? = null

    init {
        discoverLenses()
    }

    fun setFrameListener(listener: ((ImageProxy) -> Unit)?) {
        frameListener = listener
    }

    fun discoverLenses() {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        val lenses = mutableListOf<CameraLensInfo>()
        runCatching {
            for (id in manager.cameraIdList) {
                val chars = manager.getCameraCharacteristics(id)
                val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: continue
                val isFront = facing == CameraCharacteristics.LENS_FACING_FRONT
                val focalLengths = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                val focal = focalLengths?.firstOrNull()
                val minFocusDist = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
                val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
                val manualFocusSupported =
                    minFocusDist > 0f && caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)

                val fpsRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                val supports60 = fpsRanges?.any { it.upper >= 60 } == true

                val streamMap = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                val sizes = streamMap?.getOutputSizes(ImageFormat.YUV_420_888) ?: emptyArray()
                val maxW = sizes.maxOfOrNull { it.width } ?: 1920
                val maxH = sizes.maxOfOrNull { it.height } ?: 1080

                val label = buildString {
                    append(if (isFront) "Front" else "Rear")
                    if (focal != null) {
                        append(" · %.1fmm".format(focal))
                    }
                    append(" (#$id)")
                }

                lenses.add(
                    CameraLensInfo(
                        cameraId = id,
                        isFront = isFront,
                        displayName = label,
                        focalLengthMm = focal,
                        supportsManualFocus = manualFocusSupported || minFocusDist > 0f,
                        minimumFocusDistance = minFocusDist,
                        supports60Fps = supports60,
                        maxSupportedWidth = maxW,
                        maxSupportedHeight = maxH
                    )
                )
            }
        }.onFailure {
            Log.w(TAG, "Failed enumerating cameras", it)
        }

        val defaultLens = lenses.firstOrNull { !it.isFront } ?: lenses.firstOrNull()
        _state.update { current ->
            val keepId = current.selectedCameraId.takeIf { id -> lenses.any { it.cameraId == id } }
                ?: defaultLens?.cameraId.orEmpty()
            val selected = lenses.firstOrNull { it.cameraId == keepId }
            current.copy(
                availableLenses = lenses,
                selectedCameraId = keepId,
                isFrontCamera = selected?.isFront ?: false,
                supportsManualFocus = selected?.supportsManualFocus ?: false,
                supports60Fps = selected?.supports60Fps ?: false
            )
        }
    }

    fun bind(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        resolution: ResolutionPreset,
        targetFps: Int
    ) {
        val alreadyBoundSame = boundCamera != null &&
            this.lifecycleOwner === lifecycleOwner &&
            this.previewView === previewView &&
            this.currentResolution == resolution &&
            this.currentTargetFps == targetFps
        if (alreadyBoundSame) return

        this.lifecycleOwner = lifecycleOwner
        this.previewView = previewView
        this.currentResolution = resolution
        this.currentTargetFps = targetFps

        val existingProvider = cameraProvider
        if (existingProvider != null) {
            rebindUseCases()
            return
        }

        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            runCatching {
                cameraProvider = future.get()
                rebindUseCases()
            }.onFailure {
                Log.e(TAG, "Failed getting ProcessCameraProvider", it)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun updateStreamConfig(resolution: ResolutionPreset, targetFps: Int) {
        if (resolution == currentResolution && targetFps == currentTargetFps) return
        currentResolution = resolution
        currentTargetFps = targetFps
        ContextCompat.getMainExecutor(context).execute {
            rebindUseCases()
        }
    }

    fun switchFrontBack() {
        val lenses = _state.value.availableLenses
        val targetFront = !_state.value.isFrontCamera
        val next = lenses.firstOrNull { it.isFront == targetFront } ?: return
        selectCamera(next.cameraId)
    }

    fun selectCamera(cameraId: String) {
        val lens = _state.value.availableLenses.firstOrNull { it.cameraId == cameraId } ?: return
        _state.update {
            it.copy(
                selectedCameraId = cameraId,
                isFrontCamera = lens.isFront,
                torchEnabled = false,
                zoomRatio = 1f,
                exposureIndex = 0,
                supportsManualFocus = lens.supportsManualFocus,
                supports60Fps = lens.supports60Fps
            )
        }
        rebindUseCases()
    }

    private fun pickBestFpsRange(cameraId: String, desiredFps: Int): Range<Int>? {
        return runCatching {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return null
            val chars = manager.getCameraCharacteristics(cameraId)
            val ranges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                ?.takeIf { it.isNotEmpty() } ?: return null
            ranges.firstOrNull { it.lower == desiredFps && it.upper == desiredFps }
                ?: ranges.filter { it.upper >= desiredFps }.minByOrNull { it.upper - it.lower }
                ?: ranges.maxByOrNull { it.upper }
        }.getOrNull()
    }

    private fun rebindUseCases() {
        val provider = cameraProvider ?: return
        val owner = lifecycleOwner ?: return
        val pv = previewView ?: return

        val desiredSize = Size(currentResolution.width, currentResolution.height)
        val resolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    desiredSize,
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                )
            )
            .build()

        val selectedId = _state.value.selectedCameraId
        val selector = CameraSelector.Builder()
            .addCameraFilter { cameraInfos ->
                val match = cameraInfos.filter { info ->
                    Camera2CameraInfo.from(info).cameraId == selectedId
                }
                match.ifEmpty {
                    val facing = if (_state.value.isFrontCamera) {
                        CameraSelector.LENS_FACING_FRONT
                    } else {
                        CameraSelector.LENS_FACING_BACK
                    }
                    cameraInfos.filter { info ->
                        val lensFacing = Camera2CameraInfo.from(info)
                            .getCameraCharacteristic(CameraCharacteristics.LENS_FACING)
                        lensFacing == facing
                    }.ifEmpty { cameraInfos }
                }
            }
            .build()

        val previewBuilder = Preview.Builder()
            .setResolutionSelector(resolutionSelector)

        val analysisBuilder = ImageAnalysis.Builder()
            .setResolutionSelector(resolutionSelector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)

        val lens = _state.value.availableLenses.firstOrNull { it.cameraId == selectedId }
        val effectiveFps = if (currentTargetFps >= 60 && lens?.supports60Fps == true) 60 else 30
        val bestRange = pickBestFpsRange(selectedId, effectiveFps)
        if (bestRange != null) {
            Camera2Interop.Extender(analysisBuilder).setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,
                bestRange
            )
            Camera2Interop.Extender(previewBuilder).setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,
                bestRange
            )
        }

        val preview = previewBuilder.build().also {
            it.surfaceProvider = pv.surfaceProvider
        }

        val analysis = analysisBuilder.build().also { useCase ->
            if (!analysisExecutor.isShutdown) {
                useCase.setAnalyzer(analysisExecutor) { imageProxy ->
                    val listener = frameListener
                    if (listener != null) {
                        listener.invoke(imageProxy)
                    } else {
                        imageProxy.close()
                    }
                }
            }
        }

        val capture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
        imageCapture = capture

        runCatching {
            provider.unbindAll()
            val camera = provider.bindToLifecycle(owner, selector, preview, analysis, capture)
            boundCamera = camera
            syncCameraCapabilities(camera)
        }.onFailure {
            Log.e(TAG, "Camera bind failed", it)
        }
    }

    private fun syncCameraCapabilities(camera: Camera) {
        val info = camera.cameraInfo
        val zoomState = info.zoomState.value
        val expState = info.exposureState
        _state.update {
            it.copy(
                hasFlash = info.hasFlashUnit(),
                minZoomRatio = zoomState?.minZoomRatio ?: 1f,
                maxZoomRatio = (zoomState?.maxZoomRatio ?: 4f).coerceAtMost(10f),
                zoomRatio = zoomState?.zoomRatio ?: 1f,
                exposureMin = expState.exposureCompensationRange.lower,
                exposureMax = expState.exposureCompensationRange.upper,
                exposureStepEv = expState.exposureCompensationStep.toFloat(),
                exposureIndex = expState.exposureCompensationIndex
            )
        }
    }

    fun setZoomRatio(ratio: Float) {
        val clamped = ratio.coerceIn(_state.value.minZoomRatio, _state.value.maxZoomRatio)
        boundCamera?.cameraControl?.setZoomRatio(clamped)
        _state.update { it.copy(zoomRatio = clamped) }
    }

    fun setExposureIndex(index: Int) {
        val clamped = index.coerceIn(_state.value.exposureMin, _state.value.exposureMax)
        boundCamera?.cameraControl?.setExposureCompensationIndex(clamped)
        _state.update { it.copy(exposureIndex = clamped) }
    }

    fun toggleTorch() {
        if (!_state.value.hasFlash) return
        val next = !_state.value.torchEnabled
        boundCamera?.cameraControl?.enableTorch(next)
        _state.update { it.copy(torchEnabled = next) }
    }

    fun setTorch(enabled: Boolean) {
        if (!_state.value.hasFlash) return
        boundCamera?.cameraControl?.enableTorch(enabled)
        _state.update { it.copy(torchEnabled = enabled) }
    }

    fun tapToFocus(x: Float, y: Float, viewWidth: Float, viewHeight: Float) {
        val pv = previewView ?: return
        val camera = boundCamera ?: return
        if (viewWidth <= 0f || viewHeight <= 0f) return

        // Switch back to Auto Focus on tap
        if (_state.value.focusMode == FocusMode.MANUAL) {
            setFocusMode(FocusMode.AUTO)
        }

        val point = pv.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()
        camera.cameraControl.startFocusAndMetering(action)
        _state.update {
            it.copy(lastFocusPointNorm = (x / viewWidth).coerceIn(0f, 1f) to (y / viewHeight).coerceIn(0f, 1f))
        }
    }

    fun setFocusMode(mode: FocusMode) {
        _state.update { it.copy(focusMode = mode) }
        val camera = boundCamera ?: return
        val c2Control = Camera2CameraControl.from(camera.cameraControl)
        if (mode == FocusMode.AUTO) {
            val opts = CaptureRequestOptions.Builder()
                .setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                )
                .build()
            c2Control.setCaptureRequestOptions(opts)
        } else {
            applyManualFocus(_state.value.manualFocusProgress)
        }
    }

    fun setManualFocusProgress(progress: Float) {
        val clamped = progress.coerceIn(0f, 1f)
        _state.update { it.copy(focusMode = FocusMode.MANUAL, manualFocusProgress = clamped) }
        applyManualFocus(clamped)
    }

    private fun applyManualFocus(progress: Float) {
        val camera = boundCamera ?: return
        val lens = _state.value.availableLenses.firstOrNull { it.cameraId == _state.value.selectedCameraId }
        val minDist = lens?.minimumFocusDistance ?: 0f
        if (minDist <= 0f) return
        val targetDist = progress * minDist
        val c2Control = Camera2CameraControl.from(camera.cameraControl)
        val opts = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            .setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, targetDist)
            .build()
        c2Control.setCaptureRequestOptions(opts)
    }

    fun setMicEnabled(enabled: Boolean) {
        _state.update { it.copy(micEnabled = enabled) }
    }

    fun setMirrorVideo(mirror: Boolean) {
        _state.update { it.copy(mirrorVideo = mirror) }
    }

    fun setRotationDegrees(degrees: Int) {
        _state.update { it.copy(rotationDegrees = ((degrees % 360) + 360) % 360) }
    }

    fun setBackgroundBlur(enabled: Boolean) {
        _state.update { it.copy(backgroundBlur = enabled) }
    }

    /**
     * Captures a still JPEG snapshot to MediaStore (zero storage permission needed on Android 10+,
     * standard app-scoped MediaStore Pictures/DroidCamX).
     */
    fun captureRemoteShutter(onResult: (Boolean, String) -> Unit) {
        val capture = imageCapture
        if (capture == null) {
            onResult(false, "Camera not initialized")
            return
        }
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "DroidCamX_$timestamp.jpg")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/DroidCamX")
            }
        }
        val outputOptions = ImageCapture.OutputFileOptions.Builder(
            context.contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            contentValues
        ).build()

        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    val savedName = "Pictures/DroidCamX/DroidCamX_$timestamp.jpg"
                    _state.update { it.copy(lastShutterSavedPath = savedName) }
                    onResult(true, savedName)
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.e(TAG, "Snapshot failed", exception)
                    onResult(false, exception.message ?: "Capture failed")
                }
            }
        )
    }

    fun release() {
        runCatching { cameraProvider?.unbindAll() }
        analysisExecutor.shutdown()
    }
}
