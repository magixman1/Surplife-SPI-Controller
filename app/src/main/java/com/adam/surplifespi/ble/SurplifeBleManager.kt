package com.adam.surplifespi.ble

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class ScannedBleDevice(
    val name: String,
    val address: String,
    val rssi: Int,
    val isLikelySurplife: Boolean
)

enum class ConnectionStatus {
    DISCONNECTED,
    SCANNING,
    CONNECTING,
    CONNECTED
}

@SuppressLint("MissingPermission")
class SurplifeBleManager(private val context: Context) {

    private val bluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

    private val _connectionStatus = MutableStateFlow(ConnectionStatus.DISCONNECTED)
    val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

    private val _scannedDevices = MutableStateFlow<List<ScannedBleDevice>>(emptyList())
    val scannedDevices: StateFlow<List<ScannedBleDevice>> = _scannedDevices.asStateFlow()

    private val _connectedDeviceName = MutableStateFlow<String?>(null)
    val connectedDeviceName: StateFlow<String?> = _connectedDeviceName.asStateFlow()

    private val _connectedDeviceAddress = MutableStateFlow<String?>(null)
    val connectedDeviceAddress: StateFlow<String?> = _connectedDeviceAddress.asStateFlow()

    private val _statusMessage = MutableStateFlow("Ready to scan for Surplife SPI controller")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    private var bluetoothGatt: BluetoothGatt? = null
    private var writeCharacteristic: BluetoothGattCharacteristic? = null
    private var sequenceCounter = 1
    private val handler = Handler(Looper.getMainLooper())

    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val address = device.address ?: return
            val rawName = result.scanRecord?.deviceName ?: device.name ?: "Unknown BLE Device"

            val lower = rawName.lowercase()
            val isSurplife = lower.contains("lednet") ||
                lower.contains("surplife") ||
                lower.contains("zengge") ||
                lower.contains("ble") ||
                lower.contains("spi") ||
                lower.contains("magic")

            val currentList = _scannedDevices.value.toMutableList()
            val existingIndex = currentList.indexOfFirst { it.address == address }
            val entry = ScannedBleDevice(
                name = rawName,
                address = address,
                rssi = result.rssi,
                isLikelySurplife = isSurplife
            )

            if (existingIndex >= 0) {
                currentList[existingIndex] = entry
            } else {
                currentList.add(entry)
            }

