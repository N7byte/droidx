package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.connection.ConnectionMode
import com.example.protocol.ProtocolConstants
import com.example.ui.DroidCamViewModel
import com.example.ui.components.ConnectionModeSelector
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.RoyalPurple
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald

@Composable
fun ConnectScreen(
    viewModel: DroidCamViewModel,
    onOpenQrScanner: () -> Unit,
    onConnectedNavigateStudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    val discoveredPcs by viewModel.discoveredPcs.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanningWifi.collectAsStateWithLifecycle()
    val localIp by viewModel.localIpAddress.collectAsStateWithLifecycle()
    val usbStatus by viewModel.usbStatus.collectAsStateWithLifecycle()
    val btPeers by viewModel.bluetoothPeers.collectAsStateWithLifecycle()
    val btConnected by viewModel.connectedBluetoothPeer.collectAsStateWithLifecycle()
    val btMsg by viewModel.bluetoothStatusMessage.collectAsStateWithLifecycle()
    val pairedDevices by viewModel.pairedDevices.collectAsStateWithLifecycle()

    LaunchedEffect(session.mode) {
        when (session.mode) {
            ConnectionMode.WIFI -> viewModel.startWifiDiscovery()
            ConnectionMode.USB -> viewModel.refreshUsbStatus()
            ConnectionMode.BLUETOOTH -> {}
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Connect to Windows PC", style = MaterialTheme.typography.headlineMedium)
        Text(
            text = "Choose Wi-Fi WebRTC, USB ADB low-latency tunnel, or Bluetooth remote companion.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        ConnectionModeSelector(
            selectedMode = session.mode,
            onModeSelected = { viewModel.selectMode(it) }
        )

        when (session.mode) {
            ConnectionMode.WIFI -> WifiConnectTab(
                localIp = localIp,
                isScanning = isScanning,
                discoveredPcs = discoveredPcs,
                pairedDevices = pairedDevices,
                onRefreshScan = { viewModel.startWifiDiscovery() },
                onOpenQrScanner = onOpenQrScanner,
                onConnectPc = { pc ->
                    viewModel.connectToPc(pc)
                    onConnectedNavigateStudio()
                },
                onConnectManual = { host, port, token ->
                    viewModel.connectManual(host, port, token)
                    onConnectedNavigateStudio()
                }
            )

            ConnectionMode.USB -> UsbConnectTab(
                usbStatus = usbStatus,
                onRefreshUsb = { viewModel.refreshUsbStatus() },
                onStartUsbServer = {
                    viewModel.startUsbTunnel()
                    onConnectedNavigateStudio()
                }
            )

            ConnectionMode.BLUETOOTH -> BluetoothConnectTab(
                btPeers = btPeers,
                connectedPeer = btConnected,
                statusMessage = btMsg,
                onScan = { viewModel.scanBluetooth() },
                onConnectPeer = { viewModel.connectBluetooth(it) },
                onDisconnect = { viewModel.disconnectBluetooth() },
                onSendRemoteCmd = { viewModel.sendBluetoothControl(it) },
                onSwitchToWifi = { viewModel.selectMode(ConnectionMode.WIFI) },
                onSwitchToUsb = { viewModel.selectMode(ConnectionMode.USB) }
            )
        }
    }
}

@Composable
private fun WifiConnectTab(
    localIp: String,
    isScanning: Boolean,
    discoveredPcs: List<com.example.connection.DiscoveredPc>,
    pairedDevices: List<com.example.data.PairedDeviceEntity>,
    onRefreshScan: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onConnectPc: (com.example.connection.DiscoveredPc) -> Unit,
    onConnectManual: (String, Int, String) -> Unit
) {
    var manualIp by remember { mutableStateOf(pairedDevices.firstOrNull()?.hostIp ?: "") }
    var manualPort by remember { mutableStateOf(ProtocolConstants.DEFAULT_WS_PORT.toString()) }
    var manualToken by remember { mutableStateOf(pairedDevices.firstOrNull()?.pairingToken ?: "") }

    // QR Pair Hero Card
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ElectricBlue.copy(alpha = 0.16f),
                modifier = Modifier.size(52.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.QrCodeScanner,
                    contentDescription = null,
                    tint = ElectricBlue,
                    modifier = Modifier.padding(12.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Instant QR Pairing", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Scan the QR code in DroidCamX Desktop for encrypted pairing.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = onOpenQrScanner,
                modifier = Modifier.testTag("scan_qr_button")
            ) {
                Text("Scan")
            }
        }
    }

    // Local IP & Auto-Discovery Header
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text("Nearby Windows PCs", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Phone Wi-Fi IP: $localIp",
                style = MaterialTheme.typography.labelMedium,
                color = ElectricBlue
            )
        }
        IconButton(onClick = onRefreshScan, modifier = Modifier.testTag("refresh_wifi_scan")) {
            if (isScanning) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Rounded.Refresh, contentDescription = "Rescan LAN")
            }
        }
    }

    if (discoveredPcs.isEmpty()) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Wifi,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp)
                )
                Text("Listening for DroidCamX Desktop on LAN…", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Make sure your PC and phone are on the same Wi-Fi network, or connect manually below.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    } else {
        discoveredPcs.forEach { pc ->
            Card(
                onClick = { onConnectPc(pc) },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, StatusEmerald.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Rounded.Computer, contentDescription = null, tint = StatusEmerald)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(pc.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${pc.hostIp}:${pc.port} • ${pc.source}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(onClick = { onConnectPc(pc) }) {
                        Text("Connect")
                    }
                }
            }
        }
    }

    // Manual IP Connection Card
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Manual IP Connection", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = manualIp,
                    onValueChange = { manualIp = it },
                    label = { Text("PC IP Address") },
                    placeholder = { Text("192.168.1.100") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(2f)
                        .testTag("manual_ip_input")
                )
                OutlinedTextField(
                    value = manualPort,
                    onValueChange = { manualPort = it.filter(Char::isDigit) },
                    label = { Text("Port") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("manual_port_input")
                )
            }
            OutlinedTextField(
                value = manualToken,
                onValueChange = { manualToken = it },
                label = { Text("Pairing Token (Optional if open LAN)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("manual_token_input")
            )
            GradientPrimaryButton(
                text = "Connect via Wi-Fi",
                icon = Icons.Rounded.Link,
                isActiveStreaming = false,
                onClick = {
                    val port = manualPort.toIntOrNull() ?: ProtocolConstants.DEFAULT_WS_PORT
                    onConnectManual(manualIp, port, manualToken)
                },
                modifier = Modifier.fillMaxWidth(),
                testTag = "manual_wifi_connect_button"
            )
        }
    }
}

