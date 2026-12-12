package com.example.switchdns.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
            getWifiName()
        } else null

        val ipAddress = getLocalIpAddress()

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
    private fun getWifiName(): String? {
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
            @Suppress("DEPRECATION")
            val wifiInfo = wifiManager.connectionInfo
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
    private fun getLocalIpAddress(): String? {
        return try {
            // 优先从 WiFi 获取
            if (wifiManager.isWifiEnabled) {
                @Suppress("DEPRECATION")
                val wifiInfo = wifiManager.connectionInfo
                val ipInt = wifiInfo?.ipAddress ?: 0
                if (ipInt != 0) {
                    return formatIpAddress(ipInt)
                }
            }

            // 从网络接口获取
            NetworkInterface.getNetworkInterfaces()?.toList()?.forEach { networkInterface ->
                if (networkInterface.isUp && !networkInterface.isLoopback) {
                    networkInterface.inetAddresses?.toList()?.forEach { address ->
                        if (address is Inet4Address && !address.isLoopbackAddress) {
                            return address.hostAddress
                        }
                    }
                }
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    /**
     * 格式化 IP 地址
     */
    private fun formatIpAddress(ipInt: Int): String {
        return "${ipInt and 0xFF}." +
                "${(ipInt shr 8) and 0xFF}." +
                "${(ipInt shr 16) and 0xFF}." +
                "${(ipInt shr 24) and 0xFF}"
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
