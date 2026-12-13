package com.example.switchdns.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.switchdns.data.model.DnsServer
import com.example.switchdns.data.model.SpeedTestResult
import com.example.switchdns.data.model.TestStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SpeedTestHistoryManagerTest {
    @get:Rule val folder = TemporaryFolder()

    private val server = DnsServer(
        "saved", "家里", "192.0.2.1", "192.0.2.2", "备注", isBuiltIn = false, region = "自定义"
    )
    private val success = SpeedTestResult(
        dnsServer = server,
        resolvedIp = "203.0.113.10",
        gameDownloadIp = "203.0.113.200",
        downloadSpeedBps = 1572864,
        downloadSpeedMbps = 1.5,
        latencyMs = 27,
        ttfbMs = 83,
        downloadedBytes = 3145728,
        downloadTimeMs = 2000,
        reusedSpeedFromIp = true,
        status = TestStatus.SUCCESS,
        testTime = 1712345678901L
    )

    private suspend fun <T> withStore(
        block: suspend (SpeedTestHistoryManager, DataStore<Preferences>) -> T
    ): T {
        val job = SupervisorJob()
        val store = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + job),
            produceFile = { folder.root.resolve("history.preferences_pb") }
        )
        try {
            return block(SpeedTestHistoryManager(store), store)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun fullResultsAndTimestampSurviveReopening() = runTest {
        val failed = SpeedTestResult.failed(DnsServer("other", "备用", "192.0.2.3"), "解析失败")
        val results = listOf(success, failed)
        val time = withStore { history, _ -> history.saveResults(results) }
        withStore { history, _ ->
            val saved = history.getLastResults().first()
            assertEquals(success.gameDownloadIp, saved.first().gameDownloadIp)
            val restored = saved.map { it.toSpeedTestResult() }
            assertEquals(results, restored)
            assertEquals(true, restored.first().isGameDomainConsistent)
            assertNull(restored.last().isGameDomainConsistent)
            assertTrue(time > 0)
            assertEquals(time, history.getLastTestTime().first())
        }
    }

    @Test
    fun clearRemovesResultsTimeAndLegacyBestDnsAcrossReopens() = runTest {
        withStore { history, store ->
            history.saveResults(listOf(success))
            store.edit { it[stringPreferencesKey("best_dns")] = "{}" }
            history.clearHistory()
        }
        withStore { history, store ->
            assertTrue(history.getLastResults().first().isEmpty())
            assertNull(history.getLastTestTime().first())
            assertTrue(store.data.first().asMap().isEmpty())
        }
    }

    @Test
    fun legacyJsonPreservesFieldsAndUsesDefaultsForMissingDetails() = runTest {
        withStore { history, store ->
            store.edit {
                it[stringPreferencesKey("last_results")] = """
                    [{"dnsId":"old","dnsName":"旧记录","primaryDns":"192.0.2.1",
                      "resolvedIp":"203.0.113.5","downloadSpeedMbps":2.5,
                      "latencyMs":10,"status":"SUCCESS","testTime":123}]
                """.trimIndent()
                it[stringPreferencesKey("last_test_time")] = "456"
            }
            val expected = SpeedTestResult(
                DnsServer("old", "旧记录", "192.0.2.1"), resolvedIp = "203.0.113.5",
                downloadSpeedMbps = 2.5, latencyMs = 10, status = TestStatus.SUCCESS, testTime = 123
            )
            assertEquals(expected, history.getLastResults().first().single().toSpeedTestResult())
            assertEquals(456L, history.getLastTestTime().first())
        }
    }

    @Test
    fun v1JsonWithoutGameDownloadIpPreservesDownloadMetricsAndUnknownConsistency() = runTest {
        withStore { history, store ->
            store.edit {
                it[stringPreferencesKey("last_results")] = """
                    [{"dnsId":"v1","dnsName":"旧 DNS","primaryDns":"192.0.2.10",
                      "resolvedIp":"203.0.113.5","downloadSpeedBps":1048576,"downloadSpeedMbps":1.0,
                      "latencyMs":12,"ttfbMs":35,"downloadedBytes":2097152,"downloadTimeMs":2000,
                      "reusedSpeedFromIp":true,"status":"SUCCESS","testTime":123}]
                """.trimIndent()
            }
            val result = history.getLastResults().first().single().toSpeedTestResult()
            assertNull(result.gameDownloadIp)
            assertNull(result.isGameDomainConsistent)
            assertTrue(result.isSuccess && result.reusedSpeedFromIp)
            assertEquals("203.0.113.5", result.resolvedIp)
            assertEquals(1048576L, result.downloadSpeedBps)
            assertEquals(35L, result.ttfbMs)
        }
    }

    @Test
    fun invalidJsonAndTimestampDoNotPreventSubsequentSaves() = runTest {
        withStore { history, store ->
            store.edit {
                it[stringPreferencesKey("last_results")] = "[{"
                it[stringPreferencesKey("last_test_time")] = "invalid"
            }
            assertTrue(history.getLastResults().first().isEmpty())
            assertNull(history.getLastTestTime().first())
            history.saveResults(listOf(success))
            assertEquals(success, history.getLastResults().first().single().toSpeedTestResult())
        }
    }
}
