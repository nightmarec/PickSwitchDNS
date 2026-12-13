package com.example.switchdns.domain.usecase

import com.example.switchdns.data.model.DnsServer
import com.example.switchdns.data.model.SpeedTestResult
import com.example.switchdns.data.model.TestStatus
import com.example.switchdns.domain.speedtest.DnsResolveResult
import com.example.switchdns.domain.speedtest.DownloadTestResult
import com.example.switchdns.domain.speedtest.SpeedTestConfig
import com.example.switchdns.domain.speedtest.SpeedTestExecutor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class SpeedTestUseCaseTest {
    private val servers = (1..4).map { DnsServer("$it", "DNS $it", "192.0.2.$it") }
    private val ipA = "203.0.113.1"
    private val ipB = "203.0.113.2"

    private class FakeExecutor(
        val resolve: suspend (DnsServer) -> DnsResolveResult,
        val resolveGame: suspend (DnsServer) -> DnsResolveResult = { DnsResolveResult.Failed(0, "无记录") },
        val download: suspend (String) -> DownloadTestResult = { DownloadTestResult.Timeout }
    ) : SpeedTestExecutor {
        val downloads = mutableListOf<String>()
        val gameQueries = mutableListOf<DnsServer>()

        override suspend fun resolveDns(dnsServer: DnsServer) = resolve(dnsServer)

        override suspend fun resolveDns(dnsServer: DnsServer, hostname: String) = when (hostname) {
            SpeedTestConfig.TEST_HOSTNAME -> resolve(dnsServer)
            "atum.hac.lp1.d4c.nintendo.net" -> {
                gameQueries += dnsServer
                resolveGame(dnsServer)
            }
            else -> throw AssertionError("意外的域名 $hostname")
        }

        override suspend fun testDownloadForIp(resolvedIp: String): DownloadTestResult {
            downloads += resolvedIp
            return download(resolvedIp)
        }

        override suspend fun testSpeed(dnsServer: DnsServer): SpeedTestResult =
            error("批量测速不应该调用单个 DNS 测速")
    }

    private fun success(speed: Long) = DownloadTestResult.Success(
        downloadedBytes = speed / 2, transferTimeMs = 500, ttfbMs = 13,
        speedBps = speed, speedMbps = speed / 1048576.0
    )

    private suspend fun completed(fake: FakeExecutor, list: List<DnsServer> = servers) =
        SpeedTestUseCase(fake).executeSpeedTest(list).last() as SpeedTestProgress.Completed

    @Test
    fun resolvesOutOfOrderThenDownloadsEachIpOnceAndFansOutMetrics() = runTest {
        val latencies = listOf(40L, 30L, 20L, 10L)
        var resolved = 0
        var downloading = false
        val fake = FakeExecutor(
            resolve = {
                val index = servers.indexOf(it)
                delay(latencies[index])
                resolved++
                DnsResolveResult.Success(listOf(if (index % 2 == 0) ipA else ipB), latencies[index])
            },
            download = {
                assertEquals(4, resolved)
                assertFalse(downloading)
                downloading = true
                delay(100)
                downloading = false
                success(if (it == ipA) 4000 else 2000)
            }
        )
        val events = SpeedTestUseCase(fake).executeSpeedTest(servers).toList()
        assertEquals(SpeedTestProgress.Started(4), events.first())
        val resolving = events.filterIsInstance<SpeedTestProgress.ResolvingDns>()
        assertEquals(listOf(1, 2, 3, 4), resolving.map { it.resolvedCount })
        assertEquals(listOf(0.0625f, 0.125f, 0.1875f, 0.25f), resolving.map { it.progress })
        assertEquals(SpeedTestProgress.DnsResolved(4, 4, 2, NetworkDiagnostic.Normal), events[5])
        val first = events[6] as SpeedTestProgress.TestingIp
        assertEquals(listOf(servers[0], servers[2]), first.linkedDnsServers)
        assertTrue(first.completedResults.isEmpty())
        assertEquals(0.25f, first.progress)
        val firstDone = events[7] as SpeedTestProgress.IpCompleted
        assertEquals(first.linkedDnsServers, firstDone.updatedResults.map { it.dnsServer })
        assertEquals(firstDone.updatedResults, firstDone.completedResults)
        val second = events[8] as SpeedTestProgress.TestingIp
        assertEquals(0.625f, second.progress)
        assertEquals(firstDone.completedResults, second.completedResults)
        val secondDone = events[9] as SpeedTestProgress.IpCompleted
        assertEquals(1f, secondDone.progress)
        assertEquals(4, secondDone.completedResults.size)
        assertEquals(listOf(ipA, ipB), fake.downloads)

        val done = events.last() as SpeedTestProgress.Completed
        assertEquals(2, done.uniqueIpCount)
        assertSame(NetworkDiagnostic.Normal, done.diagnostic)
        val results = done.sortedResults.sortedBy { it.dnsServer.id }
        assertEquals(servers, results.map { it.dnsServer })
        assertEquals(latencies, results.map { it.latencyMs })
        assertEquals(listOf(ipA, ipB, ipA, ipB), results.map { it.resolvedIp })
        assertEquals(listOf(4000L, 2000L, 4000L, 2000L), results.map { it.downloadSpeedBps })
        assertEquals(listOf(false, false, true, true), results.map { it.reusedSpeedFromIp })
        assertTrue(results.all {
            it.isSuccess && it.ttfbMs == 13L && it.downloadTimeMs == 500L &&
                it.downloadedBytes == it.downloadSpeedBps / 2 &&
                it.downloadSpeedMbps == it.downloadSpeedBps / 1048576.0
        })
    }

    @Test
    fun gameIpsStayPerDnsInBothProgressAndFinalResultsWhenDownloadIsShared() = runTest {
        val otherSubnet = "203.0.114.1"
        val fake = FakeExecutor(
            resolve = {
                if (it == servers.last()) DnsResolveResult.Failed(7, "无记录")
                else DnsResolveResult.Success(listOf(ipA), it.id.toLong())
            },
            resolveGame = {
                delay(10L - it.id.toLong())
                when (it) {
                    servers[0] -> DnsResolveResult.Success(listOf(ipB, otherSubnet), 99)
                    servers[1] -> DnsResolveResult.Success(listOf(otherSubnet, ipB), 88)
                    else -> DnsResolveResult.Failed(77, "超时")
                }
            },
            download = { success(4096) }
        )
        val events = SpeedTestUseCase(fake).executeSpeedTest(servers).toList()
        assertEquals(servers.take(3), fake.gameQueries.sortedBy { it.id })
        assertEquals(listOf(ipA), fake.downloads)
        val ipDone = events.filterIsInstance<SpeedTestProgress.IpCompleted>().single()
        val results = ipDone.updatedResults
        assertEquals(listOf(ipB, otherSubnet, null), results.map { it.gameDownloadIp })
        assertEquals(listOf(true, false, null), results.map { it.isGameDomainConsistent })
        assertEquals(listOf(false, true, true), results.map { it.reusedSpeedFromIp })
        assertEquals(listOf(1L, 2L, 3L), results.map { it.latencyMs })
        assertTrue(results.all { it.isSuccess && it.downloadSpeedBps == 4096L && it.resolvedIp == ipA })
        val done = events.last() as SpeedTestProgress.Completed
        assertEquals(results, done.sortedResults.take(3))
        assertEquals(ipDone.completedResults.toSet(), done.sortedResults.toSet())
        assertNull(done.sortedResults.last().gameDownloadIp)
        assertEquals(NetworkDiagnostic.AllSameIpDetected(ipA, 3), done.diagnostic)
    }

    @Test
    fun gameLookupExceptionDoesNotChangePrimarySpeedOrDiagnostics() = runTest {
        val fake = FakeExecutor(
            resolve = { DnsResolveResult.Success(listOf(ipA), 42) },
            resolveGame = { throw java.io.IOException("离线") },
            download = { success(5000) }
        )
        val done = completed(fake, servers.take(1))
        val result = done.sortedResults.single()
        assertTrue(result.isSuccess)
        assertEquals(ipA, result.resolvedIp)
        assertEquals(42L, result.latencyMs)
        assertEquals(5000L, result.downloadSpeedBps)
        assertNull(result.errorMessage)
        assertNull(result.gameDownloadIp)
        assertNull(result.isGameDomainConsistent)
        assertSame(NetworkDiagnostic.Normal, done.diagnostic)
    }

    @Test
    fun missingOrBlankAddressesHaveUnknownConsistency() {
        val result = SpeedTestResult(servers.first(), resolvedIp = ipA, gameDownloadIp = ipB)
        for (missing in listOf(null, "", "  ")) {
            assertNull(result.copy(resolvedIp = missing).isGameDomainConsistent)
            assertNull(result.copy(gameDownloadIp = missing).isGameDomainConsistent)
        }
        assertEquals(false, result.copy(gameDownloadIp = "203.0.113.256").isGameDomainConsistent)
    }

    @Test
    fun gameCancellationStopsSiblingsAndPropagates() = runTest {
        var active = 0
        val fake = FakeExecutor(
            resolve = { DnsResolveResult.Success(listOf(ipA), 3) },
            resolveGame = {
                if (it == servers.last()) throw CancellationException("游戏下载域名查询取消")
                active++
                try {
                    awaitCancellation()
                } finally {
                    active--
                }
            }
        )
        try {
            completed(fake)
            fail("辅助解析取消被吞掉")
        } catch (e: CancellationException) {
            assertEquals("游戏下载域名查询取消", e.message)
        }
        assertEquals(0, active)
    }

    @Test
    fun limitsConcurrentResolutions() = runTest {
        var active = 0
        var peak = 0
        var gamePeak = 0
        suspend fun lookup(game: Boolean): DnsResolveResult {
            active++
            peak = maxOf(peak, active)
            if (game) gamePeak = maxOf(gamePeak, active)
            delay(10)
            active--
            return DnsResolveResult.Success(listOf(ipA), 10)
        }
        val fake = FakeExecutor(resolve = { lookup(false) }, resolveGame = { lookup(true) })
        completed(fake, List(SpeedTestConfig.DNS_CONCURRENCY * 2) { servers.first() })
        assertEquals(SpeedTestConfig.DNS_CONCURRENCY, peak)
        assertEquals(SpeedTestConfig.DNS_CONCURRENCY, gamePeak)
    }

    @Test
    fun fakeIpHasPriorityEvenWhenOnlyInAdditionalRecords() = runTest {
        val fakeIp = "198.18.1.228"
        for (addresses in listOf(listOf(fakeIp), listOf(ipA, fakeIp))) {
            val fake = FakeExecutor(resolve = { DnsResolveResult.Success(addresses, 10) })
            val events = SpeedTestUseCase(fake).executeSpeedTest(servers).toList()
            val expected = NetworkDiagnostic.FakeIpDetected(listOf(fakeIp))
            assertEquals(expected, events.filterIsInstance<SpeedTestProgress.DnsResolved>().single().diagnostic)
            assertEquals(expected, (events.last() as SpeedTestProgress.Completed).diagnostic)
        }
    }

    @Test
    fun sameIpCountsOnlyDistinctSuccessfulDnsAddresses() = runTest {
        val fake = FakeExecutor(resolve = {
            if (it == servers.last()) DnsResolveResult.Failed(23, "失败")
            else DnsResolveResult.Success(listOf(ipA), 12)
        })
        val events = SpeedTestUseCase(fake).executeSpeedTest(servers).toList()
        val expected = NetworkDiagnostic.AllSameIpDetected(ipA, 3)
        assertEquals(SpeedTestProgress.DnsResolved(4, 3, 1, expected), events[5])
        val failed = (events[6] as SpeedTestProgress.TestingIp).completedResults.single()
        assertEquals(23L, failed.latencyMs)
        assertEquals(TestStatus.FAILED, failed.status)
        assertEquals(expected, (events.last() as SpeedTestProgress.Completed).diagnostic)

        val duplicates = servers.take(2) + servers[0].copy(id = "duplicate")
        assertSame(NetworkDiagnostic.Normal, completed(fake, duplicates).diagnostic)
    }

    @Test
    fun allFailuresAndEmptyInputSkipDownloadAndHaveNoBestResult() = runTest {
        val fake = FakeExecutor(resolve = { DnsResolveResult.Failed(10L - it.id.toLong(), "无结果") })
        for (input in listOf(servers, emptyList())) {
            val events = SpeedTestUseCase(fake).executeSpeedTest(input).toList()
            assertEquals(
                SpeedTestProgress.DnsResolved(input.size, 0, 0, NetworkDiagnostic.AllDnsFailed),
                events[events.lastIndex - 1]
            )
            val done = events.last() as SpeedTestProgress.Completed
            assertSame(NetworkDiagnostic.AllDnsFailed, done.diagnostic)
            assertEquals(0, done.uniqueIpCount)
            assertNull(done.bestResult)
            assertEquals(input.reversed(), done.sortedResults.map { it.dnsServer })
            assertTrue(done.sortedResults.all {
                it.status == TestStatus.FAILED && it.latencyMs == 10L - it.dnsServer.id.toLong()
            })
        }
        assertTrue(fake.downloads.isEmpty())
        assertTrue(fake.gameQueries.isEmpty())
    }

    @Test
    fun sortsBySuccessThenBytesPerSecondThenLatency() = runTest {
        val input = servers + DnsServer("5", "DNS 5", "192.0.2.5")
        val fake = FakeExecutor(
            resolve = {
                val ip = if (it.id == "3") ipA else "203.0.113.${it.id}"
                DnsResolveResult.Success(listOf(ip), 10L - it.id.toLong())
            },
            download = {
                when (it) {
                    ipA -> success(5001).copy(speedMbps = 0.01)
                    ipB -> success(5000).copy(speedMbps = 0.01)
                    "203.0.113.4" -> DownloadTestResult.Failed("离线")
                    else -> DownloadTestResult.Timeout
                }
            }
        )
        val done = completed(fake, input)
        assertEquals(listOf("3", "1", "2", "5", "4"), done.sortedResults.map { it.dnsServer.id })
        assertEquals(TestStatus.TIMEOUT, done.sortedResults[3].status)
        assertEquals(TestStatus.FAILED, done.sortedResults[4].status)
        assertEquals(servers[2], done.bestResult?.dnsServer)
    }

    @Test
    fun downloadFailureFansOutAndOtherIpsStillRun() = runTest {
        val fake = FakeExecutor(
            resolve = {
                val ip = if (it == servers.last()) ipB else ipA
                DnsResolveResult.Success(listOf(ip), it.id.toLong())
            },
            download = {
                if (it == ipA) throw java.io.IOException("离线")
                success(1000)
            }
        )
        val done = completed(fake)
        assertEquals(listOf(ipA, ipB), fake.downloads)
        assertEquals(servers.last(), done.bestResult?.dnsServer)
        val failures = done.sortedResults.drop(1)
        assertEquals(listOf(1L, 2L, 3L), failures.map { it.latencyMs })
        assertEquals(listOf(false, true, true), failures.map { it.reusedSpeedFromIp })
        assertTrue(failures.all {
            it.status == TestStatus.FAILED && it.resolvedIp == ipA && it.errorMessage!!.contains("离线")
        })
    }

    @Test
    fun executorDownloadCancellationPropagates() = runTest {
        val fake = FakeExecutor(
            resolve = { DnsResolveResult.Success(listOf(it.primaryDns), 2) },
            download = { throw CancellationException("下载取消") }
        )
        try {
            completed(fake)
            fail("下载取消被吞掉")
        } catch (e: CancellationException) {
            assertEquals("下载取消", e.message)
        }
        assertEquals(listOf(servers.first().primaryDns), fake.downloads)
    }

    @Test
    fun resolverCancellationStopsOutstandingSiblings() = runTest {
        var active = 0
        val fake = FakeExecutor(resolve = {
            if (it == servers.last()) throw CancellationException("DNS 取消")
            active++
            try {
                awaitCancellation()
            } finally {
                active--
            }
        })
        try {
            completed(fake)
            fail("解析取消被吞掉")
        } catch (e: CancellationException) {
            assertEquals("DNS 取消", e.message)
        }
        assertEquals(0, active)
        assertTrue(fake.downloads.isEmpty())
    }

    @Test
    fun cancellingCollectorStopsDownloadAndSkipsRemainingIps() = runTest {
        val started = CompletableDeferred<Unit>()
        val fake = FakeExecutor(
            resolve = { DnsResolveResult.Success(listOf(it.primaryDns), 2) },
            download = {
                started.complete(Unit)
                awaitCancellation()
            }
        )
        val task = async { completed(fake) }
        started.await()
        task.cancelAndJoin()
        assertTrue(task.isCancelled)
        assertEquals(listOf(servers.first().primaryDns), fake.downloads)
    }
}
