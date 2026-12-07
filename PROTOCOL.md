# iTime Elite (`com.crrepa.band.itime` v2.9.19-2) — BLE Protocol & Feasibility Audit

**Target Device:** `MOY-LNV5-2.0.3` (MoYoung / Da Fit `com.crrepa` platform)  
**Device MAC:** `D6:91:EF:88:B5:2A`  
**Source Artifact:** `iTime+Elite_v2.9.19-2_APKPure.xapk` (`com.crrepa.band.itime.apk` + `config.armeabi_v7a.apk`)  
**Scope:** Recon-only static analysis of decompiled Java/XML/native libraries (`jadx`).

---

## 1. Chipset & Firmware Modding Feasibility

### Model Table & Dynamic Configuration (`LNV5`)
- The string `LNV5` is **not hardcoded** in the APK.
- `FirmwareVersionUtils.getFirmwareType("MOY-LNV5-2.0.3")` splits on `"-"` and extracts `"LNV5"` as the firmware type.
- Device capabilities, MCU platform, screen geometry, and firmware updates are resolved **dynamically**:
  1. **Over BLE:** The watch reports `CRPDeviceInfo` (`firmwareType`, `mcuPlatform`, `chipId`, `feature` bitmask) and `CRPWatchFaceLayoutInfo` / `CRPWatchFaceScreenInfo`.
  2. **Over HTTPS:** `FirmwareUpgradePresenter` queries `https://api.moyoung.com/v2/upgrade/factory` (or `/v2/upgrade/beta`) with `version`, `mac`, and `app_version`.

### Supported SoC Platforms & OTA Mechanisms (`CRPMcuPlatform` & `ef7.create()`)
The `com.crrepa.ble` SDK bundles OTA controllers and native libraries for **8 SoC families**:

| `CRPMcuPlatform` ID | SoC Family | Native / SDK Artifacts | OTA Controller / Mechanism |
| :--- | :--- | :--- | :--- |
| `1` (`PLATFORM_NORDIC`) | Nordic nRF51802 / nRF51822 / nRF52832 / nRF52840 | `com.crrepa.ble.nrf.dfu` (`DfuService`) | Nordic Legacy DFU (`00001530-...`) or Secure DFU (`0000fe59-...`) via `w68.java` (enters DFU with opcode `99` / `0x63`, then scans `MacAddrUtils.formatDfuAddress`) |
| `2` (`PLATFORM_HUNTERSUN`) | HunterSun HS6620 / HS6621 | `HsDfuController` (`df8`) | HunterSun custom BLE OTA |
| `3` (`PLATFORM_REALTEK`) | Realtek RTK8762C / RTK8773 | `RtkDfuController`, `com.realsil`, `libRtkAesJni.so` | Realtek DFU (AES-encrypted/signed images via `libRtkAesJni.so`) |
| `4` (`PLATFORM_GOODIX`) | Goodix GR5515 | `com.crrepa.ble.ota.goodix.RestoreFirmwareControllerImpl` | Goodix GR5515 BLE DFU |
| `5` (`PLATFORM_SIFLI`) | Sifli `SFL_01` | `SifliDfuController`, `com.sifli`, `SifliDFUService` | Sifli BLE DFU |
| `6` (`PLATFORM_JIELI`) | JieLi (`JLI`) | `JieliDfuController` (`n78` -> `oa8`), `com.jieli`, `libjl_*.so` | Custom BLE file transfer over opcode `99` (`0x63`) + CRC check (`checkFileCRC`) |
| `7` (`PLATFORM_BLUETRUM`) | Bluetrum (`ZLX`) | Shares `c63` presenter with JieLi | JieLi/Bluetrum OTA flow |
| `8` (`PLATFORM_HISILICON`) | HiSilicon (`HIS`) | `HisiliconDfuController` | HiSilicon BLE/SPP OTA |

