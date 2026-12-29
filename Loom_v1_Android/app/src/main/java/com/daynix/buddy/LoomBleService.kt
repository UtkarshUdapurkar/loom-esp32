package com.daynix.buddy

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.util.UUID

@SuppressLint("MissingPermission")
class LoomBleService : Service() {
    companion object {
        const val ACTION_SCAN = "com.daynix.buddy.ACTION_SCAN"
        const val ACTION_DISCONNECT = "com.daynix.buddy.ACTION_DISCONNECT"
        private const val CHANNEL_ID = "loom_ble_v1"
        private const val DEVICE_NAME = "DAYNIX-Buddy"
        private val SERVICE_UUID = UUID.fromString("4fafc201-1fb5-459e-8fcc-c5c9c331914b")
        private val RX_CHAR_UUID = UUID.fromString("beb5483e-36e1-4688-b7f5-ea07361b26a8")

        @Volatile private var activeGatt: BluetoothGatt? = null
        @Volatile private var rxChar: BluetoothGattCharacteristic? = null

        fun sendCommand(cmd: String) {
            if (cmd.startsWith("FACE:")) {
                LoomStateStore.buddyMood = cmd.removePrefix("FACE:").trim().ifBlank { "HAPPY" }
                LoomStateStore.notifyChanged()
            }
            val g = activeGatt ?: return
            val c = rxChar ?: return
            runCatching {
                val payload = cmd.toByteArray(Charsets.UTF_8)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    g.writeCharacteristic(c, payload, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
                } else {
                    @Suppress("DEPRECATION")
                    c.value = payload
                    @Suppress("DEPRECATION")
                    g.writeCharacteristic(c)
                }
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var scanning = false
    private var scanCallback: ScanCallback? = null
    private val stopScanRunnable = Runnable { stopScanInternal(updateIdle = true) }

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        val notif = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Loom")
            .setContentText("BLE link ready")
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .build()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(101, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            } else {
                startForeground(101, notif)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SCAN -> startScan()
            ACTION_DISCONNECT -> closeGatt()
        }
        return START_STICKY
    }

    private fun startScan() {
        if (scanning || LoomStateStore.bleConnected) return
        val adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        if (adapter == null || !adapter.isEnabled) {
            LoomStateStore.bleStatusText = "Bluetooth Off"
            LoomStateStore.notifyChanged()
            return
        }
        val scanner = adapter.bluetoothLeScanner ?: return
        scanning = true
        LoomStateStore.bleStatusText = "Scanning..."
        LoomStateStore.notifyChanged()

        val cb = object : ScanCallback() {
            override fun onScanFailed(errorCode: Int) {
                stopScanInternal(updateIdle = false)
                LoomStateStore.bleStatusText = "Scan Error ($errorCode)"
                LoomStateStore.notifyChanged()
            }

            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                val dev = result?.device ?: return
                if (dev.name == DEVICE_NAME) {
                    stopScanInternal(updateIdle = false)
                    connect(dev)
                }
            }
        }
        scanCallback = cb
        scanner.startScan(cb)
        handler.postDelayed(stopScanRunnable, 12_000L)
    }

    private fun stopScanInternal(updateIdle: Boolean) {
        handler.removeCallbacks(stopScanRunnable)
        if (scanning) {
            scanning = false
            val adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
            scanCallback?.let { runCatching { adapter?.bluetoothLeScanner?.stopScan(it) } }
        }
        scanCallback = null
        if (updateIdle && !LoomStateStore.bleConnected) {
            LoomStateStore.bleStatusText = "Disconnected"
            LoomStateStore.notifyChanged()
        }
    }

    private fun connect(device: BluetoothDevice) {
        LoomStateStore.bleStatusText = "Connecting..."
        LoomStateStore.notifyChanged()
        activeGatt = device.connectGatt(this, false, object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    LoomStateStore.bleConnected = true
                    LoomStateStore.bleStatusText = "Connected"
                    LoomStateStore.notifyChanged()
                    gatt.discoverServices()
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    closeGatt()
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                rxChar = gatt.getService(SERVICE_UUID)?.getCharacteristic(RX_CHAR_UUID)
            }
        })
    }

    private fun closeGatt() {
        runCatching { activeGatt?.close() }
        activeGatt = null
        rxChar = null
        LoomStateStore.bleConnected = false
        LoomStateStore.bleStatusText = "Disconnected"
        LoomStateStore.notifyChanged()
    }

    override fun onDestroy() {
        stopScanInternal(updateIdle = false)
        closeGatt()
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "Loom BLE", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(ch)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
