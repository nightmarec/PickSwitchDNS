package com.example.switchdns.data.model

import com.example.switchdns.util.IpValidator

/**
 * 测速状态枚举
 */
enum class TestStatus {
    /** 等待测试 */
    PENDING,
    /** 正在测试 */
    TESTING,
    /** 测试成功 */
    SUCCESS,
    /** 测试失败 */
    FAILED,
    /** 连接超时 */
    TIMEOUT
}

/**
 * 单个 DNS 的测速结果
 *
 * @param dnsServer DNS 服务器信息
 * @param resolvedIp 解析到的 CDN IP 地址
 * @param downloadSpeedBps 下载速度（字节/秒）
 * @param downloadSpeedMbps 下载速度（MB/秒）
 * @param latencyMs DNS 解析延迟（毫秒）
 * @param downloadedBytes 实际下载的字节数
 * @param downloadTimeMs 下载耗时（毫秒）
 * @param status 测试状态
 * @param errorMessage 错误信息（仅失败时有值）
 * @param testTime 测试时间戳
 * @param ttfbMs 从发出请求到收到首字节的耗时（毫秒）
 * @param reusedSpeedFromIp 是否复用了同一 IP 的下载测速结果
 * @param gameDownloadIp 同一 DNS 解析到的游戏下载 IP，未取得时为空
 */
data class SpeedTestResult(
    val dnsServer: DnsServer,
    val resolvedIp: String? = null,
    val downloadSpeedBps: Long = 0,
    val downloadSpeedMbps: Double = 0.0,
    val latencyMs: Long = 0,
    val downloadedBytes: Long = 0,
    val downloadTimeMs: Long = 0,
    val status: TestStatus = TestStatus.PENDING,
    val errorMessage: String? = null,
    val testTime: Long = System.currentTimeMillis(),
    val ttfbMs: Long = 0,
    val reusedSpeedFromIp: Boolean = false,
    val gameDownloadIp: String? = null
) {
    companion object {
        /**
         * 创建待测试结果
         */
        fun pending(dnsServer: DnsServer): SpeedTestResult {
            return SpeedTestResult(
                dnsServer = dnsServer,
                status = TestStatus.PENDING
            )
        }

        /**
         * 创建测试中结果
         */
        fun testing(dnsServer: DnsServer): SpeedTestResult {
            return SpeedTestResult(
                dnsServer = dnsServer,
                status = TestStatus.TESTING
            )
        }

        /**
         * 创建失败结果
         */
        fun failed(dnsServer: DnsServer, errorMessage: String): SpeedTestResult {
            return SpeedTestResult(
                dnsServer = dnsServer,
                status = TestStatus.FAILED,
                errorMessage = errorMessage
            )
        }

        /**
         * 创建超时结果
         */
        fun timeout(dnsServer: DnsServer): SpeedTestResult {
            return SpeedTestResult(
                dnsServer = dnsServer,
                status = TestStatus.TIMEOUT,
                errorMessage = "连接超时"
            )
        }
    }

    /**
     * 是否测试成功
     */
    val isSuccess: Boolean
        get() = status == TestStatus.SUCCESS

    /** 两个域名的 IPv4 地址是否在同一 /24 网段，缺少任一地址时未知。 */
    val isGameDomainConsistent: Boolean?
        get() {
            if (resolvedIp.isNullOrBlank() || gameDownloadIp.isNullOrBlank()) return null
            return IpValidator.isSameIpv4Subnet24(resolvedIp, gameDownloadIp)
        }

    /**
     * 格式化的下载速度
     */
    val formattedSpeed: String
        get() = when {
            status != TestStatus.SUCCESS -> "--"
            downloadSpeedMbps >= 1.0 -> String.format("%.2f MB/s", downloadSpeedMbps)
            else -> String.format("%.0f KB/s", downloadSpeedMbps * 1024)
        }
}