### Signature vs. Checksum Verification
- **Cloud Download Check:** `FirmwareUpgradePresenter` verifies downloaded firmware files using **MD5 only** (`HexUtils.checkFileOfMd5`).
- **BLE Transfer Check:** The `oa8` / `n78` transfer layer (used by JieLi/CRREPA file transfers) verifies chunks with a **CRC checksum** (`checkFileCRC`), not an asymmetric signature.
- **Bootloader-Level Enforcement:**
  - If the SoC is **Nordic Secure DFU** (`SecureDfuImpl`), the on-chip bootloader enforces ECDSA-P256 init-packet signature verification if enabled by the OEM.
  - If the SoC is **Realtek**, `libRtkAesJni.so` indicates AES-encrypted/signed firmware images.
  - If the SoC is **JieLi / Bluetrum / HunterSun / Sifli**, bootloader signing varies by OEM fusedef/SDK config, and proprietary binary formats/pinouts are undocumented.

### Verdict: Custom OS Flashing / Firmware Patching
**High Risk / Not Recommended without physical SoC & pinout confirmation.**
- **InfiniTime** targets Nordic `nRF52832` (PineTime pinout) and **Wasp-OS** targets `nRF52832`/`nRF52840`.
- From the APK alone, `LNV5`'s exact `mcuPlatform` (1–8) is unknown until queried over BLE (`CRPDeviceInfo`) or inspected via its GATT services. Modern `MOY-*-2.0.3` watches frequently use JieLi, Realtek, Bluetrum, or Sifli rather than unlocked nRF52832.
- Even if `LNV5` uses an nRF52 or unprotected bootloader, flashing a custom OS without the exact display controller, touch IC, heart-rate sensor, and flash memory pinout/SPI mapping will almost certainly soft-brick or hard-brick the watch.
- **Recommended Path:** Build a **custom privacy-respecting Android companion app** communicating over BLE GATT rather than attempting custom OS flashing.

---

## 2. Confirmed Hardware & BLE Capabilities

### GATT Services & Characteristics (`e48.java`, `u78.java`, `ld8.java`)

#### Primary MoYoung / Da Fit Service
- **Service UUID:** `0000feea-0000-1000-8000-00805f9b34fb` (`feea`)
  - `0000fee1-0000-1000-8000-00805f9b34fb` (`fee1`): Steps / Motion data (Read / Notify)
  - `0000fee2-0000-1000-8000-00805f9b34fb` (`fee2`): Command Write (Phone → Watch)
  - `0000fee3-0000-1000-8000-00805f9b34fb` (`fee3`): Command Response / Event Notify (Watch → Phone)
  - `0000fee5-0000-1000-8000-00805f9b34fb` (`fee5`): File / OTA / WatchFace Transfer
  - `0000fee6-0000-1000-8000-00805f9b34fb` (`fee6`): File / OTA / WatchFace Transfer
  - `0000fee7-0000-1000-8000-00805f9b34fb` (`fee7`): Extended / Audio / Voice
  - `0000fee8-0000-1000-8000-00805f9b34fb` (`fee8`): Extended / Audio / Voice
  - `0000fee9-0000-1000-8000-00805f9b34fb` (`fee9`): HiSilicon / Extended channel
  - `0000feea-0000-1000-8000-00805f9b34fb` (`feea`): HiSilicon / Extended channel

#### Standard Bluetooth SIG Services
- **Device Information (`180a`):**
  - `2a28`: Firmware Version String (e.g., `MOY-LNV5-2.0.3`)
  - `2a29`: Manufacturer / Protocol Version
  - `2a24`: Model / DFU Type
- **Battery Service (`180f`):**
  - `2a19`: Battery Level
- **Heart Rate Service (`180d`):**
  - `2a37`: Heart Rate Measurement (Notify)

