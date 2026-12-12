package com.example.switchdns.data.model

/**
 * 网络连接类型
 */
enum class NetworkType {
    WIFI,
    CELLULAR,
    ETHERNET,
    NONE
}

/**
 * 当前网络信息
 *
 * @param type 网络类型
 * @param wifiName WiFi 名称（SSID）
 * @param ipAddress 本机 IP 地址
 * @param isConnected 是否已连接
 */
data class NetworkInfo(
    val type: NetworkType = NetworkType.NONE,
    val wifiName: String? = null,
    val ipAddress: String? = null,
    val isConnected: Boolean = false
) {
    companion object {
        val DISCONNECTED = NetworkInfo(
            type = NetworkType.NONE,
            isConnected = false
        )
    }

    /**
     * 显示用的网络名称
     */
    val displayName: String
        get() = when (type) {
            NetworkType.WIFI -> wifiName ?: "WiFi"
            NetworkType.CELLULAR -> "移动网络"
            NetworkType.ETHERNET -> "以太网"
            NetworkType.NONE -> "未连接"
        }
}
