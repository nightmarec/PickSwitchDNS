package com.example.switchdns.domain.speedtest

/**
 * 测速配置
 *
 * 集中管理所有测速相关的配置参数，便于调整和维护
 */
object SpeedTestConfig {

    // ==================== Nintendo 测速服务器 ====================

    /**
     * Nintendo Switch 官方下载测速服务器 URL
     */
    const val TEST_URL = "http://ctest-dl-lp1.cdn.nintendo.net/30m"

    /**
     * 测速服务器域名
     */
    const val TEST_HOSTNAME = "ctest-dl-lp1.cdn.nintendo.net"

    /** 游戏下载域名，仅用于对比 CDN 网段。 */
    const val GAME_DOWNLOAD_HOSTNAME = "atum.hac.lp1.d4c.nintendo.net"

    /**
     * 备用测试 URL（连接测试服务器）
     */
    const val FALLBACK_URL = "http://ctest.cdn.nintendo.net"

    /**
     * 备用测试域名
     */
    const val FALLBACK_HOSTNAME = "ctest.cdn.nintendo.net"

    // ==================== 超时配置 ====================

    /**
     * DNS 解析超时时间（毫秒）
     */
    const val DNS_TIMEOUT_MS = 3_000L

    /**
     * HTTP 连接超时时间（毫秒）
     */
    const val CONNECT_TIMEOUT_MS = 5_000L

    /**
     * 下载超时时间（毫秒）
     */
    const val DOWNLOAD_TIMEOUT_MS = 10_000L

    /**
     * 读取超时时间（毫秒）
     */
    const val READ_TIMEOUT_MS = 5_000L

    // ==================== 下载配置 ====================

    // 收到首字节后开始采样，每个节点最多下载 30 MiB。
    const val DOWNLOAD_DURATION_MS = 4_000L
    const val DOWNLOAD_MAX_BYTES = 30L * 1024 * 1024

    /**
     * 下载缓冲区大小（字节）
     */
    const val BUFFER_SIZE = 8 * 1024

    // ==================== DNS 配置 ====================

    /**
     * DNS 端口
     */
    const val DNS_PORT = 53
    const val DNS_CONCURRENCY = 6

    // ==================== User Agent ====================

    /**
     * 模拟 Nintendo Switch 的 User-Agent
     */
    const val SWITCH_USER_AGENT = "Nintendo NX"

    // ==================== 远程 DNS 列表 ====================

    /**
     * DNS 列表在线更新地址
     * 可配置为自己的服务器地址
     */
    const val REMOTE_DNS_LIST_URL = ""

    /**
     * 远程 DNS 列表请求超时（毫秒）
     */
    const val REMOTE_DNS_TIMEOUT_MS = 10_000L
}
