package com.example.switchdns.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.switchdns.data.model.NetworkInfo
import com.example.switchdns.data.model.NetworkType
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * 网络工具类
 *
 * 获取当前网络连接信息
 */
class NetworkUtils(private val context: Context) {

    private val connectivityManager: ConnectivityManager by lazy {
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    }

    private val wifiManager: WifiManager by lazy {
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    }

    /**
     * 获取当前网络信息
     */
    fun getNetworkInfo(): NetworkInfo {
        val network = connectivityManager.activeNetwork
            ?: return NetworkInfo.DISCONNECTED

        val capabilities = connectivityManager.getNetworkCapabilities(network)
            ?: return NetworkInfo.DISCONNECTED

        val networkType = when {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkType.WIFI
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkType.CELLULAR
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkType.ETHERNET
            else -> NetworkType.NONE
        }

        val wifiName = if (networkType == NetworkType.WIFI) {
            getWifiName(capabilities)
        } else null

        val ipAddress = getLocalIpAddress(network)

        return NetworkInfo(
            type = networkType,
            wifiName = wifiName,
            ipAddress = ipAddress,
            isConnected = true
        )
    }

    /**
     * 获取 WiFi 名称（SSID）
     */
    private fun getWifiName(capabilities: NetworkCapabilities): String? {
        // Android 8.0+ 需要位置权限才能获取 SSID
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val hasLocationPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

            if (!hasLocationPermission) {
                return "WiFi" // 无权限时返回通用名称
            }
        }

        return try {
            val wifiInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                capabilities.transportInfo as? WifiInfo
            } else {
                @Suppress("DEPRECATION")
                wifiManager.connectionInfo
            }
            val ssid = wifiInfo?.ssid

            // 移除 SSID 两端的引号
            ssid?.replace("\"", "")?.takeIf {
                it.isNotEmpty() && it != "<unknown ssid>"
            } ?: "WiFi"
        } catch (e: Exception) {
            "WiFi"
        }
    }

    /**
     * 获取本机 IP 地址
     */
    private fun getLocalIpAddress(network: Network): String? {
        val activeIp = try {
            connectivityManager.getLinkProperties(network)?.linkAddresses
                ?.firstOrNull { it.address is Inet4Address && !it.address.isLoopbackAddress }
                ?.address?.hostAddress
        } catch (_: SecurityException) {
            null
        }
        if (activeIp != null) return activeIp

        return try {
            NetworkInterface.getNetworkInterfaces()?.asSequence()
                ?.filter { it.isUp && !it.isLoopback }
                ?.flatMap { it.inetAddresses.asSequence() }
                ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                ?.hostAddress
        } catch (_: Exception) {
            null
        }
    }

    /**
     * 检查是否有网络连接
     */
    fun isNetworkAvailable(): Boolean {
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false

        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /**
     * 检查是否连接 WiFi
     */
    fun isWifiConnected(): Boolean {
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false

        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }
}
