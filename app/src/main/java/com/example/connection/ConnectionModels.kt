package com.example.connection

enum class ConnectionMode(val label: String) {
    WIFI("Wi-Fi"),
    USB("USB"),
    BLUETOOTH("Bluetooth")
}

enum class StreamConnectionState(val label: String) {
    IDLE("Ready"),
    DISCOVERING("Scanning"),
    CONNECTING("Connecting"),
    STREAMING("Live"),
    RECONNECTING("Reconnecting"),
    ERROR("Error")
}

data class DiscoveredPc(
    val id: String,
    val name: String,
    val hostIp: String,
    val port: Int,
    val source: String, // "mDNS", "UDP", "Saved", "Bluetooth"
    val pairingToken: String = "",
    val fingerprint: String = "",
    val virtualCamActive: Boolean = false,
    val lastSeenMs: Long = System.currentTimeMillis()
)

data class UsbTunnelStatus(
    val usbPowerConnected: Boolean = false,
    val adbDebuggingEnabled: Boolean = false,
    val serverListening: Boolean = false,
    val desktopConnected: Boolean = false,
    val tunnelPort: Int = 47472
)

data class BluetoothPeerDevice(
    val name: String,
    val address: String,
    val isBonded: Boolean,
    val isConnected: Boolean = false,
    val discoveredWifiIp: String? = null,
    val discoveredWsPort: Int? = null
)
