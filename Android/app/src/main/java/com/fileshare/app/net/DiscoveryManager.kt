package com.fileshare.app.net

import android.content.Context
import android.net.wifi.WifiManager
import com.fileshare.app.model.DeviceInfo
import kotlinx.coroutines.*
import org.json.JSONObject
import kotlin.coroutines.coroutineContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress

object NetworkPorts {
    const val DISCOVERY_PORT = 47500
    const val TRANSFER_PORT = 47600
}

class DiscoveryManager(
    private val context: Context,
    private val selfId: String,
    private var selfName: String
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var socket: DatagramSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    private val _devices = LinkedHashMap<String, DeviceInfo>()
    val devices: Map<String, DeviceInfo> get() = synchronized(_devices) { _devices.toMap() }

    var onChanged: (() -> Unit)? = null

    fun updateSelfName(name: String) { selfName = name }

    fun start() {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        multicastLock = wifi.createMulticastLock("fileshare_lock").apply {
            setReferenceCounted(true)
            acquire()
        }

        socket = DatagramSocket(null).apply {
            reuseAddress = true
            bind(InetSocketAddress(NetworkPorts.DISCOVERY_PORT))
            broadcast = true
        }

        scope.launch { listenLoop() }
        scope.launch { broadcastLoop() }
        scope.launch { pruneLoop() }
    }

    private suspend fun broadcastLoop() {
        val sendSocket = DatagramSocket().apply { broadcast = true }
        val broadcastAddr = InetAddress.getByName("255.255.255.255")
        while (coroutineContext.isActive) {
            try {
                val json = JSONObject().apply {
                    put("t", "hello")
                    put("id", selfId)
                    put("name", selfName)
                    put("platform", "android")
                    put("port", NetworkPorts.TRANSFER_PORT)
                }.toString()
                val bytes = json.toByteArray(Charsets.UTF_8)
                val packet = DatagramPacket(bytes, bytes.size, broadcastAddr, NetworkPorts.DISCOVERY_PORT)
                sendSocket.send(packet)
            } catch (_: Exception) {
                // сеть временно недоступна
            }
            delay(2000)
        }
    }

    private suspend fun listenLoop() {
        val buf = ByteArray(2048)
        while (coroutineContext.isActive) {
            try {
                val packet = DatagramPacket(buf, buf.size)
                socket?.receive(packet) ?: break
                val json = JSONObject(String(packet.data, 0, packet.length, Charsets.UTF_8))
                val id = json.optString("id")
                if (id.isEmpty() || id == selfId) continue

                val info = DeviceInfo(
                    id = id,
                    name = json.optString("name", "Device"),
                    platform = json.optString("platform", "unknown"),
                    ipAddress = packet.address.hostAddress ?: continue,
                    port = json.optInt("port", NetworkPorts.TRANSFER_PORT),
                    lastSeen = System.currentTimeMillis()
                )
                synchronized(_devices) { _devices[id] = info }
                onChanged?.invoke()
            } catch (_: Exception) {
                if (!coroutineContext.isActive) break
            }
        }
    }

    private suspend fun pruneLoop() {
        while (coroutineContext.isActive) {
            delay(1000)
            val cutoff = System.currentTimeMillis() - 6000
            var changed = false
            synchronized(_devices) {
                val it = _devices.entries.iterator()
                while (it.hasNext()) {
                    if (it.next().value.lastSeen < cutoff) { it.remove(); changed = true }
                }
            }
            if (changed) onChanged?.invoke()
        }
    }

    fun stop() {
        scope.cancel()
        socket?.close()
        multicastLock?.release()
    }
}
