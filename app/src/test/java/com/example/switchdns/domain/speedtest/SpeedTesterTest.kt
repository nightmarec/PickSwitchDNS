package com.example.switchdns.domain.speedtest

import com.example.switchdns.data.model.DnsServer
import com.example.switchdns.data.model.TestStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit

class SpeedTesterTest {
    private val server = MockWebServer()
    private val hostname = SpeedTestConfig.TEST_HOSTNAME
    private val ip = "127.0.0.1"
    private val url = server.url("/30m").newBuilder().host(hostname).build().toString()

    @After
    fun closeServer() = server.shutdown()

    @Test
    fun testSpeedUsesResolverAndExcludesFirstByteDelay() = runBlocking {
        val resolver = object : DnsResolveProvider {
            override suspend fun resolve(hostname: String, dnsServer: String, port: Int): DnsResolveResult {
                assertEquals(SpeedTestConfig.TEST_HOSTNAME, hostname)
                assertEquals("192.0.2.1", dnsServer)
                assertEquals(53, port)
                return DnsResolveResult.Success(listOf(ip), 23)
            }
        }
        server.enqueue(MockResponse().setBody("abcdef").setBodyDelay(250, TimeUnit.MILLISECONDS))
        val result = SpeedTester(resolver, testUrl = url, maxBytes = 3)
            .testSpeed(DnsServer("test", "test", "192.0.2.1"))
        assertEquals(TestStatus.SUCCESS, result.status)
        assertEquals(ip, result.resolvedIp)
        assertEquals(23L, result.latencyMs)
        assertEquals(3L, result.downloadedBytes)
        assertTrue(result.ttfbMs >= 200)
        assertTrue(result.downloadTimeMs in 1 until result.ttfbMs)
        assertEquals(3000L / result.downloadTimeMs, result.downloadSpeedBps)
        assertFalse(result.reusedSpeedFromIp)
        val request = server.takeRequest()
        assertEquals("/30m", request.path)
        assertEquals(hostname, request.getHeader("Host"))
        assertEquals("Nintendo NX", request.getHeader("User-Agent"))
    }

    @Test
    fun chunkedBodyRespectsByteLimit() = runBlocking {
        server.enqueue(MockResponse().setChunkedBody("abcdefghij", 2))
        val tester = SpeedTester(testUrl = url, maxBytes = 5)
        val result = tester.testDownloadForIp(ip) as DownloadTestResult.Success
        assertEquals(5L, result.downloadedBytes)
    }

    @Test
    fun callerTimeoutIsNotConvertedToDownloadTimeout() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val tester = SpeedTester(testUrl = url)
        assertNull(withTimeoutOrNull(250) { tester.testDownloadForIp(ip) })
    }

    @Test
    fun sampleEndsDuringStalledRead() = runBlocking {
        server.enqueue(MockResponse().setBody("ab").throttleBody(1, 1500, TimeUnit.MILLISECONDS))
        val tester = SpeedTester(testUrl = url, downloadDurationMs = 150, downloadTimeoutMs = 1200)
        val result = tester.testDownloadForIp(ip) as DownloadTestResult.Success
        assertEquals(1L, result.downloadedBytes)
        assertTrue(result.transferTimeMs in 140..1000)
    }

    @Test
    fun failureAndEofAreReportedSeparately() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503).setBody("unavailable"))
        server.enqueue(MockResponse().setBody("ok"))
        val tester = SpeedTester(testUrl = url)
        assertEquals(DownloadTestResult.Failed("HTTP 503"), tester.testDownloadForIp(ip))
        val result = tester.testDownloadForIp(ip) as DownloadTestResult.Success
        assertEquals(2L, result.downloadedBytes)
        assertEquals(result.speedBps / 1048576.0, result.speedMbps, 0.0)
    }

    @Test
    fun overallTimeoutAbortsBlockedCall() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val tester = SpeedTester(testUrl = url, downloadTimeoutMs = 250)
        val result = withTimeout(2000) { tester.testDownloadForIp(ip) }
        assertSame(DownloadTestResult.Timeout, result)
    }

    @Test
    fun callerCancellationAbortsBlockedCall() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val tester = SpeedTester(testUrl = url)
        val job = async(Dispatchers.Default) { tester.testDownloadForIp(ip) }
        assertNotNull(server.takeRequest(2, TimeUnit.SECONDS))
        withTimeout(1500) { job.cancelAndJoin() }
        assertTrue(job.isCancelled)
    }

    @Test(expected = CancellationException::class)
    fun resolverCancellationPropagatesThroughTestSpeed() {
        val resolver = object : DnsResolveProvider {
            override suspend fun resolve(hostname: String, dnsServer: String, port: Int): DnsResolveResult {
                throw CancellationException("cancel")
            }
        }
        runBlocking { SpeedTester(resolver).testSpeed(DnsServer("test", "test", ip)) }
    }

    @Test
    fun clientsShareResourcesAndUseExactHostMatching() {
        val first = CustomDnsOkHttpClient.create("192.0.2.1", "HOST")
        val second = CustomDnsOkHttpClient.create(ip, hostname)
        assertSame(first.connectionPool, second.connectionPool)
        assertSame(first.dispatcher, second.dispatcher)
        assertFalse(first.retryOnConnectionFailure)
        assertEquals("192.0.2.1", first.dns.lookup("host").single().hostAddress)
        assertTrue(first.dns.lookup("localhost").all { it.isLoopbackAddress })
    }
}
