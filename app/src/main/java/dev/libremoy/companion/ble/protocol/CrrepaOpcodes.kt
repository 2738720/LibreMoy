package dev.libremoy.companion.ble.protocol

object CrrepaOpcodes {
    // Outgoing (Phone -> Watch)
    const val CMD_SET_ALARM = 0x11          // 17
    const val CMD_TIME_SYSTEM = 0x17        // 23
    const val CMD_QUICK_VIEW = 0x18         // 24 (raise to wake)
    const val CMD_METRIC_SYSTEM = 0x1A      // 26
    const val CMD_HEART_RATE_INTERVAL = 0x1F // 31
    const val CMD_QUERY_ALARMS = 0x21       // 33
    const val CMD_QUERY_TIME_SYSTEM = 0x27  // 39
    const val CMD_QUERY_QUICK_VIEW = 0x28   // 40
    const val CMD_QUERY_METRIC = 0x2A       // 42
    const val CMD_QUERY_LANGUAGE = 0x2B     // 43
    const val CMD_QUERY_HR_INTERVAL = 0x2F  // 47
    const val CMD_SYNC_TIME = 0x31          // 49
    const val CMD_SYNC_SLEEP = 0x32         // 50
    const val CMD_SET_WF_LAYOUT = 0x38      // 56
    const val CMD_QUERY_WF_LAYOUT = 0x39    // 57
    const val CMD_QUERY_SPO2_HIST = 0x3C    // 60
    const val CMD_QUERY_BP_HIST = 0x3D      // 61
    const val CMD_SET_DND = 0x40            // 64 (sedentary / DND via subcmds)
    const val CMD_SEND_NOTIFICATION = 0x41  // 65
    const val CMD_FUTURE_WEATHER = 0x42     // 66
    const val CMD_TODAY_WEATHER = 0x43      // 67
    const val CMD_BOUND_VIBRATION = 0x53    // 83
    const val CMD_STEP_LENGTH = 0x54        // 84
    const val CMD_QUERY_STEPS_CAT = 0x59    // 89
    const val CMD_FIND_WATCH = 0x62         // 98 (also RX Find Phone)
    const val CMD_ENTER_DFU = 0x63          // 99
    const val CMD_START_DYNAMIC_HR = 0x68   // 104
    const val CMD_START_BP = 0x69           // 105
    const val CMD_START_SPO2 = 0x6B         // 107
    const val CMD_UI_FILE_TRANS = 0x6C      // 108
    const val CMD_START_ONCE_HR = 0x6D      // 109
    const val CMD_WF_BG_TRANS = 0x6E        // 110
    const val CMD_TEMP_UNIT = 0x7C          // 124
    const val CMD_BRIGHTNESS = 0x7F         // 127
    const val CMD_CONT_MEASURE = 0x8E       // -114 (continuous SpO2/BP/Temp)
    const val CMD_TODAY_WEATHER_EXT = 0xB5  // -75
    const val CMD_SYNC_HIST_EXT = 0xB6      // -74
    const val CMD_QUERY_DEVICE_INFO = 0xBA  // -70
    const val CMD_QUERY_MSG_LEN = 0xBB      // -69 (also timezone subcmd 7)
    const val CMD_SEDENTARY = 0x25          // 37