#### Secondary / Vendor-Specific Services & Characteristics
- **Service `3802`** → Characteristic `4a02`
- **Extended File / Audio / UART (`ld8.java` / `e48.java`):**
  - `0000ff01-0000-1000-8000-00805f9b34fb`
  - `0000ff02-0000-1000-8000-00805f9b34fb`
  - `0000ff03-0000-1000-8000-00805f9b34fb`
  - `0000ff04-0000-1000-8000-00805f9b34fb`
  - `6e40ff02-b5a3-f393-e0a9-e50e24dcca9e` (Nordic UART-style TX)
  - `6e40ff03-b5a3-f393-e0a9-e50e24dcca9e` (Nordic UART-style RX)
  - `a6ed0402-d344-460a-8075-b9e8ec90d71b`
  - `a6ed0403-d344-460a-8075-b9e8ec90d71b`
- **SPP Classic:** `00001101-0000-1000-8000-00805f9b34fb` (used for BT Audio / HiSilicon / Map Navigation)
- **Nordic DFU Services:**
  - Legacy DFU: `00001530-1212-efde-1523-785feabcd123`
  - Secure DFU: `0000fe59-0000-1000-8000-00805f9b34fb`
  - Buttonless DFU: `8ec90003-f315-4f60-9fb8-838830daea50` / `8ec90004-...`

---

### Packet Framing (`k98.java`)
All proprietary commands on `fee2` / `fee3` use the `FE EA` frame format:
```text
Byte 0: 0xFE (-2)
Byte 1: 0xEA (-22)
Byte 2: Flags/Length-Hi (0x10 if MTU==20, 0x20 if len<=255, or (len>>8)+0x20 if len>255)
Byte 3: Length-Lo (total packet length = payload.length + 5)
Byte 4: Opcode (1 byte, signed/unsigned byte)
Byte 5+: Payload
```

---

### Protocol Opcodes & Capabilities (SDK-Wide; `LNV5` Support Queried via `CRPDeviceInfo`)
Because `LNV5` is not hardcoded, the exact subset active on `MOY-LNV5-2.0.3` is determined by querying `CRPDeviceInfo` (`feature` bitmask) and `CRPFunctionInfo` over BLE. The protocol supports:

#### A. Health Sensors (`l38.java` & `y48.java`)
- **Steps / Calories / Distance:** `fee1` characteristic + `syncStep()` (`ac8.g()`), `CRPStepsCategoryChangeListener` (opcode `89` / `0x59`), `CRPCaloriesCategoryChangeListener` (`-6` / `0xFA`), `CRPDistanceCategoryChangeListener` (`-3` / `0xFD`).
- **Heart Rate:** `2a37` + `startMeasureOnceHeartRate()` / `startMeasureDynamicRate()` / `stopMeasureOnceHeartRate()` / `stopMeasureDynamicRtae()` + 24h & history HR (`-74` / `0xB6`).
- **Blood Oxygen (SpO2):** `startMeasureBloodOxygen()` / `stopMeasureBloodOxygen()`, continuous/history (`60` / `0x3C`, `-114` / `0x8E`).
- **Blood Pressure:** `startMeasureBloodPressure()` / `stopMeasureBloodPressure()`, (`105` / `0x69`, `-114` / `0x8E`).
- **Sleep (incl. REM & Nap):** `syncSleep()` / `syncRemSleep()` (opcodes `50` / `0x32` and `-74` / `0xB6`).
- **Body Temperature:** `startMeasureTemp()` / `stopMeasureTemp()`, continuous/timing (`63` / `0x3F`, `-114` / `0x8E`).
- **Workouts / Training:** `startMovement(byte)` (`104` / `0x68`), history/realtime training (`-78` / `0xB2`).
- **Additional Sensors in SDK:** HRV (`startMeasureHrv()` / `startMeasureNewHrv()`), Stress (`startMeasureStress()`), Breath Rate (`startMeatureBreathRate()`), ECG (`stopECGMeasure()`), Hamon Band PPG (`d1()`, `-73` / `0xB7` range).

