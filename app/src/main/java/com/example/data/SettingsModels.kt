package com.example.data

import com.example.ui.theme.ThemePreference

enum class ResolutionPreset(
    val label: String,
    val width: Int,
    val height: Int,
    val defaultBitrateKbps: Int
) {
    SD_480P("480p", 854, 480, 1800),
    HD_720P("720p HD", 1280, 720, 3500),
    FHD_1080P("1080p Full HD", 1920, 1080, 6500),
    QHD_1440P("1440p QHD", 2560, 1440, 10000)
}

enum class FrameRateOption(val fps: Int, val label: String) {
    FPS_30(30, "30 FPS"),
    FPS_60(60, "60 FPS")
}

enum class VideoCodecPreference(val label: String, val mimeName: String) {
    H264("H.264 (Hardware)", "H264"),
    VP8("VP8 (Compatible)", "VP8")
}

enum class TransportPreference(val label: String) {
    WIFI("Wi-Fi"),
    USB("USB"),
    BLUETOOTH("Bluetooth")
}

data class AppSettings(
    val themePreference: ThemePreference = ThemePreference.NIGHT,
    val resolutionPreset: ResolutionPreset = ResolutionPreset.FHD_1080P,
    val frameRate: FrameRateOption = FrameRateOption.FPS_30,
    val codecPreference: VideoCodecPreference = VideoCodecPreference.H264,
    val adaptiveBitrate: Boolean = true,
    val autoReconnect: Boolean = true,
    val micEnabledByDefault: Boolean = true,
    val mirrorVideo: Boolean = false,
    val rotationDegrees: Int = 0,
    val backgroundBlur: Boolean = false,
    val keepScreenOn: Boolean = true,
    val preferredTransport: TransportPreference = TransportPreference.WIFI,
    val onboardingCompleted: Boolean = false
)
