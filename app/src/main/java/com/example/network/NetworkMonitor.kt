package com.example.network

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.provider.Settings
import com.example.data.model.NetworkMode
import com.example.data.model.NetworkState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.NetworkInterface

class NetworkMonitor(private val context: Context) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val nsdManager: NsdManager? =
        context.getSystemService(Context.NSD_SERVICE) as? NsdManager

    private val _networkState = MutableStateFlow(detectNetworkState())
    val networkState: StateFlow<NetworkState> = _networkState.asStateFlow()

    private var callbackRegistered = false
    private var registrationListener: NsdManager.RegistrationListener? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refresh()
        override fun onLost(network: Network) = refresh()
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = refresh()
        override fun onLinkPropertiesChanged(network: Network, props: android.net.LinkProperties) = refresh()
    }

    fun startMonitoring() {
        if (callbackRegistered) return
        runCatching {
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            connectivityManager.registerNetworkCallback(request, networkCallback)
            callbackRegistered = true
        }
        refresh()
    }

    fun stopMonitoring() {
        if (!callbackRegistered) return
        runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
        callbackRegistered = false
    }

    fun refresh() {
        _networkState.value = detectNetworkState()
    }

    /**
     * Inspects actual Android network interfaces and ConnectivityManager capabilities.
     * Never hardcodes a hotspot IP address.
     */
    fun detectNetworkState(): NetworkState {
        val interfaces = runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        }.getOrDefault(emptyList())

        var wifiIp: Pair<String, String>? = null
        var hotspotIp: Pair<String, String>? = null
        var fallbackLanIp: Pair<String, String>? = null

        for (iface in interfaces) {
            if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
            val name = iface.name.lowercase()
            val ipv4 = iface.inetAddresses.toList()
                .filterIsInstance<Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
                ?.hostAddress ?: continue

            when {
                name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("softap") || name.startsWith("wlan1") -> {
                    hotspotIp = ipv4 to iface.name
                }
                name.startsWith("wlan") || name.startsWith("eth") -> {
                    if (isWifiInterfaceHotspot(ipv4)) {
                        hotspotIp = ipv4 to iface.name
                    } else {
                        wifiIp = ipv4 to iface.name
                    }
                }
                name.startsWith("rndis") || name.startsWith("bt-pan") -> {
                    if (hotspotIp == null) hotspotIp = ipv4 to iface.name
                }
                isPrivateLanIp(ipv4) && fallbackLanIp == null -> {
                    fallbackLanIp = ipv4 to iface.name
                }
            }
        }

        val activeWifi = isActiveNetworkWifi()

        return when {
            hotspotIp != null && !activeWifi -> NetworkState(
                mode = NetworkMode.HOTSPOT,
                ipAddress = hotspotIp.first,
                interfaceName = hotspotIp.second,
                ssidHint = "Mobile Hotspot",
            )
            wifiIp != null -> NetworkState(
                mode = NetworkMode.WIFI,
                ipAddress = wifiIp.first,
                interfaceName = wifiIp.second,
                ssidHint = "Local Wi-Fi",
            )
            hotspotIp != null -> NetworkState(
                mode = NetworkMode.HOTSPOT,
                ipAddress = hotspotIp.first,
                interfaceName = hotspotIp.second,
                ssidHint = "Mobile Hotspot",
            )
            fallbackLanIp != null -> NetworkState(
                mode = NetworkMode.WIFI,
                ipAddress = fallbackLanIp.first,
                interfaceName = fallbackLanIp.second,
                ssidHint = "Local Network",
            )
            else -> NetworkState(
                mode = NetworkMode.DISCONNECTED,
                ipAddress = null,
                interfaceName = null,
                ssidHint = null,
            )
        }
    }

    private fun isActiveNetworkWifi(): Boolean = runCatching {
        val network = connectivityManager.activeNetwork ?: return false
        val caps = connectivityManager.getNetworkCapabilities(network) ?: return false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }.getOrDefault(false)

    private fun isWifiInterfaceHotspot(ip: String): Boolean {
        // Only treat as hotspot hint if active Wi-Fi transport is absent
        return !isActiveNetworkWifi() && isPrivateLanIp(ip)
    }

    private fun isPrivateLanIp(ip: String): Boolean {
        return ip.startsWith("192.168.") ||
            ip.startsWith("10.") ||
            Regex("^172\\.(1[6-9]|2\\d|3[0-1])\\.").containsMatchIn(ip)
    }

    fun registerNsdService(serviceName: String, port: Int) {
        unregisterNsdService()
        val manager = nsdManager ?: return
        runCatching {
            val serviceInfo = NsdServiceInfo().apply {
                this.serviceName = serviceName.take(32)
                this.serviceType = "_localshare._tcp."
                this.port = port
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(info: NsdServiceInfo) {}
                override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
                override fun onServiceUnregistered(info: NsdServiceInfo) {}
                override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
            }
            registrationListener = listener
            manager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    fun unregisterNsdService() {
        val manager = nsdManager ?: return
        val listener = registrationListener ?: return
        runCatching { manager.unregisterService(listener) }
        registrationListener = null
    }

    fun openHotspotSettings(context: Context) {
        val candidates = listOf(
            Intent().apply {
                setClassName("com.android.settings", "com.android.settings.TetherSettings")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(Settings.ACTION_WIFI_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
        for (intent in candidates) {
            val launched = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (launched) break
        }
    }
}