#### B. Interactive Triggers (Watch → Phone, `y48.java`)
- **Camera Shutter:** Opcode `102` (`0x66`) → `CRPCameraOperationListener.onTakePhoto()`
- **Find Phone:** Opcode `98` (`0x62`) → `CRPFindPhoneListener.onFindPhone()` / `onFindPhoneComplete()`
- **Music Controls & Call Reject:** Opcode `103` (`0x67`) → `CRPPhoneOperationListener.onOperationChange(int)` (`CRPPhoneOperationType`):
  - `0`: `MUSIC_PLAY_OR_PAUSE`
  - `1`: `MUSIC_PREVIOUS`
  - `2`: `MUSIC_NEXT`
  - `3`: `REJECT_INCOMING`
  - `4`: `VOLUME_UP`
  - `5`: `VOLUME_DOWN`
  - `6`: `MUSIC_PLAY`
  - `7`: `MUSIC_PAUSE`
- **Incoming Call Number:** Opcode `101` (`0x65`) → `CRPCallNumberListener.onCallNumber(String)`
- **Voice Assistant / AI Agent / Mic Trigger:** `CRPAiAgentListener` (`onActivateRecording`, `onStartRecording`, `onStopRecording`, `onAskQuestion`, `onCancel`) and `CRPOfflineVoiceListener` / `CRPChatChangeListener`.
- **SOS Trigger:** Opcode `-95` (`0xA1`) → `CRPSosChangeListener.onSos()`.

#### C. Incoming Data (Phone → Watch, `l38.java` & `q48.java`)
- **Notifications (`sendMessage`, Opcode `65` / `0x41`):**
  - Byte `0`: Notification app/type ID (`j78.a(type, versionCode) & 0xFF`).
  - **Emoji Filtering:** Emojis are stripped/replaced via `EmojiFilter`.
  - **UTF-8 Byte Limits (`q48.java`):**
    - Title (before `":"`): Max **64 UTF-8 bytes**.
    - Phone Call (`type == 0`): Max **38 UTF-8 bytes**.
    - Device-reported max (`queryMessageLength`): `maxByteLength - 10` UTF-8 bytes.
    - HunterSun (`isHs`): **180 UTF-8 bytes**.
    - Small Screen (`isSmallScreen`): **92 UTF-8 bytes**.
    - Default: **230 UTF-8 bytes** (truncated with `…` `U+2026`).
- **Weather:** `sendTodayWeather()` / `sendFutureWeather()` (watch requests updates via opcode `100` / `0x64` → `onUpdateWeather()`).
- **Alarms & Reminders:** `sendAlarm(CRPAlarmInfo)`, Sedentary Reminder, Drink Water Reminder, Hand Washing Reminder, Pill Reminder, Physiological Period, Calendar Events.
- **Time & Timezone:** `syncTime()` + `sendCurrentTimezone()`.

#### D. Watch Face Support (`l38.java`, `go8.java`, `CRPWatchFaceLayoutInfo.java`, `CRPUiTransInitiator.java`)
- **Screen Resolution:** Not hardcoded for `LNV5`. Queried from the watch at runtime via:
  - `queryWatchFaceLayout()` (Opcode `57` / `0x39`) → returns `width`, `height`, `thumWidth`, `thumHeight`, `compressionType` (defaults to `240x240` `ORIGINAL` if older 37-byte payload).
  - `queryWatchFaceScreenInfo()` (Opcode `-76` / `0xB4`, subcmd `20`).
