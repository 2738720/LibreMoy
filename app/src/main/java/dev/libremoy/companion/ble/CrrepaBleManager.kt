package dev.libremoy.companion.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.libremoy.companion.ble.protocol.CrrepaOpcodes
import dev.libremoy.companion.ble.protocol.CrrepaProtocolCodec
import dev.libremoy.companion.ble.protocol.CrrepaUuids
import dev.libremoy.companion.ble.protocol.DeviceCapabilities
import dev.libremoy.companion.ble.protocol.FeEaFramer
import dev.libremoy.companion.ble.protocol.FeEaReassembler
import dev.libremoy.companion.ble.protocol.PhoneOperationType
import dev.libremoy.companion.ble.protocol.SleepSummary
import dev.libremoy.companion.ble.protocol.StepSummary
import dev.libremoy.companion.ble.protocol.WatchFaceLayout
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.charset.StandardCharsets
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

enum class BleConnectionState {
    DISCONNECTED,
    SCANNING,
    CONNECTING,
    DISCOVERING_SERVICES,
    READY
}

data class ScannedWatch(
    val name: String,
    val address: String,
    val rssi: Int,
    val isMoYoungCandidate: Boolean
)

data class BlePacketLog(
    val timestampMs: Long = System.currentTimeMillis(),
    val direction: String, // "TX" or "RX"
    val uuidShort: String,
    val hex: String,
    val note: String = ""
)

sealed interface WatchEvent {
    data object CameraShutter : WatchEvent
    data class FindPhone(val active: Boolean) : WatchEvent
    data class PhoneOperation(val op: PhoneOperationType) : WatchEvent
    data class IncomingCallNumber(val number: String) : WatchEvent
    data object SosTriggered : WatchEvent
    data class AiAgentEvent(val subCmd: Int, val data: ByteArray) : WatchEvent
    data object WeatherRequested : WatchEvent
    data class HeartRateSample(val bpm: Int) : WatchEvent
    data class SpO2Sample(val spo2: Int) : WatchEvent
    data class BloodPressureSample(val systolic: Int, val diastolic: Int) : WatchEvent
    data class StepsSample(val summary: StepSummary) : WatchEvent
    data class SleepSample(val summary: SleepSummary) : WatchEvent
    data class BatterySample(val percent: Int) : WatchEvent
    data class UnexpectedDisconnect(val mac: String) : WatchEvent
}

private sealed interface GattOp {
    val done: CompletableDeferred<Boolean>

    data class WriteChar(
        val char: BluetoothGattCharacteristic,
        val value: ByteArray,
        val writeType: Int,
        override val done: CompletableDeferred<Boolean> = CompletableDeferred()
    ) : GattOp

    data class ReadChar(
        val char: BluetoothGattCharacteristic,
        override val done: CompletableDeferred<Boolean> = CompletableDeferred()
    ) : GattOp

    data class EnableNotify(
        val char: BluetoothGattCharacteristic,
        override val done: CompletableDeferred<Boolean> = CompletableDeferred()
    ) : GattOp
}

