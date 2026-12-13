package com.example.switchdns.domain.speedtest

import com.example.switchdns.data.model.DnsServer
import com.example.switchdns.data.model.SpeedTestResult
import com.example.switchdns.data.model.TestStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Request
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext

sealed class DownloadTestResult {
    data class Success(
        val downloadedBytes: Long,
        val transferTimeMs: Long,
        val ttfbMs: Long,
        val speedBps: Long,
        val speedMbps: Double
    ) : DownloadTestResult()

    data class Failed(val error: String) : DownloadTestResult()
    object Timeout : DownloadTestResult()
}

interface SpeedTestExecutor {
    suspend fun resolveDns(dnsServer: DnsServer): DnsResolveResult
    suspend fun resolveDns(dnsServer: DnsServer, hostname: String): DnsResolveResult =
        if (hostname == SpeedTestConfig.TEST_HOSTNAME) resolveDns(dnsServer)
        else DnsResolveResult.Failed(0, "不支持指定域名解析")

    suspend fun testDownloadForIp(resolvedIp: String): DownloadTestResult
    suspend fun testSpeed(dnsServer: DnsServer): SpeedTestResult
}

internal fun DownloadTestResult.toSpeedTestResult(
    dnsServer: DnsServer,
    ip: String,
    latencyMs: Long,
    reused: Boolean = false,
    gameDownloadIp: String? = null
): SpeedTestResult {
    val result = when (this) {
        is DownloadTestResult.Success -> SpeedTestResult(
            dnsServer = dnsServer,
            downloadSpeedBps = speedBps,
            downloadSpeedMbps = speedMbps,
            downloadedBytes = downloadedBytes,
            downloadTimeMs = transferTimeMs,
            ttfbMs = ttfbMs,
            status = TestStatus.SUCCESS
        )
        is DownloadTestResult.Failed -> SpeedTestResult.failed(dnsServer, "下载失败: $error")
        DownloadTestResult.Timeout -> SpeedTestResult.timeout(dnsServer)
    }
    return result.copy(
        resolvedIp = ip, latencyMs = latencyMs, reusedSpeedFromIp = reused,
        gameDownloadIp = gameDownloadIp
    )
}

class SpeedTester(
    private val dnsResolver: DnsResolveProvider = DnsResolver(),
    private val testUrl: String = SpeedTestConfig.TEST_URL,
    private val downloadDurationMs: Long = SpeedTestConfig.DOWNLOAD_DURATION_MS,
    private val maxBytes: Long = SpeedTestConfig.DOWNLOAD_MAX_BYTES,
    private val downloadTimeoutMs: Long = SpeedTestConfig.DOWNLOAD_TIMEOUT_MS
) : SpeedTestExecutor {
    override suspend fun resolveDns(dnsServer: DnsServer): DnsResolveResult =
        resolveDns(dnsServer, SpeedTestConfig.TEST_HOSTNAME)

    override suspend fun resolveDns(
        dnsServer: DnsServer,
        hostname: String
    ): DnsResolveResult = dnsResolver.resolve(hostname, dnsServer.primaryDns)

    override suspend fun testSpeed(dnsServer: DnsServer): SpeedTestResult {
        try {
            val resolved = resolveDns(dnsServer)
            val ip = when (resolved) {
                is DnsResolveResult.Success -> resolved.primaryIp
                is DnsResolveResult.Failed ->
                    return SpeedTestResult.failed(dnsServer, "DNS 解析失败: ${resolved.error}")
                        .copy(latencyMs = resolved.latencyMs)
            }
            return testDownloadForIp(ip).toSpeedTestResult(dnsServer, ip, resolved.latencyMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return SpeedTestResult.failed(dnsServer, e.message ?: "测速异常")
        }
    }

    override suspend fun testDownloadForIp(resolvedIp: String): DownloadTestResult =
        testDownloadForIp(resolvedIp, SpeedTestConfig.TEST_HOSTNAME, testUrl)

    suspend fun testDownloadForIp(
        resolvedIp: String,
        hostname: String = SpeedTestConfig.TEST_HOSTNAME,
        url: String = testUrl
    ): DownloadTestResult {
        try {
            // 只将本次下载的超时转换为结果，调用方的超时和取消继续向外传播。
            return withTimeoutOrNull(downloadTimeoutMs) {
                withContext(Dispatchers.IO) {
                    val client = CustomDnsOkHttpClient.create(resolvedIp, hostname)
                    val request = Request.Builder()
                        .url(url)
                        .header("Host", hostname)
                        .header("User-Agent", SpeedTestConfig.SWITCH_USER_AGENT)
                        .header("Accept-Encoding", "identity")
                        .build()
                    val call = client.newCall(request)
                    suspendCancellableCoroutine<DownloadTestResult> { continuation ->
                        // 在取消发生时立即关闭套接字，避免等待阻塞读取返回后才执行清理。
                        continuation.invokeOnCancellation { call.cancel() }
                        continuation.resumeWith(runCatching { measure(call, continuation.context) })
                    }
                }
            } ?: DownloadTestResult.Timeout
        } catch (e: CancellationException) {
            throw e
        } catch (e: SocketTimeoutException) {
            return DownloadTestResult.Timeout
        } catch (e: Exception) {
            return DownloadTestResult.Failed(e.message ?: "下载异常")
        }
    }

    private fun measure(call: Call, context: CoroutineContext): DownloadTestResult {
        val start = System.nanoTime()
        call.execute().use { response ->
            if (!response.isSuccessful) return DownloadTestResult.Failed("HTTP ${response.code}")
            val body = response.body ?: return DownloadTestResult.Failed("响应体为空")
            val source = body.source()
            val buffer = ByteArray(SpeedTestConfig.BUFFER_SIZE)
            var total = 0L
            var firstByte = 0L
            var reachedEof = false
            while (total < maxBytes) {
                context.ensureActive()
                if (total > 0 && elapsedMs(firstByte) >= downloadDurationMs) break
                val limit = minOf(buffer.size.toLong(), maxBytes - total).toInt()
                val count = try {
                    source.read(buffer, 0, limit)
                } catch (e: SocketTimeoutException) {
                    // 采样窗口在阻塞读取期间结束，保留已经收到的数据。
                    if (total > 0 && elapsedMs(firstByte) >= downloadDurationMs) break
                    throw e
                }
                if (count == -1) {
                    reachedEof = true
                    break
                }
                if (total == 0L) {
                    firstByte = System.nanoTime()
                    source.timeout().deadlineNanoTime(
                        firstByte + TimeUnit.MILLISECONDS.toNanos(downloadDurationMs)
                    )
                }
                total += count
            }
            if (total == 0L) return DownloadTestResult.Failed("响应体为空")
            val transferTimeMs = elapsedMs(firstByte).coerceAtLeast(1L)
            val speedBps = total * 1000L / transferTimeMs
            // 提前结束时避免关闭响应体又读取剩余内容，包括长度未知的分块响应。
            if (!reachedEof && total != body.contentLength()) call.cancel()
            return DownloadTestResult.Success(
                downloadedBytes = total,
                transferTimeMs = transferTimeMs,
                ttfbMs = TimeUnit.NANOSECONDS.toMillis(firstByte - start),
                speedBps = speedBps,
                speedMbps = speedBps.toDouble() / (1024 * 1024)
            )
        }
    }

    private fun elapsedMs(start: Long) = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
}
