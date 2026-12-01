package com.example.camera

enum class FocusMode(val label: String) {
    AUTO("Auto"),
    MANUAL("Manual")
}

data class CameraLensInfo(
    val cameraId: String,
    val isFront: Boolean,
    val displayName: String,
    val focalLengthMm: Float?,
    val supportsManualFocus: Boolean,
    val minimumFocusDistance: Float,
    val supports60Fps: Boolean,
    val maxSupportedWidth: Int,
    val maxSupportedHeight: Int
)

data class CameraControlsState(
    val availableLenses: List<CameraLensInfo> = emptyList(),
    val selectedCameraId: String = "",
    val isFrontCamera: Boolean = false,
    val hasFlash: Boolean = false,
    val torchEnabled: Boolean = false,
    val zoomRatio: Float = 1f,
    val minZoomRatio: Float = 1f,
    val maxZoomRatio: Float = 4f,
    val exposureIndex: Int = 0,
    val exposureMin: Int = -12,
    val exposureMax: Int = 12,
    val exposureStepEv: Float = 0.33f,
    val focusMode: FocusMode = FocusMode.AUTO,
    val manualFocusProgress: Float = 0.5f, // 0f = infinity, 1f = closest macro
    val supportsManualFocus: Boolean = false,
    val supports60Fps: Boolean = false,
    val micEnabled: Boolean = true,
    val mirrorVideo: Boolean = false,
    val rotationDegrees: Int = 0,
    val backgroundBlur: Boolean = false,
    val lastFocusPointNorm: Pair<Float, Float>? = null,
    val lastShutterSavedPath: String? = null
)

data class DeviceHealthTelemetry(
    val batteryPercent: Int = 100,
    val temperatureCelsius: Float = 30.0f,
    val isCharging: Boolean = false,
    val thermalWarning: Boolean = false
)