@SuppressLint("MissingPermission")
@Singleton
class CrrepaBleManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val adapter: BluetoothAdapter? get() = bluetoothManager.adapter

    private val opChannel = Channel<GattOp>(capacity = 256)
    private var activeOp: GattOp? = null
    private val reassembler = FeEaReassembler()

    private var gatt: BluetoothGatt? = null
    private var targetAddress: String? = null
    private var userInitiatedDisconnect = false
    private var reconnectJob: Job? = null
    private var rssiJob: Job? = null
    private var scanJob: Job? = null
    private var negotiatedMtu = 23

    // Cached Characteristics
    private var charCmdWrite: BluetoothGattCharacteristic? = null
    private var charCmdNotify: BluetoothGattCharacteristic? = null
    private var charStepsNotify: BluetoothGattCharacteristic? = null
    private var charFileCtrl: BluetoothGattCharacteristic? = null
    private var charFileData: BluetoothGattCharacteristic? = null
    private var charBattery: BluetoothGattCharacteristic? = null
    private var charFirmwareRev: BluetoothGattCharacteristic? = null
    private var charHeartRate: BluetoothGattCharacteristic? = null

    // Watch Face Transfer state
    private var wfBytes: ByteArray? = null
    private var wfChunkSize: Int = 200
    private val _watchFaceProgress = MutableStateFlow<Int?>(null)
    val watchFaceProgress: StateFlow<Int?> = _watchFaceProgress.asStateFlow()

    // Public Reactive State
    private val _connectionState = MutableStateFlow(BleConnectionState.DISCONNECTED)
    val connectionState: StateFlow<BleConnectionState> = _connectionState.asStateFlow()

    private val _scannedDevices = MutableStateFlow<List<ScannedWatch>>(emptyList())
    val scannedDevices: StateFlow<List<ScannedWatch>> = _scannedDevices.asStateFlow()

    private val _connectedDeviceName = MutableStateFlow<String?>(null)
    val connectedDeviceName: StateFlow<String?> = _connectedDeviceName.asStateFlow()

    private val _connectedMac = MutableStateFlow<String?>(null)
    val connectedMac: StateFlow<String?> = _connectedMac.asStateFlow()

    private val _batteryPercent = MutableStateFlow<Int?>(null)
    val batteryPercent: StateFlow<Int?> = _batteryPercent.asStateFlow()

    private val _rssi = MutableStateFlow<Int?>(null)
    val rssi: StateFlow<Int?> = _rssi.asStateFlow()

    private val _capabilities = MutableStateFlow(DeviceCapabilities())
    val capabilities: StateFlow<DeviceCapabilities> = _capabilities.asStateFlow()

    private val _watchFaceLayout = MutableStateFlow(WatchFaceLayout())
    val watchFaceLayout: StateFlow<WatchFaceLayout> = _watchFaceLayout.asStateFlow()

    private val _latestSteps = MutableStateFlow(StepSummary(0, 0, 0, 0))
    val latestSteps: StateFlow<StepSummary> = _latestSteps.asStateFlow()

    private val _latestHeartRate = MutableStateFlow<Int?>(null)
    val latestHeartRate: StateFlow<Int?> = _latestHeartRate.asStateFlow()

    private val _latestSpO2 = MutableStateFlow<Int?>(null)
    val latestSpO2: StateFlow<Int?> = _latestSpO2.asStateFlow()

    private val _latestBp = MutableStateFlow<Pair<Int, Int>?>(null)
    val latestBp: StateFlow<Pair<Int, Int>?> = _latestBp.asStateFlow()

    private val _latestSleep = MutableStateFlow<SleepSummary?>(null)
    val latestSleep: StateFlow<SleepSummary?> = _latestSleep.asStateFlow()

    private val _discoveredServices = MutableStateFlow<List<String>>(emptyList())
    val discoveredServices: StateFlow<List<String>> = _discoveredServices.asStateFlow()

    private val _packetLogs = MutableStateFlow<List<BlePacketLog>>(emptyList())
    val packetLogs: StateFlow<List<BlePacketLog>> = _packetLogs.asStateFlow()

    private val _watchEvents = MutableSharedFlow<WatchEvent>(extraBufferCapacity = 64)
    val watchEvents: SharedFlow<WatchEvent> = _watchEvents.asSharedFlow()

    init {
        startGattQueueWorker()
    }

    private fun startGattQueueWorker() {
        scope.launch {
            for (op in opChannel) {
                val currentGatt = gatt
                if (currentGatt == null) {
                    op.done.complete(false)
                    continue
                }
                activeOp = op
                val initiated = when (op) {
                    is GattOp.WriteChar -> writeCharacteristicCompat(currentGatt, op.char, op.value, op.writeType)
                    is GattOp.ReadChar -> currentGatt.readCharacteristic(op.char)
                    is GattOp.EnableNotify -> enableNotificationCompat(currentGatt, op.char)
                }
                if (!initiated) {
                    activeOp = null
                    op.done.complete(false)
                    continue
                }
                withTimeoutOrNull(4000L) { op.done.await() } ?: run {
                    activeOp = null
                    op.done.complete(false)
                }
                delay(20L)
            }
        }
    }

    private fun writeCharacteristicCompat(
        gatt: BluetoothGatt,
        char: BluetoothGattCharacteristic,
        value: ByteArray,
        writeType: Int
    ): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(char, value, writeType) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            char.writeType = writeType
            @Suppress("DEPRECATION")
            char.value = value
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(char)
        }
    }

    private fun enableNotificationCompat(gatt: BluetoothGatt, char: BluetoothGattCharacteristic): Boolean {
        gatt.setCharacteristicNotification(char, true)
        val desc = char.getDescriptor(CrrepaUuids.CCCD) ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(desc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            gatt.writeDescriptor(desc)
        }
    }

    // --- Scanning ---

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val addr = device.address ?: return
            val name = result.scanRecord?.deviceName ?: device.name ?: "Unknown BLE"
            val uuids = result.scanRecord?.serviceUuids?.map { it.uuid } ?: emptyList()
            val isMoYoung = uuids.any { it.toString().contains("feea", ignoreCase = true) } ||
                name.contains("iTime", ignoreCase = true) ||
                name.contains("MOY", ignoreCase = true) ||
                addr.equals("D6:91:EF:88:B5:2A", ignoreCase = true)

            val entry = ScannedWatch(name, addr, result.rssi, isMoYoung)
            val current = _scannedDevices.value.toMutableList()
            val idx = current.indexOfFirst { it.address == addr }
            if (idx >= 0) {
                current[idx] = entry
            } else {
                current.add(entry)
            }
            _scannedDevices.value = current.sortedWith(
                compareByDescending<ScannedWatch> { it.isMoYoungCandidate }.thenByDescending { it.rssi }
            )
        }
    }

    fun startScan(durationMs: Long = 10_000L) {
        val scanner = adapter?.bluetoothLeScanner ?: return
        stopScan()
        _scannedDevices.value = emptyList()
        if (_connectionState.value == BleConnectionState.DISCONNECTED) {
            _connectionState.value = BleConnectionState.SCANNING
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        scanner.startScan(null, settings, scanCallback)
        scanJob = scope.launch {
            delay(durationMs)
            stopScan()
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
        if (_connectionState.value == BleConnectionState.SCANNING) {
            _connectionState.value = BleConnectionState.DISCONNECTED
        }
    }

    // --- Connection & Reconnect ---

    fun connect(address: String, deviceName: String? = null) {
        stopScan()
        _scannedDevices.value = emptyList()
        reconnectJob?.cancel()
        userInitiatedDisconnect = false
        targetAddress = address
        _connectedMac.value = address
        if (!deviceName.isNullOrBlank()) _connectedDeviceName.value = deviceName
        openGatt(address)
    }

    fun disconnect() {
        userInitiatedDisconnect = true
        reconnectJob?.cancel()
        rssiJob?.cancel()
        gatt?.disconnect()
        gatt?.close()
        gatt = null
        clearCharacteristics()
        _connectionState.value = BleConnectionState.DISCONNECTED
    }

    private fun openGatt(address: String) {
        val btAdapter = adapter ?: return
        if (!btAdapter.isEnabled) {
            _connectionState.value = BleConnectionState.DISCONNECTED
            return
        }
        val device: BluetoothDevice = btAdapter.getRemoteDevice(address)
        _connectionState.value = BleConnectionState.CONNECTING
        if (!device.name.isNullOrBlank()) _connectedDeviceName.value = device.name
        gatt?.close()
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    private fun scheduleReconnect() {
        val mac = targetAddress ?: return
        if (userInitiatedDisconnect) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            var backoffMs = 1_500L
            while (!userInitiatedDisconnect && _connectionState.value == BleConnectionState.DISCONNECTED) {
                delay(backoffMs)
                if (adapter?.isEnabled == true) {
                    openGatt(mac)
                    break
                }
                backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
            }
        }
    }

    private fun clearCharacteristics() {
        charCmdWrite = null
        charCmdNotify = null
        charStepsNotify = null
        charFileCtrl = null
        charFileData = null
        charBattery = null
        charFirmwareRev = null
        charHeartRate = null
        reassembler.reset()
    }

    // --- GATT Callback ---

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                stopScan()
                _scannedDevices.value = emptyList()
                _connectionState.value = BleConnectionState.DISCOVERING_SERVICES
                gatt.requestMtu(247)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                val mac = gatt.device.address
                val wasReady = _connectionState.value == BleConnectionState.READY
                gatt.close()
                if (this@CrrepaBleManager.gatt == gatt) {
                    this@CrrepaBleManager.gatt = null
                }
                clearCharacteristics()
                rssiJob?.cancel()
                _connectionState.value = BleConnectionState.DISCONNECTED
                if (wasReady && !userInitiatedDisconnect && mac != null) {
                    _watchEvents.tryEmit(WatchEvent.UnexpectedDisconnect(mac))
                }
                scheduleReconnect()
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            negotiatedMtu = if (status == BluetoothGatt.GATT_SUCCESS) mtu else 23
            gatt.discoverServices()
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                disconnect()
                return
            }
            val summary = mutableListOf<String>()
            for (svc in gatt.services) {
                summary.add("SVC ${svc.uuid}")
                for (ch in svc.characteristics) {
                    summary.add("  CHAR ${ch.uuid} (props=${ch.properties})")
                    when (ch.uuid) {
                        CrrepaUuids.CHAR_CMD_WRITE -> charCmdWrite = ch
                        CrrepaUuids.CHAR_CMD_NOTIFY -> charCmdNotify = ch
                        CrrepaUuids.CHAR_STEPS_NOTIFY -> charStepsNotify = ch
                        CrrepaUuids.CHAR_FILE_CTRL -> charFileCtrl = ch
                        CrrepaUuids.CHAR_FILE_DATA -> charFileData = ch
                        CrrepaUuids.CHAR_BATTERY_LEVEL -> charBattery = ch
                        CrrepaUuids.CHAR_FIRMWARE_REV -> charFirmwareRev = ch
                        CrrepaUuids.CHAR_HEART_RATE_MEASUREMENT -> charHeartRate = ch
                    }
                }
            }
            _discoveredServices.value = summary

            scope.launch {
                listOfNotNull(charCmdNotify, charStepsNotify, charHeartRate, charBattery, charFileCtrl).forEach { ch ->
                    enqueue(GattOp.EnableNotify(ch))
                }
                _connectionState.value = BleConnectionState.READY
                probeDeviceAndSync()
                startRssiPolling()
            }
        }

        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (activeOp is GattOp.WriteChar) {
                activeOp?.done?.complete(status == BluetoothGatt.GATT_SUCCESS)
                activeOp = null
            }
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (activeOp is GattOp.EnableNotify) {
                activeOp?.done?.complete(status == BluetoothGatt.GATT_SUCCESS)
                activeOp = null
            }
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                characteristic.value?.let { handleCharacteristicRead(characteristic.uuid, it) }
            }
            if (activeOp is GattOp.ReadChar) {
                activeOp?.done?.complete(status == BluetoothGatt.GATT_SUCCESS)
                activeOp = null
            }
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                handleCharacteristicRead(characteristic.uuid, value)
            }
            if (activeOp is GattOp.ReadChar) {
                activeOp?.done?.complete(status == BluetoothGatt.GATT_SUCCESS)
                activeOp = null
            }
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            characteristic.value?.let { handleCharacteristicNotify(characteristic.uuid, it) }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleCharacteristicNotify(characteristic.uuid, value)
        }

        override fun onReadRemoteRssi(gatt: BluetoothGatt, rssi: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                _rssi.value = rssi
            }
        }
    }

    private suspend fun enqueue(op: GattOp): Boolean {
        opChannel.send(op)
        return op.done.await()
    }

    private fun startRssiPolling() {
        rssiJob?.cancel()
        rssiJob = scope.launch {
            while (_connectionState.value == BleConnectionState.READY) {
                gatt?.readRemoteRssi()
                delay(5_000L)
            }
        }
    }

    private suspend fun probeDeviceAndSync() {
        charFirmwareRev?.let { enqueue(GattOp.ReadChar(it)) }
        charBattery?.let { enqueue(GattOp.ReadChar(it)) }
        charStepsNotify?.let { enqueue(GattOp.ReadChar(it)) }
        sendCommand(CrrepaProtocolCodec.queryDeviceInfo(negotiatedMtu), "Query DeviceInfo")
        sendCommand(CrrepaProtocolCodec.queryWatchFaceLayout(negotiatedMtu), "Query WF Layout")
        sendCommand(CrrepaProtocolCodec.queryMessageLength(negotiatedMtu), "Query Msg Len")
        sendCommand(CrrepaProtocolCodec.syncTime(negotiatedMtu), "Sync Time")
        sendCommand(CrrepaProtocolCodec.syncTimezone(negotiatedMtu), "Sync Timezone")
        sendCommand(CrrepaProtocolCodec.syncSleep(negotiatedMtu), "Sync Sleep")
    }

    suspend fun sendCommand(packet: ByteArray, note: String = "") {
        val ch = charCmdWrite ?: return
        val chunkSize = (negotiatedMtu - 3).coerceAtLeast(20)
        logPacket("TX", "fee2", packet, note)
        for (chunk in FeEaFramer.splitForMtu(packet, chunkSize)) {
            val writeType = if ((ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            } else {
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            }
            enqueue(GattOp.WriteChar(ch, chunk, writeType))
        }
    }

    fun sendCommandAsync(packet: ByteArray, note: String = "") {
        scope.launch { sendCommand(packet, note) }
    }

    fun sendWatchMessage(title: String, body: String, appType: Int = 1) {
        val pkt = CrrepaProtocolCodec.buildNotification(
            appType = appType,
            title = title,
            body = body,
            maxBodyBytes = _capabilities.value.maxMessageBytes,
            mtu = negotiatedMtu
        )
        sendCommandAsync(pkt, "Alert: $title")
    }

    fun logAppEvent(tag: String, message: String) {
        val entry = BlePacketLog(direction = "SYS", uuidShort = tag, hex = message, note = "")
        _packetLogs.value = (listOf(entry) + _packetLogs.value).take(200)
    }

    // --- Watch Face Studio Upload ---

    fun uploadWatchFaceBitmap(
        croppedBitmap: Bitmap,
        timePosition: Int,
        topContent: Int,
        bottomContent: Int,
        textColor: Int
    ) {
        scope.launch {
            val rgb565 = CrrepaProtocolCodec.bitmapToRgb565Bytes(croppedBitmap)
            val md5 = CrrepaProtocolCodec.md5Hex(rgb565)
            wfBytes = rgb565
            wfChunkSize = (negotiatedMtu - 3).coerceIn(20, 256)
            _watchFaceProgress.value = 0

            // Send size header (opcode 0x6E)
            val sizePayload = byteArrayOf(
                ((rgb565.size shr 24) and 0xFF).toByte(),
                ((rgb565.size shr 16) and 0xFF).toByte(),
                ((rgb565.size shr 8) and 0xFF).toByte(),
                (rgb565.size and 0xFF).toByte()
            )
            sendCommand(FeEaFramer.buildPacket(CrrepaOpcodes.CMD_WF_BG_TRANS, sizePayload, negotiatedMtu), "WF Size ${rgb565.size}")

            // Also stream chunks sequentially if device doesn't use index-pull ack, or respond to 0x6E ack
            val fileChar = charFileCtrl ?: charFileData ?: charCmdWrite
            if (fileChar != null) {
                var offset = 0
                while (offset < rgb565.size) {
                    val len = minOf(wfChunkSize, rgb565.size - offset)
                    val chunk = rgb565.copyOfRange(offset, offset + len)
                    enqueue(GattOp.WriteChar(fileChar, chunk, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE))
                    offset += len
                    _watchFaceProgress.value = ((offset * 100L) / rgb565.size).toInt().coerceIn(0, 99)
                }
                val crc = CrrepaProtocolCodec.crc16Modbus(rgb565)
                logPacket("TX", "fee5", byteArrayOf((crc shr 8).toByte(), crc.toByte()), "WF CRC16=$crc")
                sendCommand(
                    FeEaFramer.buildPacket(CrrepaOpcodes.CMD_WF_BG_TRANS, byteArrayOf(0, 0, 0, 0), negotiatedMtu),
                    "WF Commit"
                )
            }
            sendCommand(
                CrrepaProtocolCodec.buildWatchFaceLayoutPacket(timePosition, topContent, bottomContent, textColor, md5, negotiatedMtu),
                "WF Layout"
            )
            _watchFaceProgress.value = 100
            delay(1000)
            _watchFaceProgress.value = null
            wfBytes = null
        }
    }

    // --- Incoming Data Handling ---

    private fun handleCharacteristicRead(uuid: UUID, value: ByteArray) {
        val shortUuid = uuid.toString().substring(4, 8)
        logPacket("RX", shortUuid, value, "Read")
        when (uuid) {
            CrrepaUuids.CHAR_FIRMWARE_REV -> {
                val fw = String(value, StandardCharsets.UTF_8).trim('\u0000')
                _capabilities.value = _capabilities.value.copy(firmwareVersion = fw)
            }
            CrrepaUuids.CHAR_BATTERY_LEVEL -> {
                if (value.isNotEmpty()) {
                    val pct = value[0].toInt() and 0xFF
                    _batteryPercent.value = pct
                    _watchEvents.tryEmit(WatchEvent.BatterySample(pct))
                }
            }
            CrrepaUuids.CHAR_STEPS_NOTIFY -> {
                CrrepaProtocolCodec.parseSteps(value)?.let {
                    _latestSteps.value = it
                    _watchEvents.tryEmit(WatchEvent.StepsSample(it))
                }
            }
        }
    }

    private fun handleCharacteristicNotify(uuid: UUID, value: ByteArray) {
        val shortUuid = uuid.toString().substring(4, 8)
        when (uuid) {
            CrrepaUuids.CHAR_STEPS_NOTIFY -> {
                logPacket("RX", shortUuid, value, "Steps")
                CrrepaProtocolCodec.parseSteps(value)?.let {
                    _latestSteps.value = it
                    _watchEvents.tryEmit(WatchEvent.StepsSample(it))
                }
            }
            CrrepaUuids.CHAR_HEART_RATE_MEASUREMENT -> {
                if (value.size >= 2) {
                    val bpm = value[1].toInt() and 0xFF
                    if (bpm > 0) {
                        _latestHeartRate.value = bpm
                        _watchEvents.tryEmit(WatchEvent.HeartRateSample(bpm))
                    }
                }
            }
            CrrepaUuids.CHAR_BATTERY_LEVEL -> {
                if (value.isNotEmpty()) {
                    val pct = value[0].toInt() and 0xFF
                    _batteryPercent.value = pct
                    _watchEvents.tryEmit(WatchEvent.BatterySample(pct))
                }
            }
            CrrepaUuids.CHAR_CMD_NOTIFY -> {
                val frame = reassembler.feed(value)
                if (frame != null) {
                    logPacket("RX", shortUuid, frame.raw, "Op 0x%02X".format(frame.opcode))
                    dispatchFrame(frame.opcode, frame.payload)
                } else {
                    logPacket("RX", shortUuid, value, "Fragment")
                }
            }
            else -> logPacket("RX", shortUuid, value)
        }
    }

    private fun dispatchFrame(opcode: Int, payload: ByteArray) {
        when (opcode) {
            CrrepaOpcodes.EVT_DEVICE_INFO -> {
                CrrepaProtocolCodec.parseDeviceInfo(payload)?.let { info ->
                    _capabilities.value = _capabilities.value.copy(
                        firmwareType = info.firmwareType,
                        mcuPlatform = info.mcuPlatform,
                        chipId = info.chipId,
                        featureBitmask = info.featureBitmask
                    )
                }
            }
            CrrepaOpcodes.EVT_WF_LAYOUT -> {
                CrrepaProtocolCodec.parseWatchFaceLayout(payload)?.let { layout ->
                    _watchFaceLayout.value = layout
                    _capabilities.value = _capabilities.value.copy(
                        screenWidth = layout.width,
                        screenHeight = layout.height,
                        thumbWidth = layout.thumbWidth,
                        thumbHeight = layout.thumbHeight,
                        compressionType = layout.compressionType
                    )
                }
            }
            CrrepaOpcodes.EVT_MSG_LEN -> {
                if (payload.size >= 3 && payload[0].toInt() == 11) {
                    val maxLen = ((payload[1].toInt() and 0xFF) shl 8) or (payload[2].toInt() and 0xFF)
                    if (maxLen > 20) {
                        _capabilities.value = _capabilities.value.copy(maxMessageBytes = maxLen - 10)
                    }
                }
            }
            CrrepaOpcodes.EVT_SLEEP_DATA -> {
                CrrepaProtocolCodec.parseSleep(payload)?.let { sleep ->
                    _latestSleep.value = sleep
                    _watchEvents.tryEmit(WatchEvent.SleepSample(sleep))
                }
            }
            CrrepaOpcodes.EVT_HR_REALTIME, CrrepaOpcodes.EVT_ONCE_HR -> {
                val bpm = if (payload.isNotEmpty()) payload[0].toInt() and 0xFF else 0
                if (bpm in 30..240) {
                    _latestHeartRate.value = bpm
                    _watchEvents.tryEmit(WatchEvent.HeartRateSample(bpm))
                }
            }
            CrrepaOpcodes.EVT_SPO2_REALTIME -> {
                val spo2 = if (payload.isNotEmpty()) payload[0].toInt() and 0xFF else 0
                if (spo2 in 70..100) {
                    _latestSpO2.value = spo2
                    _watchEvents.tryEmit(WatchEvent.SpO2Sample(spo2))
                }
            }
            CrrepaOpcodes.EVT_BP_REALTIME -> {
                if (payload.size >= 3) {
                    val sys = payload[1].toInt() and 0xFF
                    val dia = payload[2].toInt() and 0xFF
                    if (sys in 60..220 && dia in 40..140) {
                        _latestBp.value = sys to dia
                        _watchEvents.tryEmit(WatchEvent.BloodPressureSample(sys, dia))
                    }
                }
            }
            CrrepaOpcodes.EVT_CAMERA_SHUTTER -> _watchEvents.tryEmit(WatchEvent.CameraShutter)
            CrrepaOpcodes.EVT_FIND_PHONE -> {
                val active = payload.isEmpty() || payload[0].toInt() == 0
                _watchEvents.tryEmit(WatchEvent.FindPhone(active))
            }
            CrrepaOpcodes.EVT_PHONE_OPERATION -> {
                if (payload.isNotEmpty()) {
                    PhoneOperationType.fromCode(payload[0].toInt() and 0xFF)?.let {
                        _watchEvents.tryEmit(WatchEvent.PhoneOperation(it))
                    }
                }
            }
            CrrepaOpcodes.EVT_CALL_NUMBER -> {
                val num = String(payload, StandardCharsets.UTF_8).trim('\u0000')
                if (num.isNotBlank()) _watchEvents.tryEmit(WatchEvent.IncomingCallNumber(num))
            }
            CrrepaOpcodes.EVT_SOS -> _watchEvents.tryEmit(WatchEvent.SosTriggered)
            CrrepaOpcodes.EVT_WEATHER_REQ -> _watchEvents.tryEmit(WatchEvent.WeatherRequested)
            CrrepaOpcodes.EVT_AI_AGENT -> {
                if (payload.size >= 3) {
                    val sub = payload[2].toInt()
                    _watchEvents.tryEmit(WatchEvent.AiAgentEvent(sub, payload))
                }
            }
        }
    }

    private fun logPacket(direction: String, uuidShort: String, bytes: ByteArray, note: String = "") {
        val hex = bytes.joinToString(" ") { "%02X".format(it) }
        val entry = BlePacketLog(direction = direction, uuidShort = uuidShort, hex = hex, note = note)
        val current = _packetLogs.value
        _packetLogs.value = (listOf(entry) + current).take(200)
    }

    fun clearPacketLogs() {
        _packetLogs.value = emptyList()
    }

    fun currentMtu(): Int = negotiatedMtu
}
