# DroidCamX Troubleshooting Guide

## 1. Wi-Fi Connection & Discovery Issues
- **PC not appearing in automatic scan:** Confirm phone and PC are on the same subnet (disable AP/Client isolation on guest Wi-Fi). Allow TCP `47471` and UDP `47470` in Windows Defender Firewall.
- **Quick bypass:** Tap **Scan Desktop QR** or enter the Windows PC's IPv4 address manually in the **Connect** tab.

## 2. USB ADB Connection Issues
- Enable **Developer Options** on Android (Settings → About phone → tap Build number 7 times) and turn on **USB debugging**.
- Plug in a **data-capable** USB cable (charge-only cables will not appear in `adb devices`).
- Unlock the Android screen and tap **Always allow from this computer** on the RSA fingerprint dialog.
- Click **Connect USB (ADB)** in DroidCamX Desktop; it runs `adb forward tcp:47472 tcp:47472` automatically.

## 3. Bluetooth Pairing vs Video Streaming
- Bluetooth Classic RFCOMM bandwidth (~1–2 Mbps) is insufficient for smooth 720p/1080p low-latency video.
- DroidCamX intentionally uses Bluetooth for device discovery, automatic Wi-Fi credential handoff, and remote shutter/flip/torch controls, then guides you to Wi-Fi or USB for video streaming.

## 4. Virtual Camera Not Visible in Zoom / Meet / Teams / Discord / OBS
1. Ensure **Start Virtual Camera** is active in DroidCamX Desktop (`Active (Windows 11 Media Foundation)`).
2. Verify `DroidCamX.VirtualCamSource.dll` was registered during installation (`regsvr32 /s DroidCamX.VirtualCamSource.dll` as Administrator).
3. Restart Zoom/Teams/Discord or refresh Video Capture Device properties in OBS Studio so the newly registered camera device is enumerated.
4. Check Windows Privacy Settings → Camera → ensure desktop apps have camera access enabled.

## 5. Long-Duration Thermal & Battery Tips
- Keep **Adaptive Bitrate** enabled in Android Settings so DroidCamX automatically scales bitrate down if battery temperature reaches 42°C+.
- Prefer **USB ADB** mode for multi-hour streams to reduce Wi-Fi radio heat while keeping the phone charged.