- **Custom Photo / Watch Face `.bin` Uploads:** Supported!
  - Full `.bin` watch face upload via `CRPUiTransInitiator` (Opcode `108` / `0x6C`, chunked + CRC-checked).
  - Custom background photo upload via `sendWatchFaceBackground(CRPWatchFaceBackgroundInfo, ...)`.
  - Supported `CompressionType` formats: `LZO (0)` (`libminilzo.so`), `RGB_DEDUPLICATION (1)`, `RGB_LINE (2)`, `BLUETRUM (3)`, `RTK_8773 (4)`, `JIELI (5)` (`libjl_bmp_convert.so`), `JIELI_707 (21)`, `SIFLI (254)` (`libezipmy.so`), `ORIGINAL (255)`.

#### E. Undocumented / Specialized Protocol Features in BLE Layer
- **Muslim Prayer / Qibla / Tasbih:** `sendMuslimLocation`, `sendMuslimPrayerCalculationType`, `CRPMuslimTasbihSettingCallback`.
- **WhatsApp / Reply-App Quick Reply:** `CRPReplyAppConfigInfo` (microphone recording trigger + quick reply messages).
- **AI Watch Face & AI Chat Agent:** `CRPAiWatchFaceChangeListener`, `CRPAiAgentListener`, `sendChatResponse`.
- **Electronic Cards / Stocks / World Clock / Offline Maps / Local Video / Tidal:** `CRPElectronicCardInfo`, `CRPStockInfo`, `CRPOfflineMapInfo`, `CRPLocalVideoInfo`, `CRPTidalCallback`.
- **Test Mode / Factory / Hamon Band Raw PPG:** `CRPDeviceTestModeCallback`, `CRPHamonBandChangeListener` (raw PPG integer arrays + body temperature).

---

## 3. Spyware / Tracker Audit

### Bundled Ad & Mediation SDKs
- **TradPlus** (`com.tradplus.*`) — ad mediation
- **ByteDance / Pangle / TikTok** (`com.bytedance.sdk.openadsdk.*`, `com.bykv.*`, `com.pgl.*`, `com.tiktok.*`; native libs: `libbuffer_pgl.so`, `libfile_lock_pgl.so`, `libpglarmor.so`, `libtobEmbedPagEncrypt.so`, `libtt_ugen_layout.so`)
- **Google AdMob / Play Services Ads** (`com.google.android.gms.ads.*`)
- **Meta / Facebook Audience Network** (`com.facebook.ads.*`)
- **Mintegral** (`com.mbridge.msdk.*`)
- **InMobi** (`com.inmobi.ads.*`)
- **Vungle / Liftoff** (`com.vungle.ads.*`)
- **MoYoung Splash Ads** (`com.crrepa.band.my.moyoungad.SplashAdvertisementActivity`)

### Analytics, Telemetry & Location SDKs
- **ByteDance / Volcengine APMInsight** (`com.apm.*`, `libapminsighta.so`, `libapminsightb.so`)
- **Baidu Maps & Location SDK** (`com.baidu.*`, `libBaiduMapSDK_base_v7_6_5.so`, `liblocSDK8b.so`, background service `com.baidu.location.f`)
- **Firebase** (`com.google.firebase.*`)

### Domains & Security Red Flags
- **Domains:** `api.moyoung.com`, `wr.moyoung.com`, `sdk-dafit.moyoung.com`, `pollux-access.moyoung.com`, `www.openwearplay.com`, `www.strava.com`
- **Cleartext HTTP Permitted:** `AndroidManifest.xml` sets `android:usesCleartextTraffic="true"` and `network_security_config.xml` sets `<base-config cleartextTrafficPermitted="true"/>`, allowing unencrypted HTTP traffic.
- **Aggressive Permissions:** `READ_LOGS`, `MEDIA_PROJECTION`, `READ_CALL_LOG`, `READ_SMS`, `READ_CONTACTS`, `RECORD_AUDIO`, `ACCESS_BACKGROUND_LOCATION`, `com.google.android.gms.permission.AD_ID`, `ACCESS_ADSERVICES_AD_ID`, `ACCESS_ADSERVICES_ATTRIBUTION`, `ACCESS_ADSERVICES_TOPICS`.
