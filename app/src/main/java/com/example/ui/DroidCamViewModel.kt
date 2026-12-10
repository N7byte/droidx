package com.example.ui

import android.app.Application
import androidx.camera.view.PreviewView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.example.camera.FocusMode
import com.example.connection.ConnectionMode
import com.example.connection.DiscoveredPc
import com.example.data.FrameRateOption
import com.example.data.ResolutionPreset
import com.example.data.VideoCodecPreference
import com.example.protocol.QrPairingPayload
import com.example.protocol.RemoteControlPayload
import com.example.service.WebcamSessionHolder
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.launch

class DroidCamViewModel(application: Application) : AndroidViewModel(application) {

    val coordinator = WebcamSessionHolder.getOrCreate(application)

    val session = coordinator.session
    val cameraState = coordinator.cameraController.state
    val settings = coordinator.settings
    val webRtcStats = coordinator.webRtcStats
    val deviceHealth = coordinator.deviceHealth
    val discoveredPcs = coordinator.wifiDiscovery.discoveredPcs
    val isScanningWifi = coordinator.wifiDiscovery.isScanning
    val localIpAddress = coordinator.wifiDiscovery.localIpAddress
    val usbStatus = coordinator.usbTunnelServer.status
    val bluetoothPeers = coordinator.bluetoothManager.peers
    val connectedBluetoothPeer = coordinator.bluetoothManager.connectedPeer
    val bluetoothStatusMessage = coordinator.bluetoothManager.statusMessage
    val pairedDevices = coordinator.pairedDevices
    val historyEntries = coordinator.historyEntries

    fun bindCamera(owner: LifecycleOwner, previewView: PreviewView) {
        val s = settings.value
        coordinator.cameraController.bind(owner, previewView, s.resolutionPreset, s.frameRate.fps)
    }

    fun selectMode(mode: ConnectionMode) = coordinator.selectMode(mode)
    fun startOrStopWebcam() = coordinator.startPrimaryWebcamAction()
    fun stopWebcam() = coordinator.stopWebcam()
    fun dismissBanner() = coordinator.dismissBanner()

    fun switchCamera() = coordinator.cameraController.switchFrontBack()
    fun selectCamera(cameraId: String) = coordinator.cameraController.selectCamera(cameraId)
    fun setZoom(ratio: Float) = coordinator.cameraController.setZoomRatio(ratio)
    fun setExposure(index: Int) = coordinator.cameraController.setExposureIndex(index)
    fun toggleTorch() = coordinator.cameraController.toggleTorch()
    fun tapToFocus(x: Float, y: Float, w: Float, h: Float) =
        coordinator.cameraController.tapToFocus(x, y, w, h)
    fun setFocusMode(mode: FocusMode) = coordinator.cameraController.setFocusMode(mode)
    fun setManualFocus(progress: Float) = coordinator.cameraController.setManualFocusProgress(progress)

    fun toggleMic() {
        val next = !cameraState.value.micEnabled
        coordinator.cameraController.setMicEnabled(next)
        coordinator.webRtcEngine.setAudioEnabled(next)
        viewModelScope.launch { coordinator.settingsRepository.updateMicDefault(next) }
    }

    fun toggleMirror() {
        val next = !cameraState.value.mirrorVideo
        coordinator.cameraController.setMirrorVideo(next)
        viewModelScope.launch { coordinator.settingsRepository.updateMirror(next) }
    }

    fun cycleRotation() {
        val next = (cameraState.value.rotationDegrees + 90) % 360
        coordinator.cameraController.setRotationDegrees(next)
        viewModelScope.launch { coordinator.settingsRepository.updateRotation(next) }
    }

    fun toggleBackgroundBlur() {
        val next = !cameraState.value.backgroundBlur
        coordinator.cameraController.setBackgroundBlur(next)
        viewModelScope.launch { coordinator.settingsRepository.updateBackgroundBlur(next) }
    }

    fun triggerShutter() = coordinator.triggerRemoteShutter()

    fun startWifiDiscovery() = coordinator.wifiDiscovery.startDiscovery()
    fun stopWifiDiscovery() = coordinator.wifiDiscovery.stopDiscovery()
    fun connectToPc(pc: DiscoveredPc, token: String = "") = coordinator.connectToDiscoveredPc(pc, token)
    fun connectManual(host: String, port: Int, token: String): Boolean =
        coordinator.connectManualIp(host, port, token)
    fun connectWithQr(payload: QrPairingPayload) = coordinator.connectWithQr(payload)

    fun startUsbTunnel() = coordinator.startUsbStream()
    fun refreshUsbStatus() = coordinator.usbTunnelServer.refreshUsbHardwareStatus()

    fun scanBluetooth() = coordinator.bluetoothManager.refreshBondedAndScan()
    fun connectBluetooth(address: String) = coordinator.bluetoothManager.connectToPeer(address)
    fun disconnectBluetooth() = coordinator.bluetoothManager.disconnect()
    fun sendBluetoothControl(cmd: String) =
        coordinator.bluetoothManager.sendRemoteCommand(RemoteControlPayload(cmd))

    fun updateTheme(theme: ThemePreference) = viewModelScope.launch {
        coordinator.settingsRepository.updateTheme(theme)
    }

    fun cycleQuickTheme() {
        val quickOrder = listOf(
            ThemePreference.NIGHT,
            ThemePreference.LIGHT,
            ThemePreference.CREAM,
            ThemePreference.BLUSH,
            ThemePreference.MINT
        )
        val current = settings.value.themePreference
        val idx = quickOrder.indexOf(current)
        val next = quickOrder[(idx + 1) % quickOrder.size]
        updateTheme(next)
    }

    fun updateResolution(preset: ResolutionPreset) = viewModelScope.launch {
        coordinator.settingsRepository.updateResolution(preset)
    }

    fun updateFrameRate(fps: FrameRateOption) = viewModelScope.launch {
        coordinator.settingsRepository.updateFrameRate(fps)
    }

    fun updateCodec(codec: VideoCodecPreference) = viewModelScope.launch {
        coordinator.settingsRepository.updateCodec(codec)
    }

    fun updateAdaptiveBitrate(enabled: Boolean) = viewModelScope.launch {
        coordinator.settingsRepository.updateAdaptiveBitrate(enabled)
    }

    fun updateAutoReconnect(enabled: Boolean) = viewModelScope.launch {
        coordinator.settingsRepository.updateAutoReconnect(enabled)
    }

    fun updateKeepScreenOn(enabled: Boolean) = viewModelScope.launch {
        coordinator.settingsRepository.updateKeepScreenOn(enabled)
    }

    fun completeOnboarding() = viewModelScope.launch {
        coordinator.settingsRepository.setOnboardingCompleted(true)
    }

    fun removePairedDevice(key: String) = viewModelScope.launch {
        coordinator.historyRepository.removePairedDevice(key)
    }

    fun clearHistory() = viewModelScope.launch {
        coordinator.historyRepository.clearHistory()
    }
}
