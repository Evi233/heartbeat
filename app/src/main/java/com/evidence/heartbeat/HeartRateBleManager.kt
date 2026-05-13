package com.evidence.heartbeat

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.ParcelUuid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class BleState { Disconnected, Scanning, Connecting, Connected }

@SuppressLint("MissingPermission")
class HeartRateBleManager(private val context: Context) {

    private val adapter: BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()
    private var scanner: BluetoothLeScanner? = null
    private var gatt: BluetoothGatt? = null

    private val _state = MutableStateFlow(BleState.Disconnected)
    val state: StateFlow<BleState> = _state

    private val _heartRate = MutableStateFlow(0)
    val heartRate: StateFlow<Int> = _heartRate

    private val _deviceName = MutableStateFlow("")
    val deviceName: StateFlow<String> = _deviceName

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device
            val name = device.name ?: return
            if (name.contains("HUAWEI", true) || name.contains("Band", true) || name.contains("Honor", true)) {
                stopScan()
                connectDevice(device)
            }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                _state.value = BleState.Connected
                g.discoverServices()
            } else {
                _state.value = BleState.Disconnected
                gatt?.close()
                gatt = null
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) return
            val char = g.getService(HRSParser.HEART_RATE_SERVICE)
                ?.getCharacteristic(HRSParser.HEART_RATE_MEASUREMENT) ?: return
            g.setCharacteristicNotification(char, true)
            val desc = char.getDescriptor(HRSParser.CLIENT_CHARACTERISTIC_CONFIG)
            desc?.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            g.writeDescriptor(desc)
        }

        @Deprecated("Deprecated in API 33, kept for backwards compat")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (c.uuid == HRSParser.HEART_RATE_MEASUREMENT) {
                _heartRate.value = HRSParser.parseHeartRate(c.value)
            }
        }
    }

    fun startScan() {
        if (adapter == null || !adapter.isEnabled) return
        scanner = adapter.bluetoothLeScanner ?: return
        _state.value = BleState.Scanning

        val filters = listOf(
            ScanFilter.Builder()
                .setServiceUuid(ParcelUuid(HRSParser.HEART_RATE_SERVICE))
                .build()
        )
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        scanner?.startScan(filters, settings, scanCallback)
    }

    fun startScanAll() {
        if (adapter == null || !adapter.isEnabled) return
        scanner = adapter.bluetoothLeScanner ?: return
        _state.value = BleState.Scanning
        scanner?.startScan(scanCallback)
    }

    fun stopScan() {
        scanner?.stopScan(scanCallback)
    }

    fun connectDevice(device: BluetoothDevice) {
        _state.value = BleState.Connecting
        _deviceName.value = device.name ?: "Unknown"
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect() {
        gatt?.disconnect()
        gatt?.close()
        gatt = null
        _state.value = BleState.Disconnected
        _deviceName.value = ""
        _heartRate.value = 0
    }
}
