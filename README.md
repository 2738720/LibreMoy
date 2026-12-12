<div align="center">

# LibreMoy

**A privacy-first, open-source Android companion app for MoYoung / Da Fit (`com.crrepa`) smartwatches — built and verified for the iTime Elite (`MOY-LNV5-2.0.3`, `320x380`) and compatible `0000feea` BLE wearables.**

[![Android](https://img.shields.io/badge/Platform-Android%208.0+-3DDC84?style=for-the-badge&logo=android&logoColor=white)](#building-from-source)
[![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](#privacy--architecture)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](#privacy--architecture)
[![Buy Me a Coffee](https://img.shields.io/badge/Buy%20Me%20a%20Coffee-Support%20Project-FFDD00?style=for-the-badge&logo=buy-me-a-coffee&logoColor=black)](https://buymeacoffee.com/ovi33)

[Protocol Docs](PROTOCOL.md) · [Health Connect Setup](#health-connect-setup) · [Support LibreMoy](#keep-libremoy-free-private--ad-free)

</div>

---

## Privacy & Architecture
- **Zero Trackers, Zero Ads, Zero Cloud Lock-In:** No Firebase, AdMob, ByteDance/Pangle, Baidu Location, or MoYoung telemetry.
- **100% Local-First:** All steps, heart rate, sleep, workouts, battery logs, location pins, and voice recordings/transcripts are stored locally in **Room**.
- **Minimal Network Usage:**
  - **Open-Meteo** (`api.open-meteo.com` & `geocoding-api.open-meteo.com`) for city search and weather sync (no API key, no tracking).
  - **Gemini API** (strictly optional, bring-your-own API key stored in `EncryptedSharedPreferences`, supporting `gemini-3.8-flash` and `gemini-3.5-flash-lite`).
- **Tech Stack:** Kotlin, Jetpack Compose, Material 3 (Dynamic Color), Hilt, Room, Coroutines/Flow, WorkManager, Jetpack Health Connect, Gradle Kotlin DSL.

## Key Features
- **BLE GATT Engine:** Sequential `Channel`-based GATT command queue, `FE EA` packet framer/reassembler (`fee2`/`fee3`/`fee1`/`fee5`), automatic scan cleanup on connect, exponential-backoff reconnect, and `connectedDevice|microphone` foreground service.
- **Background Microphone Engine (Locked-Screen Ready):**
  - **Lecture Mode & Auto AI Note-Taker:** Toggle `.m4a` AAC recording from the watch (`0x66`) or app even with the screen off (partial `WakeLock` + dynamic foreground service promotion), with optional automatic Gemini transcription, structured study notes, and Markdown (`.md`) export.
  - **Watch-to-Gemini Voice Bridge:** Records spoken audio directly via the phone (or optional Watch Bluetooth Mic) and pushes concise answers back to the watch screen with optional TTS read-aloud.
- **Expanded Watch Action Hijacker:** Remap `0x66` Camera Shutter, `0x62` Find Phone, `0xA1` SOS, and `0x67` Media Play/Pause to 15 actions including Lecture Recorder, Ask Gemini, Media Controls, Volume, Flashlight, Gym Rest Timer, Ringer Mode, DND Toggle, Location Pin, Speak Status (TTS), HTTPS Webhook, and Custom Broadcast.
- **Dashboard & Health Connect:** Step goal progress + streak, Heart Rate Zones & Resting HR + line charts across Day/Week/Month, Readiness/Recovery score (0–100), Sleep breakdown, Gym Rest Timer, Battery Analytics, CSV/JSON export, and full Jetpack Health Connect sync.
- **Watch Face Studio (`320x380`):** Gallery photo upload + 6 built-in programmatic presets + Live-Data Background Baker (weather, next calendar event, step goal bar, custom tag) with live preview.
- **Smart Notifications:** Full `QUERY_ALL_PACKAGES` app picker with `"Show system apps"` toggle, keyword filters, emoji sanitization, UTF-8 byte truncation, and Google Maps/Waze turn-by-turn navigation relay.

## Health Connect Setup
1. Install or update **Health Connect** (built-in on Android 14+, or via Play Store on Android 13 and below).
2. Open **LibreMoy → Settings → Health Connect → Grant Permissions**.
3. Tap **Sync Now** or let the 4-hour background WorkManager job sync automatically.

## Protocol Documentation
See [PROTOCOL.md](PROTOCOL.md) for the reverse-engineered GATT UUID table, `FE EA` framing specification, opcodes, and stock APK audit.

## Building from Source
```bash
./gradlew assembleRelease
```
To sign release builds locally, create `keystore.properties` (excluded from git) pointing to your `.jks` keystore.

---

## Keep LibreMoy Free, Private & Ad-Free

Stock Da Fit / MoYoung companion apps are notorious for **intrusive full-screen ads, third-party ad networks (ByteDance/Pangle, Baidu, AdMob), and forced cloud accounts**—while locking away basic hardware features on the watch you already paid for.

LibreMoy was built from scratch—reverse-engineering raw `FE EA` BLE packets, custom watch face bitmaps, and hardware button opcodes by hand—so you get **full Health Connect sync, custom watch faces, locked-screen lecture recording, and Watch-to-Gemini AI** with zero telemetry and zero paywalls.

If LibreMoy rescued your smartwatch from a bloated stock app or saved you from buying a $300+ flagship watch, consider buying me a coffee! Even **$3 or $5** directly funds test watches, new firmware protocol reverse-engineering, and ongoing updates.

<div align="center">

<a href="https://buymeacoffee.com/ovi33" target="_blank">
  <img src="https://cdn.buymeacoffee.com/buttons/v2/default-yellow.png" alt="Buy Me A Coffee" height="64" />
</a>

<br/>

<sub>**Direct link:** [buymeacoffee.com/ovi33](https://buymeacoffee.com/ovi33) · No account required</sub>

</div>
