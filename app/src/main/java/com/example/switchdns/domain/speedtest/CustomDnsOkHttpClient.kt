package com.example.switchdns.domain.speedtest

import okhttp3.Dns
import okhttp3.OkHttpClient
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * 自定义 DNS 的 OkHttpClient 工厂
 *
 * 创建使用指定 IP 地址（而非系统 DNS 解析）的 OkHttpClient
 */
object CustomDnsOkHttpClient {
    private val baseClient = OkHttpClient.Builder()
        .retryOnConnectionFailure(false)
        .build()

    /**
     * 创建使用固定 IP 的 OkHttpClient
     *
     * @param resolvedIp 预解析的 IP 地址
     * @param hostname 原始域名（用于 SNI 和 Host 头）
     * @param connectTimeoutMs 连接超时时间
     * @param readTimeoutMs 读取超时时间
     */
    fun create(
        resolvedIp: String,
        hostname: String,
        connectTimeoutMs: Long = SpeedTestConfig.CONNECT_TIMEOUT_MS,
        readTimeoutMs: Long = SpeedTestConfig.READ_TIMEOUT_MS
    ): OkHttpClient {
        return baseClient.newBuilder()
            .dns(FixedIpDns(resolvedIp, hostname))
            .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
            .writeTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
            .build()
    }

    /**
     * 固定 IP 的 DNS 实现
     *
     * 仅对目标域名返回预设的 IP 地址
     */
    private class FixedIpDns(
        private val fixedIp: String,
        private val targetHostname: String
    ) : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            // 只对目标域名使用固定 IP
            return if (hostname.equals(targetHostname, ignoreCase = true)) {
                listOf(InetAddress.getByName(fixedIp))
            } else {
                // 其他域名使用系统 DNS
                Dns.SYSTEM.lookup(hostname)
            }
        }
    }
}
