package com.example.switchdns.viewmodel

import com.example.switchdns.data.model.DnsServer
import com.example.switchdns.data.model.SpeedTestResult
import com.example.switchdns.data.model.TestStatus
import com.example.switchdns.domain.usecase.NetworkDiagnostic
import com.example.switchdns.domain.usecase.SpeedTestProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiStateTest {
    private val dns = DnsServer("one", "节点一", "192.0.2.1")
    private val other = DnsServer("two", "节点二", "192.0.2.2")
    private val ip = "198.18.0.1"
    private val diagnostic = NetworkDiagnostic.FakeIpDetected(listOf(ip))
    private val best = SpeedTestResult(
        dns, resolvedIp = ip, downloadSpeedBps = 2097152, latencyMs = 5, status = TestStatus.SUCCESS
    )
    private val reused = best.copy(dnsServer = other, latencyMs = 12, reusedSpeedFromIp = true)
    private val results = listOf(best, reused)

    @Test
    fun progressClearsPreviousRunTracksBothStagesAndPublishesRecommendationOnlyAtCompletion() {
        val initial = UiState(dnsList = listOf(dns, other)).restoreResults(results, 123L)
        val start = initial.onProgress(SpeedTestProgress.Started(2))
        assertTrue(start.isTesting)
        assertFalse(start.hasResults)
        assertNull(start.bestResult)
        assertNull(start.lastTestTime)
        assertEquals(0, start.uniqueIpCount)

        val resolving = start.onProgress(SpeedTestProgress.ResolvingDns(1, 2))
        assertTrue(resolving.statusMessage.contains("1/2"))
        assertEquals(0.125f, resolving.progress, 0f)
        val resolved = resolving.onProgress(SpeedTestProgress.DnsResolved(2, 2, 1, diagnostic))
        assertEquals(0.25f, resolved.progress, 0f)
        assertEquals(1, resolved.uniqueIpCount)
        assertEquals(diagnostic, resolved.networkDiagnostic)

        val testing = resolved.onProgress(
            SpeedTestProgress.TestingIp(1, 1, ip, listOf(dns, other), emptyList())
        )
        assertEquals(dns, testing.currentTestingDns)
        assertTrue(testing.statusMessage.contains(ip))
        assertTrue(testing.statusMessage.contains(dns.name))
        val measured = testing.onProgress(SpeedTestProgress.IpCompleted(1, 1, ip, results, results))
        assertNull(measured.currentTestingDns)
        assertEquals(results, measured.testResults)
        assertNull(measured.bestResult)

        val done = measured.onProgress(SpeedTestProgress.Completed(results, 1, diagnostic))
        assertFalse(done.isTesting)
        assertEquals(1f, done.progress, 0f)
        assertEquals(best, done.bestResult)
        assertEquals(2, done.successCount)
        assertEquals(diagnostic, done.networkDiagnostic)
        assertTrue(done.isUpdatingHistory)
    }

    @Test
    fun allFailuresProduceNoRecommendationAndClearResetsDiagnostic() {
        val failed = listOf(SpeedTestResult.failed(dns, "解析失败"))
        val done = UiState(dnsList = listOf(dns))
            .onProgress(SpeedTestProgress.Started(1))
            .onProgress(SpeedTestProgress.DnsResolved(1, 0, 0, NetworkDiagnostic.AllDnsFailed))
            .onProgress(SpeedTestProgress.Completed(failed, 0, NetworkDiagnostic.AllDnsFailed))
            .copy(lastTestTime = 456L, isUpdatingHistory = false)
        assertNull(done.bestResult)
        assertEquals(NetworkDiagnostic.AllDnsFailed, done.networkDiagnostic)
        assertEquals(failed, done.testResults)
        assertEquals(UiState(dnsList = listOf(dns)), done.restoreResults(emptyList(), null))
    }

    @Test
    fun restoreCountsUniqueIpsAndChoosesFastestSuccessWithLowerLatencyOnTie() {
        val failed = SpeedTestResult.failed(DnsServer("three", "失败", "192.0.2.3"), "超时")
        val legacy = SpeedTestResult(
            DnsServer("old", "旧记录", "192.0.2.4"), resolvedIp = "203.0.113.10",
            downloadSpeedMbps = 1.5, status = TestStatus.SUCCESS
        )
        val restored = UiState().restoreResults(listOf(failed, legacy, reused, best), 123L)
        assertEquals(2, restored.uniqueIpCount)
        assertEquals(123L, restored.lastTestTime)
        assertEquals(best, restored.bestResult)
        assertEquals(legacy, UiState().restoreResults(listOf(failed, legacy), 1L).bestResult)
        assertEquals(UiState(), restored.restoreResults(emptyList(), null))
    }
}
