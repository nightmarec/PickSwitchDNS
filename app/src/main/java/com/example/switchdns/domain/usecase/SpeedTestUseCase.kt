package com.example.switchdns.domain.usecase

import com.example.switchdns.data.model.DnsServer
import com.example.switchdns.data.model.SpeedTestResult
import com.example.switchdns.domain.speedtest.DnsResolveResult
import com.example.switchdns.domain.speedtest.DownloadTestResult
import com.example.switchdns.domain.speedtest.SpeedTestConfig
import com.example.switchdns.domain.speedtest.SpeedTestExecutor
import com.example.switchdns.domain.speedtest.SpeedTester
import com.example.switchdns.domain.speedtest.toSpeedTestResult
import com.example.switchdns.util.IpValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class SpeedTestUseCase(
    private val speedTester: SpeedTestExecutor = SpeedTester()
) {
    private data class ResolvedDns(
        val server: DnsServer,
        val answer: DnsResolveResult.Success,
        var gameDownloadIp: String? = null
    )

    fun executeSpeedTest(dnsList: List<DnsServer>): Flow<SpeedTestProgress> = flow {
        val total = dnsList.size
        emit(SpeedTestProgress.Started(total))
        val results = mutableListOf<SpeedTestResult>()
        val successes = arrayOfNulls<ResolvedDns>(total)
        resolveAll(dnsList, SpeedTestConfig.TEST_HOSTNAME) { count, (index, answer) ->
            val server = dnsList[index]
            when (answer) {
                is DnsResolveResult.Success -> successes[index] = ResolvedDns(server, answer)
                is DnsResolveResult.Failed -> {
                    results += SpeedTestResult.failed(server, "DNS 解析失败: ${answer.error}")
                        .copy(latencyMs = answer.latencyMs)
                }
            }
            emit(SpeedTestProgress.ResolvingDns(count, total))
        }

        val resolved = successes.filterNotNull()
        // 同一测速节点下的 DNS 也可能返回不同的游戏下载 IP。
        resolveAll(resolved.map { it.server }, SpeedTestConfig.GAME_DOWNLOAD_HOSTNAME) { _, (index, answer) ->
            if (answer is DnsResolveResult.Success) {
                resolved[index].gameDownloadIp = answer.primaryIp.takeIf { it.isNotBlank() }
            }
        }

        // 按输入顺序分组，避免并发解析的先后影响下载顺序和复用标记。
        val groups = resolved.groupBy { it.answer.primaryIp }
        val diagnostic = diagnose(resolved)
        emit(SpeedTestProgress.DnsResolved(total, resolved.size, groups.size, diagnostic))

        groups.entries.forEachIndexed { index, (ip, group) ->
            emit(SpeedTestProgress.TestingIp(
                index + 1, groups.size, ip, group.map { it.server }, results.toList()
            ))
            val download = try {
                speedTester.testDownloadForIp(ip)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DownloadTestResult.Failed(e.message ?: "下载异常")
            }
            val updated = group.mapIndexed { position, dns ->
                download.toSpeedTestResult(
                    dns.server, ip, dns.answer.latencyMs,
                    reused = position > 0, gameDownloadIp = dns.gameDownloadIp
                )
            }
            results += updated
            emit(SpeedTestProgress.IpCompleted(
                index + 1, groups.size, ip, updated, results.toList()
            ))
        }

        val sorted = results.sortedWith(
            compareByDescending<SpeedTestResult> { it.isSuccess }
                .thenByDescending { it.downloadSpeedBps }
                .thenBy { it.latencyMs }
        )
        emit(SpeedTestProgress.Completed(sorted, groups.size, diagnostic))
    }

    private suspend fun resolveAll(
        servers: List<DnsServer>,
        hostname: String,
        onResult: suspend (Int, IndexedValue<DnsResolveResult>) -> Unit
    ) = coroutineScope {
        val semaphore = Semaphore(SpeedTestConfig.DNS_CONCURRENCY)
        val answers = Channel<IndexedValue<DnsResolveResult>>(Channel.BUFFERED)
        servers.forEachIndexed { index, server ->
            launch {
                val answer = semaphore.withPermit {
                    try {
                        speedTester.resolveDns(server, hostname)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        DnsResolveResult.Failed(0, e.message ?: "解析异常")
                    }
                }
                answers.send(IndexedValue(index, answer))
            }.invokeOnCompletion { cause ->
                // 子任务单独取消时也要唤醒接收方，避免永远等待缺失的结果。
                if (cause != null) answers.close(cause)
            }
        }
        repeat(servers.size) { index ->
            onResult(index + 1, answers.receive())
        }
    }

    private fun diagnose(resolved: List<ResolvedDns>): NetworkDiagnostic {
        if (resolved.isEmpty()) return NetworkDiagnostic.AllDnsFailed
        val fakeIps = resolved.flatMap { it.answer.ipAddresses }
            .filter(IpValidator::isFakeOrLocalIp).distinct()
        if (fakeIps.isNotEmpty()) return NetworkDiagnostic.FakeIpDetected(fakeIps)

        val ip = resolved.first().answer.primaryIp
        val dnsCount = resolved.distinctBy { it.server.primaryDns }.size
        return if (dnsCount >= 3 && resolved.all { it.answer.primaryIp == ip }) {
            NetworkDiagnostic.AllSameIpDetected(ip, dnsCount)
        } else {
            NetworkDiagnostic.Normal
        }
    }

    suspend fun testSingleDns(dnsServer: DnsServer): SpeedTestResult = speedTester.testSpeed(dnsServer)
}

sealed class NetworkDiagnostic {
    object Normal : NetworkDiagnostic()
    data class FakeIpDetected(val sampleIps: List<String>) : NetworkDiagnostic()
    data class AllSameIpDetected(val sharedIp: String, val dnsCount: Int) : NetworkDiagnostic()
    object AllDnsFailed : NetworkDiagnostic()
}

sealed class SpeedTestProgress {
    protected fun fraction(completed: Int, total: Int): Float =
        (completed.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f)

    data class Started(val totalDns: Int) : SpeedTestProgress()

    data class ResolvingDns(val resolvedCount: Int, val totalDns: Int) : SpeedTestProgress() {
        val progress: Float
            get() = 0.25f * fraction(resolvedCount, totalDns)
    }

    data class DnsResolved(
        val totalDns: Int,
        val resolvedDnsCount: Int,
        val uniqueIpCount: Int,
        val diagnostic: NetworkDiagnostic
    ) : SpeedTestProgress()

    data class TestingIp(
        val currentIpIndex: Int,
        val totalUniqueIps: Int,
        val ip: String,
        val linkedDnsServers: List<DnsServer>,
        val completedResults: List<SpeedTestResult>
    ) : SpeedTestProgress() {
        val progress: Float
            get() = 0.25f + 0.75f * fraction(currentIpIndex - 1, totalUniqueIps)
    }

    data class IpCompleted(
        val currentIpIndex: Int,
        val totalUniqueIps: Int,
        val ip: String,
        val updatedResults: List<SpeedTestResult>,
        val completedResults: List<SpeedTestResult>
    ) : SpeedTestProgress() {
        val progress: Float
            get() = 0.25f + 0.75f * fraction(currentIpIndex, totalUniqueIps)
    }

    data class Completed(
        val sortedResults: List<SpeedTestResult>,
        val uniqueIpCount: Int,
        val diagnostic: NetworkDiagnostic
    ) : SpeedTestProgress() {
        val bestResult: SpeedTestResult?
            get() = sortedResults.firstOrNull { it.isSuccess }
    }
}
