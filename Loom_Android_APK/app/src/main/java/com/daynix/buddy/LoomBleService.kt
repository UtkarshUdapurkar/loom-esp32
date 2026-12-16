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
import android.os.Build
import android.os.IBinder
import java.util.UUID

@SuppressLint("MissingPermission")
class LoomBleService : Service() {
    companion object {
        private const val CHANNEL_ID = "loom_ble_channel"
        private const val DEVICE_NAME = "DAYNIX-Buddy"
        private val SERVICE_UUID = UUID.fromString("4fafc201-1fb5-459e-8fcc-c5c9c331914b")
        private val RX_CHAR_UUID = UUID.fromString("beb5483e-36e1-4688-b7f5-ea07361b26a8")
        private var activeGatt: BluetoothGatt? = null
        private var rxChar: BluetoothGattCharacteristic? = null

        fun sendCommand(cmd: String) {
            try {
                val c = rxChar ?: return
                val g = activeGatt ?: return
                c.value = cmd.toByteArray(Charsets.UTF_8)
                g.writeCharacteristic(c)
            } catch (_: Exception) {}
        }

        fun pushTrackToOled(title: String, artist: String, playing: Boolean) {
            sendCommand("TRACK|${title.take(40)}|${artist.take(32)}|${if (playing) 1 else 0}")
        }
    }

    private var scanning = false
    private var activeScanCallback: ScanCallback? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val notif = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Loom")
            .setContentText("Loom BLE Link Active")
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .build()
        startForeground(101, notif)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "SCAN") {
            startBleScan()
        }
        return START_STICKY
    }

    private fun startBleScan() {
        if (scanning) return
        val mgr = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return
        val adapter = mgr.adapter ?: return
        if (!adapter.isEnabled) {
            LoomStateStore.bleStatusText = "Bluetooth Off"
            return
        }
        val scanner = adapter.bluetoothLeScanner ?: return
        scanning = true
        LoomStateStore.bleStatusText = "Scanning..."
        val scanCb = object : ScanCallback() {
            override fun onScanFailed(errorCode: Int) {
                scanning = false
                activeScanCallback = null
                LoomStateStore.bleStatusText = "Scan Failed ($errorCode)"
            }
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                val dev = result?.device ?: return
                if (dev.name == DEVICE_NAME) {
                    scanning = false
                    scanner.stopScan(this)
                    connectDevice(dev)
                }
            }
        }
        activeScanCallback = scanCb
        scanner.startScan(scanCb)
        android.os.Handler(mainLooper).postDelayed({
            if (scanning) {
                scanning = false
                try { scanner.stopScan(scanCb) } catch (_: Exception) {}
                if (!LoomStateStore.bleConnected) {
                    LoomStateStore.bleStatusText = "Disconnected"
                }
            }
        }, 12000L)
    }

    override fun onDestroy() {
        if (scanning) {
            scanning = false
            try {
                val mgr = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                activeScanCallback?.let { mgr?.adapter?.bluetoothLeScanner?.stopScan(it) }
            } catch (_: Exception) {}
        }
        activeScanCallback = null
        try { activeGatt?.close() } catch (_: Exception) {}
        activeGatt = null
        rxChar = null
        LoomStateStore.bleConnected = false
        LoomStateStore.bleStatusText = "Disconnected"
        super.onDestroy()
    }

    private fun connectDevice(device: BluetoothDevice) {
        LoomStateStore.bleStatusText = "Connecting..."
        activeGatt = device.connectGatt(this, false, object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    LoomStateStore.bleConnected = true
                    LoomStateStore.bleStatusText = "Connected"
                    gatt.discoverServices()
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    LoomStateStore.bleConnected = false
                    LoomStateStore.bleStatusText = "Disconnected"
                    activeGatt = null
                    rxChar = null
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                val svc = gatt.getService(SERVICE_UUID)
                rxChar = svc?.getCharacteristic(RX_CHAR_UUID)
            }
        })
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "Loom BLE", NotificationManager.IMPORTANCE_LOW)
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(ch)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