@Composable
private fun UsbConnectTab(
    usbStatus: com.example.connection.UsbTunnelStatus,
    onRefreshUsb: () -> Unit,
    onStartUsbServer: () -> Unit
) {
    val context = LocalContext.current

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_usb_guide),
                contentDescription = "USB cable connection illustration",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            )
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("USB ADB Tunnel Status", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onRefreshUsb, modifier = Modifier.testTag("refresh_usb_button")) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh USB status")
                    }
                }

                UsbCheckRow(
                    label = "USB Cable Connected",
                    ok = usbStatus.usbPowerConnected,
                    detail = if (usbStatus.usbPowerConnected) "Detected" else "Plug USB-C cable into PC"
                )
                UsbCheckRow(
                    label = "USB Debugging (ADB)",
                    ok = usbStatus.adbDebuggingEnabled,
                    detail = if (usbStatus.adbDebuggingEnabled) "Enabled" else "Enable in Developer Options"
                )
                UsbCheckRow(
                    label = "ADB Tunnel Listener",
                    ok = usbStatus.serverListening,
                    detail = if (usbStatus.serverListening) "Listening on 127.0.0.1:${usbStatus.tunnelPort}" else "Ready to start"
                )
                UsbCheckRow(
                    label = "Desktop ADB Link",
                    ok = usbStatus.desktopConnected,
                    detail = if (usbStatus.desktopConnected) "Windows connected" else "Waiting for DroidCamX Desktop"
                )

                Spacer(Modifier.height(4.dp))

                GradientPrimaryButton(
                    text = if (usbStatus.serverListening) "Open Live USB Studio" else "Start USB Webcam Tunnel",
                    icon = Icons.Rounded.Usb,
                    isActiveStreaming = false,
                    onClick = onStartUsbServer,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "start_usb_tunnel_button"
                )

                if (!usbStatus.adbDebuggingEnabled) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                            }.onFailure {
                                context.startActivity(Intent(Settings.ACTION_SETTINGS))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open Developer Options")
                    }
                }
            }
        }
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("USB Debugging Quick Setup", style = MaterialTheme.typography.titleMedium)
            Text("1. Open Android Settings → About phone → tap Build number 7 times.", style = MaterialTheme.typography.bodyMedium)
            Text("2. Go to System → Developer options → enable USB debugging.", style = MaterialTheme.typography.bodyMedium)
            Text("3. Connect USB cable and tap Always allow from this computer.", style = MaterialTheme.typography.bodyMedium)
            Text("4. DroidCamX Desktop automatically forwards TCP port 47472 over ADB.", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun UsbCheckRow(label: String, ok: Boolean, detail: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
                contentDescription = null,
                tint = if (ok) StatusEmerald else StatusAmber,
                modifier = Modifier.size(18.dp)
            )
            Text(label, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
        }
        Text(
            text = detail,
            style = MaterialTheme.typography.labelMedium,
            color = if (ok) StatusEmerald else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun BluetoothConnectTab(
    btPeers: List<com.example.connection.BluetoothPeerDevice>,
    connectedPeer: com.example.connection.BluetoothPeerDevice?,
    statusMessage: String,
    onScan: () -> Unit,
    onConnectPeer: (String) -> Unit,
    onDisconnect: () -> Unit,
    onSendRemoteCmd: (String) -> Unit,
    onSwitchToWifi: () -> Unit,
    onSwitchToUsb: () -> Unit
) {
    val btPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.all { it }) {
            onScan()
        }
    }

    val requestAndScan = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            btPermLauncher.launch(
                arrayOf(
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT
                )
            )
        } else {
            onScan()
        }
    }

    // Bandwidth Advisory Banner
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = RoyalPurple.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, RoyalPurple.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Bluetooth, contentDescription = null, tint = RoyalPurple)
                Text("Discovery & Remote Control Mode", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                text = "Bluetooth pairs your Windows PC and sends remote shutter/camera controls. " +
                    "For smooth HD video streaming, DroidCamX recommends Wi-Fi or USB.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onSwitchToWifi, modifier = Modifier.weight(1f)) {
                    Text("Use Wi-Fi Video")
                }
                OutlinedButton(onClick = onSwitchToUsb, modifier = Modifier.weight(1f)) {
                    Text("Use USB Video")
                }
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = statusMessage,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Button(onClick = requestAndScan, modifier = Modifier.testTag("bt_scan_button")) {
            Icon(Icons.Rounded.BluetoothSearching, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Scan")
        }
    }

    if (connectedPeer != null) {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = BorderStroke(1.dp, StatusEmerald.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Connected: ${connectedPeer.name}", style = MaterialTheme.typography.titleMedium)
                        Text(connectedPeer.address, style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(onClick = onDisconnect) {
                        Text("Disconnect")
                    }
                }
                Text("Remote Controls", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { onSendRemoteCmd("SHUTTER") }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Shutter")
                    }
                    FilledTonalButton(onClick = { onSendRemoteCmd("SWITCH_CAMERA") }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Cameraswitch, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Flip")
                    }
                    FilledTonalButton(onClick = { onSendRemoteCmd("TOGGLE_TORCH") }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.FlashlightOn, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Torch")
                    }
                }
            }
        }
    }

    btPeers.forEach { peer ->
        Card(
            onClick = { onConnectPeer(peer.address) },
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(peer.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "${peer.address} • ${if (peer.isBonded) "Paired" else "Nearby"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(onClick = { onConnectPeer(peer.address) }) {
                    Text(if (peer.isConnected) "Active" else "Connect")
                }
            }
        }
    }
}
