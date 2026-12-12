package com.example.switchdns.domain.speedtest

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.xbill.DNS.*
import java.net.InetAddress

interface DnsResolveProvider {
    suspend fun resolve(
        hostname: String,
        dnsServer: String,
        port: Int = SpeedTestConfig.DNS_PORT
    ): DnsResolveResult
}

/**
 * DNS 解析器
 *
 * 使用指定的 DNS 服务器解析域名
 */
class DnsResolver : DnsResolveProvider {

    /**
     * 使用指定 DNS 服务器解析域名
     *
     * @param hostname 要解析的域名
     * @param dnsServer DNS 服务器 IP 地址
     * @return 解析结果，包含解析到的 IP 列表和耗时
     */
    override suspend fun resolve(
        hostname: String,
        dnsServer: String,
        port: Int
    ): DnsResolveResult = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()

        try {
            withTimeoutOrNull(SpeedTestConfig.DNS_TIMEOUT_MS) {
                // 创建指向特定 DNS 服务器的解析器
                val resolver = SimpleResolver(dnsServer)
                resolver.setPort(port)
                resolver.setTimeout(java.time.Duration.ofMillis(SpeedTestConfig.DNS_TIMEOUT_MS))

                // 创建 DNS 查询
                val lookup = Lookup(hostname, Type.A).apply {
                    setResolver(resolver)
                    setCache(null) // 禁用缓存，确保每次都进行实际解析
                }

                // 执行查询
                val records = lookup.run()
                val latencyMs = System.currentTimeMillis() - startTime

                if (records == null || records.isEmpty()) {
                    return@withTimeoutOrNull DnsResolveResult.Failed(
                        latencyMs = latencyMs,
                        error = "DNS 解析无结果: ${lookup.errorString}"
                    )
                }

                // 提取解析到的 IP 地址
                val ipAddresses = records
                    .filterIsInstance<ARecord>()
                    .map { it.address.hostAddress ?: "" }
                    .filter { it.isNotEmpty() }

                if (ipAddresses.isEmpty()) {
                    return@withTimeoutOrNull DnsResolveResult.Failed(
                        latencyMs = latencyMs,
                        error = "未解析到有效 IP 地址"
                    )
                }

                DnsResolveResult.Success(
                    ipAddresses = ipAddresses,
                    latencyMs = latencyMs
                )
            } ?: DnsResolveResult.Failed(System.currentTimeMillis() - startTime, "DNS 解析超时")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val latencyMs = System.currentTimeMillis() - startTime
            DnsResolveResult.Failed(
                latencyMs = latencyMs,
                error = e.message ?: "DNS 解析异常"
            )
        }
    }

    /**
     * 使用系统默认 DNS 解析域名
     */
    suspend fun resolveWithSystemDns(hostname: String): DnsResolveResult = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()

        try {
            withTimeoutOrNull(SpeedTestConfig.DNS_TIMEOUT_MS) {
                val addresses = InetAddress.getAllByName(hostname)
                val latencyMs = System.currentTimeMillis() - startTime

                val ipAddresses = addresses
                    .map { it.hostAddress ?: "" }
                    .filter { it.isNotEmpty() }

                if (ipAddresses.isEmpty()) {
                    DnsResolveResult.Failed(
                        latencyMs = latencyMs,
                        error = "系统 DNS 解析失败"
                    )
                } else {
                    DnsResolveResult.Success(
                        ipAddresses = ipAddresses,
                        latencyMs = latencyMs
                    )
                }
            } ?: DnsResolveResult.Failed(System.currentTimeMillis() - startTime, "系统 DNS 解析超时")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val latencyMs = System.currentTimeMillis() - startTime
            DnsResolveResult.Failed(
                latencyMs = latencyMs,
                error = e.message ?: "系统 DNS 解析异常"
            )
        }
    }
}

/**
 * DNS 解析结果
 */
sealed class DnsResolveResult {
    abstract val latencyMs: Long

    data class Success(
        val ipAddresses: List<String>,
        override val latencyMs: Long
    ) : DnsResolveResult() {
        val primaryIp: String
            get() = ipAddresses.firstOrNull() ?: ""
    }

    data class Failed(
        override val latencyMs: Long,
        val error: String
    ) : DnsResolveResult()
}