            // Prioritize Surplife/LEDnet devices at the top, then sort by signal strength
            _scannedDevices.value = currentList.sortedWith(
                compareByDescending<ScannedBleDevice> { it.isLikelySurplife }
                    .thenByDescending { it.rssi }
            )
        }

        override fun onScanFailed(errorCode: Int) {
            _statusMessage.value = "BLE scan failed (Error $errorCode)"
            if (_connectionStatus.value == ConnectionStatus.SCANNING) {
                _connectionStatus.value = ConnectionStatus.DISCONNECTED
            }
        }
    }

    fun startScan() {
        val scanner = bluetoothAdapter?.bluetoothLeScanner
        if (scanner == null || !isBluetoothEnabled()) {
            _statusMessage.value = "Bluetooth is turned off. Please enable Bluetooth."
            return
        }

        _scannedDevices.value = emptyList()
        _connectionStatus.value = ConnectionStatus.SCANNING
        _statusMessage.value = "Scanning for LEDnetWF / Surplife controllers..."

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        scanner.startScan(null, settings, scanCallback)

        handler.postDelayed({
            if (_connectionStatus.value == ConnectionStatus.SCANNING) {
                stopScan()
                _statusMessage.value = if (_scannedDevices.value.isEmpty()) {
                    "No controllers found. Ensure USB 5V power is plugged in."
                } else {
                    "Scan complete. Tap a device to connect."
                }
            }
        }, 12000L)
    }

    fun stopScan() {
        try {
            bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }
        if (_connectionStatus.value == ConnectionStatus.SCANNING) {
            _connectionStatus.value = ConnectionStatus.DISCONNECTED
        }
    }

    fun connect(address: String, displayName: String? = null) {
        stopScan()
        val device = try {
            bluetoothAdapter?.getRemoteDevice(address)
        } catch (_: IllegalArgumentException) {
            _statusMessage.value = "Invalid MAC address: $address"
            return
        } ?: return

        disconnect(silent = true)
        _connectionStatus.value = ConnectionStatus.CONNECTING
        _connectedDeviceName.value = displayName ?: device.name ?: "Surplife Controller"
        _connectedDeviceAddress.value = address
        _statusMessage.value = "Connecting to ${_connectedDeviceName.value}..."

        bluetoothGatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect(silent: Boolean = false) {
        try {
            bluetoothGatt?.disconnect()
            bluetoothGatt?.close()
        } catch (_: Exception) {
        }
        bluetoothGatt = null
        writeCharacteristic = null
        if (!silent) {
            _connectionStatus.value = ConnectionStatus.DISCONNECTED
            _connectedDeviceName.value = null
            _connectedDeviceAddress.value = null
            _statusMessage.value = "Disconnected"
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                _statusMessage.value = "Discovering GATT services..."
                gatt.requestMtu(247)
                gatt.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                writeCharacteristic = null
                _connectionStatus.value = ConnectionStatus.DISCONNECTED
                _statusMessage.value = "Controller disconnected"
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                _statusMessage.value = "Service discovery failed ($status)"
                return
            }

            // 1. Try primary Zengge / Surplife UUID (0xFFFF -> 0xFF01)
            val zenggeService = gatt.getService(SurplifeBleProtocol.ZENGGE_SERVICE_UUID)
            val zenggeChar = zenggeService?.getCharacteristic(SurplifeBleProtocol.ZENGGE_WRITE_CHAR_UUID)

            // 2. Try legacy MagicHome/Surplife UUID (0xFFE5 -> 0xFFE9)
            val legacyService = gatt.getService(SurplifeBleProtocol.LEGACY_SERVICE_UUID)
            val legacyChar = legacyService?.getCharacteristic(SurplifeBleProtocol.LEGACY_WRITE_CHAR_UUID)

            // 3. Fallback: find first writable characteristic on any custom service
            var fallbackChar: BluetoothGattCharacteristic? = null
            for (service in gatt.services) {
                val uuidStr = service.uuid.toString().lowercase()
                if (uuidStr.startsWith("00001800") || uuidStr.startsWith("00001801")) continue
                for (ch in service.characteristics) {
                    val props = ch.properties
                    if ((props and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
                        (props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                    ) {
                        fallbackChar = ch
                        break
                    }
                }
                if (fallbackChar != null) break
            }

            writeCharacteristic = zenggeChar ?: legacyChar ?: fallbackChar

            if (writeCharacteristic != null) {
                // Enable notifications if 0xFF02 exists (required by some Zengge firmware revisions)
                val notifyChar = zenggeService?.getCharacteristic(SurplifeBleProtocol.ZENGGE_NOTIFY_CHAR_UUID)
                if (notifyChar != null) {
                    gatt.setCharacteristicNotification(notifyChar, true)
                    val cccd = notifyChar.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))
                    if (cccd != null) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                        } else {
                            @Suppress("DEPRECATION")
                            cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                            @Suppress("DEPRECATION")
                            gatt.writeDescriptor(cccd)
                        }
                    }
                }

                _connectionStatus.value = ConnectionStatus.CONNECTED
                _statusMessage.value = "Connected to ${_connectedDeviceName.value}"
            } else {
                _statusMessage.value = "Connected, but no writable LED characteristic found."
            }
        }
    }

    private fun nextSeq(): Int {
        val current = sequenceCounter
        sequenceCounter = if (sequenceCounter >= 255) 1 else sequenceCounter + 1
        return current
    }

    private fun sendPacket(packet: ByteArray) {
        val gatt = bluetoothGatt ?: return
        val char = writeCharacteristic ?: return

        val writeType = if ((char.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(char, packet, writeType)
        } else {
            @Suppress("DEPRECATION")
            char.writeType = writeType
            @Suppress("DEPRECATION")
            char.value = packet
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(char)
        }
    }

    fun setPower(turnOn: Boolean) {
        sendPacket(SurplifeBleProtocol.buildPowerPacket(turnOn, nextSeq()))
    }

    fun setSolidColor(
        r: Int,
        g: Int,
        b: Int,
        brightnessPercent: Int,
        colorOrder: SurplifeBleProtocol.ColorOrder
    ) {
        sendPacket(
            SurplifeBleProtocol.buildSolidColorPacket(
                r = r,
                g = g,
                b = b,
                brightnessPercent = brightnessPercent,
                colorOrder = colorOrder,
                sequence = nextSeq()
            )
        )
    }

    fun setSpiEffect(effectId: Int, speedPercent: Int, brightnessPercent: Int) {
        sendPacket(
            SurplifeBleProtocol.buildSpiEffectPacket(
                effectId = effectId,
                speedPercent = speedPercent,
                brightnessPercent = brightnessPercent,
                sequence = nextSeq()
            )
        )
    }

    fun applySpiHardwareConfig(
        pixelCount: Int,
        icType: SurplifeBleProtocol.IcType,
        colorOrder: SurplifeBleProtocol.ColorOrder
    ) {
        sendPacket(
            SurplifeBleProtocol.buildSpiConfigPacket(
                pixelCount = pixelCount,
                icType = icType,
                colorOrder = colorOrder,
                sequence = nextSeq()
            )
        )
        _statusMessage.value = "Applied SPI config: $pixelCount px, ${icType.label}, ${colorOrder.name}"
    }
}
