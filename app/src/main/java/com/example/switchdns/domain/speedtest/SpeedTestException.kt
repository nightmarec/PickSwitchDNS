package com.example.switchdns.domain.speedtest

/**
 * 测速相关异常基类
 */
sealed class SpeedTestException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause) {

    /**
     * 获取用户友好的错误信息
     */
    abstract val userMessage: String
}

/**
 * DNS 解析异常
 */
class DnsResolveException(
    val dnsServer: String,
    val hostname: String,
    message: String,
    cause: Throwable? = null
) : SpeedTestException(message, cause) {

    override val userMessage: String
        get() = "DNS 解析失败"

    companion object {
        fun timeout(dnsServer: String, hostname: String) = DnsResolveException(
            dnsServer = dnsServer,
            hostname = hostname,
            message = "DNS 解析超时: $dnsServer -> $hostname"
        )

        fun noResult(dnsServer: String, hostname: String) = DnsResolveException(
            dnsServer = dnsServer,
            hostname = hostname,
            message = "DNS 解析无结果: $dnsServer -> $hostname"
        )

        fun serverUnreachable(dnsServer: String) = DnsResolveException(
            dnsServer = dnsServer,
            hostname = "",
            message = "DNS 服务器不可达: $dnsServer"
        )
    }
}

/**
 * 网络连接异常
 */
class NetworkConnectionException(
    message: String,
    cause: Throwable? = null
) : SpeedTestException(message, cause) {

    override val userMessage: String
        get() = "网络连接失败"

    companion object {
        fun noInternet() = NetworkConnectionException("无网络连接")

        fun timeout(url: String) = NetworkConnectionException("连接超时: $url")

        fun refused(host: String) = NetworkConnectionException("连接被拒绝: $host")
    }
}

/**
 * 下载测速异常
 */
class DownloadTestException(
    val url: String,
    val httpCode: Int? = null,
    message: String,
    cause: Throwable? = null
) : SpeedTestException(message, cause) {

    override val userMessage: String
        get() = when {
            httpCode != null -> "服务器错误 ($httpCode)"
            else -> "下载测试失败"
        }

    companion object {
        fun httpError(url: String, code: Int) = DownloadTestException(
            url = url,
            httpCode = code,
            message = "HTTP 错误: $code"
        )

        fun timeout(url: String) = DownloadTestException(
            url = url,
            message = "下载超时"
        )

        fun ioError(url: String, cause: Throwable) = DownloadTestException(
            url = url,
            message = "IO 错误: ${cause.message}",
            cause = cause
        )
    }
}

/**
 * 测速取消异常
 */
class SpeedTestCancelledException(
    message: String = "测速已取消"
) : SpeedTestException(message) {

    override val userMessage: String
        get() = "测速已取消"
}
