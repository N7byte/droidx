package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.StatusEmerald

private data class FaqItem(
    val question: String,
    val answer: String
)

@Composable
fun GuideScreen(
    isFirstTimeSetup: Boolean,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onDone)

    val faqs = remember {
        listOf(
            FaqItem(
                "Windows PC does not appear in Wi-Fi scan",
                "Ensure both your Android phone and Windows PC are connected to the same Wi-Fi router (not guest isolation). Allow DroidCamX Desktop through Windows Defender Firewall for TCP port 47471 and UDP port 47470, or scan the QR code / enter the PC IP manually."
            ),
            FaqItem(
                "Virtual camera not showing in Zoom, Meet, Teams, or OBS",
                "On Windows 11 (Build 22000+), DroidCamX uses the native Media Foundation Virtual Camera API (MFCreateVirtualCamera). Click 'Start Virtual Camera' in DroidCamX Desktop first, then restart or refresh camera list in Zoom/OBS. On Windows 10, run the bundled DirectShow filter registration script as Administrator."
            ),
            FaqItem(
                "USB ADB mode stays on 'Waiting for Windows'",
                "Enable Developer Options and USB Debugging on Android, connect a data-capable USB cable, and accept the RSA debugging prompt on your phone. DroidCamX Desktop automatically invokes 'adb forward tcp:47472 tcp:47472'."
            ),
            FaqItem(
                "Why does Bluetooth switch to Wi-Fi or USB for video?",
                "Bluetooth Classic RFCOMM has roughly 1–2 Mbps practical throughput, which cannot sustain low-latency 720p/1080p video. DroidCamX uses Bluetooth for fast device discovery and remote shutter/camera controls, then automatically upgrades video to Wi-Fi or USB."
            ),
            FaqItem(
                "Phone gets warm during long 60 FPS streams",
                "Keep Adaptive Bitrate enabled, switch to 1080p 30 FPS or 720p 30 FPS, or plug in via USB (which both lowers radio power draw and keeps battery charged)."
            )
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!isFirstTimeSetup) {
                IconButton(onClick = onDone, modifier = Modifier.testTag("guide_back_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
            }
            Text(
                text = if (isFirstTimeSetup) "Welcome to DroidCamX" else "Setup & Troubleshooting",
                style = MaterialTheme.typography.headlineMedium
            )
        }

        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
        ) {
            Column {
                Image(
                    painter = painterResource(id = R.drawable.img_setup_hero),
                    contentDescription = "DroidCamX desktop and smartphone setup",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                )
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("3-Step Quick Start", style = MaterialTheme.typography.titleLarge)
                    SetupStepRow("1. Launch DroidCamX Desktop on Windows 11/10.")
                    SetupStepRow("2. Pair via QR code, automatic Wi-Fi discovery, or USB cable.")
                    SetupStepRow("3. Click 'Start Virtual Camera' on Windows, then select 'DroidCamX Virtual Camera' in Zoom, Meet, Teams, Discord, or OBS.")
                }
            }
        }

        Text("Troubleshooting FAQ", style = MaterialTheme.typography.titleLarge)

        faqs.forEach { item ->
            var expanded by remember { mutableStateOf(false) }
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                modifier = Modifier.clickable { expanded = !expanded }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.question,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (expanded) "Collapse" else "Expand",
                            tint = ElectricBlue
                        )
                    }
                    AnimatedVisibility(visible = expanded) {
                        Text(
                            text = item.answer,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (isFirstTimeSetup) {
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onDone,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("finish_onboarding_button")
            ) {
                Text("Get Started")
            }
        }
    }
}

@Composable
private fun SetupStepRow(text: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = StatusEmerald,
            modifier = Modifier.padding(top = 2.dp)
        )
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
