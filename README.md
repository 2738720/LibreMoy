# LibreMoy

A privacy-first, open-source Android companion app for **MoYoung / Da Fit (`com.crrepa`)** smartwatches — built specifically for the **iTime Elite (`MOY-LNV5-2.0.3`)** and compatible `0000feea` BLE wearables.

## Privacy & Architecture
- **Zero Trackers, Zero Ads, Zero Cloud Lock-In:** No Firebase, AdMob, ByteDance/Pangle, Baidu Location, or MoYoung telemetry.
- **100% Local-First:** All steps, heart rate, sleep, SpO2, blood pressure, temperature, workouts, and battery logs are stored locally in **Room**.
- **Minimal Network Usage:**
  - **Open-Meteo** (`api.open-meteo.com`) for weather sync (no API key, no tracking).
  - **Gemini API** (strictly optional, bring-your-own API key stored in `EncryptedSharedPreferences`).
- **Tech Stack:** Kotlin, Jetpack Compose, Material 3 (Dynamic Color), Hilt, Room, Coroutines/Flow, WorkManager, Jetpack Health Connect, Gradle Kotlin DSL.

## Key Features
- **BLE GATT Layer:** Sequential `Channel`-based GATT command queue, `FE EA` packet framer/reassembler (`fee2`/`fee3`/`fee1`/`fee5`), automatic exponential-backoff reconnect, and `connectedDevice` foreground service with live battery status.
- **Dynamic Capability Detection:** Queries `CRPDeviceInfo` (`0xBA`), `WatchFaceLayout` (`0x39`), and `MessageLength` (`0xBB`) on connect to adapt to exact screen resolution, byte limits, and sensor support.
- **Health Connect Sync:** Full Jetpack Health Connect integration for Steps, Heart Rate, Sleep Sessions, Distance, Calories, and Exercise Sessions with manual and periodic WorkManager sync.
- **Smart Notification Engine:** Per-app toggles, keyword whitelists/blacklists, emoji sanitization, `0x41` UTF-8 byte-limit truncation, Google Maps/Waze turn-by-turn navigation relay, and optional Gemini AI batch summarization.
- **Power-User Tools:** Watch Action Hijacker (remap Camera Shutter `0x66`, Find Phone `0x62`, SOS `0xA1` to Media, Flashlight, Voice Recorder, Gemini Voice, HTTPS Webhook, or Broadcast), Custom Watch Face Studio (RGB565 + `0x6E`/`0x38`), Anti-Leave-Behind, Gym Rest Timer, Battery Analytics, CSV/JSON Export, and a live BLE Protocol Inspector.

## Health Connect Setup
1. Install or update **Health Connect** (built-in on Android 14+, or via Play Store on Android 13 and below).
2. Open **LibreMoy → Settings → Health Connect → Grant Permissions**.
3. Tap **Sync Now** or let the 4-hour background WorkManager job sync automatically.

## Protocol Documentation
See [PROTOCOL.md](PROTOCOL.md) for the full reverse-engineered GATT UUID table, `FE EA` framing specification, opcodes, and stock APK audit.

## Building from Source
```bash
./gradlew assembleRelease
```
To sign release builds locally, create `keystore.properties` (excluded from git) pointing to your `.jks` keystore.