    // Incoming (Watch -> Phone)
    const val EVT_ALARM_RESP = 0x21         // 33
    const val EVT_SLEEP_DATA = 0x32         // 50
    const val EVT_HR_HISTORY = 0x35         // 53
    const val EVT_HR_24H = 0x36             // 54
    const val EVT_WF_LAYOUT = 0x39          // 57
    const val EVT_SPO2_CONT = 0x3C          // 60
    const val EVT_BP_CONT = 0x3D            // 61
    const val EVT_TEMP_CONT = 0x3F          // 63
    const val EVT_STEPS_CAT = 0x59          // 89
    const val EVT_FIND_PHONE = 0x62         // 98
    const val EVT_WEATHER_REQ = 0x64        // 100
    const val EVT_CALL_NUMBER = 0x65        // 101
    const val EVT_CAMERA_SHUTTER = 0x66     // 102
    const val EVT_PHONE_OPERATION = 0x67    // 103
    const val EVT_HR_REALTIME = 0x68        // 104
    const val EVT_BP_REALTIME = 0x69        // 105
    const val EVT_SPO2_REALTIME = 0x6B      // 107
    const val EVT_FILE_TRANS_ACK = 0x6C     // 108
    const val EVT_ONCE_HR = 0x6D            // 109
    const val EVT_WF_BG_ACK = 0x6E          // 110
    const val EVT_SOS = 0xA1                // -95
    const val EVT_AI_AGENT = 0xBC           // -68
    const val EVT_DEVICE_INFO = 0xBA        // -70
    const val EVT_MSG_LEN = 0xBB            // -69
    const val EVT_WF_SCREEN_INFO = 0xB4     // -76
    const val EVT_HIST_HR_SPO2 = 0xB6       // -74
    const val EVT_TRAINING = 0xB2           // -78
}

enum class McuPlatform(val id: Int, val label: String) {
    NONE(0, "Unknown"),
    NORDIC(1, "Nordic nRF5x"),
    HUNTERSUN(2, "HunterSun HS662x"),
    REALTEK(3, "Realtek RTK8762x"),
    GOODIX(4, "Goodix GR5515"),
    SIFLI(5, "Sifli SF32LB55x"),
    JIELI(6, "JieLi AC69x/70x"),
    BLUETRUM(7, "Bluetrum AB56x"),
    HISILICON(8, "HiSilicon");

    companion object {
        fun fromId(id: Int): McuPlatform = entries.firstOrNull { it.id == id } ?: NONE
    }
}

enum class PhoneOperationType(val code: Int, val label: String) {
    MUSIC_PLAY_OR_PAUSE(0, "Play / Pause"),
    MUSIC_PREVIOUS(1, "Previous Track"),
    MUSIC_NEXT(2, "Next Track"),
    REJECT_INCOMING(3, "Reject Call"),
    VOLUME_UP(4, "Volume Up"),
    VOLUME_DOWN(5, "Volume Down"),
    MUSIC_PLAY(6, "Play"),
    MUSIC_PAUSE(7, "Pause");

    companion object {
        fun fromCode(code: Int): PhoneOperationType? = entries.firstOrNull { it.code == code }
    }
}

enum class CompressionType(val value: Int) {
    LZO(0),
    RGB_DEDUPLICATION(1),
    RGB_LINE(2),
    BLUETRUM(3),
    RTK_8773(4),
    JIELI(5),
    JIELI_707(21),
    SIFLI(254),
    ORIGINAL(255);

    companion object {
        fun fromValue(v: Int): CompressionType = entries.firstOrNull { it.value == v } ?: ORIGINAL
    }
}

data class DeviceCapabilities(
    val firmwareVersion: String = "",
    val firmwareType: String = "",
    val mcuPlatform: McuPlatform = McuPlatform.NONE,
    val chipId: Int = 0,
    val featureBitmask: Int = 0,
    val screenWidth: Int = 240,
    val screenHeight: Int = 240,
    val thumbWidth: Int = 120,
    val thumbHeight: Int = 120,
    val compressionType: CompressionType = CompressionType.ORIGINAL,
    val maxMessageBytes: Int = 230
) {
    val supportsHeartRate: Boolean get() = true
    val supportsSpO2: Boolean get() = (featureBitmask and 0x02) != 0 || featureBitmask == 0
    val supportsBloodPressure: Boolean get() = (featureBitmask and 0x04) != 0 || featureBitmask == 0
    val supportsWeather: Boolean get() = true
    val supportsCustomWatchFace: Boolean get() = screenWidth > 0 && screenHeight > 0
}
