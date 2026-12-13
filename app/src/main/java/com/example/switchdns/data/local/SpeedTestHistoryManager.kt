package com.example.switchdns.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.switchdns.data.model.DnsServer
import com.example.switchdns.data.model.SpeedTestResult
import com.example.switchdns.data.model.TestStatus
import com.google.gson.Gson
import com.google.gson.JsonParseException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.speedTestDataStore by preferencesDataStore(name = "speed_test_history")

class SpeedTestHistoryManager internal constructor(
    private val store: DataStore<Preferences>
) {
    constructor(context: Context) : this(context.applicationContext.speedTestDataStore)

    private val gson = Gson()
    private val lastResults = stringPreferencesKey("last_results")
    private val lastTestTime = stringPreferencesKey("last_test_time")
    private val legacyBestDns = stringPreferencesKey("best_dns")

    suspend fun saveResults(results: List<SpeedTestResult>): Long {
        val time = System.currentTimeMillis()
        store.edit {
            it[lastResults] = gson.toJson(results.map { result -> result.toSerializable() })
            it[lastTestTime] = time.toString()
            it.remove(legacyBestDns)
        }
        return time
    }

    fun getLastResults(): Flow<List<SerializableResult>> = store.data.map { preferences ->
        val json = preferences[lastResults] ?: return@map emptyList()
        try {
            gson.fromJson(json, Array<SerializableResult>::class.java)
                ?.filterNotNull()
                ?.filter { it.dnsId.isNotBlank() && it.primaryDns.isNotBlank() }
                ?.distinctBy { it.dnsId }
                .orEmpty()
        } catch (_: JsonParseException) {
            emptyList()
        }
    }

    fun getLastTestTime(): Flow<Long?> = store.data.map { it[lastTestTime]?.toLongOrNull() }

    suspend fun clearHistory() {
        store.edit {
            it.remove(lastResults)
            it.remove(lastTestTime)
            it.remove(legacyBestDns)
        }
    }

    // 全部参数提供默认值，Gson 可通过无参构造器补齐旧版本缺少的字段。
    data class SerializableResult(
        val dnsId: String = "",
        val dnsName: String = "",
        val primaryDns: String = "",
        val secondaryDns: String? = null,
        val description: String = "",
        val region: String = "",
        val isBuiltIn: Boolean = true,
        val resolvedIp: String? = null,
        val downloadSpeedBps: Long = 0,
        val downloadSpeedMbps: Double = 0.0,
        val latencyMs: Long = 0,
        val ttfbMs: Long = 0,
        val downloadedBytes: Long = 0,
        val downloadTimeMs: Long = 0,
        val reusedSpeedFromIp: Boolean = false,
        val status: String = TestStatus.PENDING.name,
        val errorMessage: String? = null,
        val testTime: Long = 0,
        val gameDownloadIp: String? = null
    ) {
        fun toSpeedTestResult() = SpeedTestResult(
            dnsServer = DnsServer(
                id = dnsId,
                name = dnsName,
                primaryDns = primaryDns,
                secondaryDns = secondaryDns,
                description = description,
                region = region,
                isBuiltIn = isBuiltIn
            ),
            resolvedIp = resolvedIp,
            gameDownloadIp = gameDownloadIp,
            downloadSpeedBps = downloadSpeedBps,
            downloadSpeedMbps = downloadSpeedMbps,
            latencyMs = latencyMs,
            ttfbMs = ttfbMs,
            downloadedBytes = downloadedBytes,
            downloadTimeMs = downloadTimeMs,
            reusedSpeedFromIp = reusedSpeedFromIp,
            status = TestStatus.entries.find { it.name == status } ?: TestStatus.FAILED,
            errorMessage = errorMessage,
            testTime = testTime
        )
    }

    private fun SpeedTestResult.toSerializable() = SerializableResult(
        dnsId = dnsServer.id,
        dnsName = dnsServer.name,
        primaryDns = dnsServer.primaryDns,
        secondaryDns = dnsServer.secondaryDns,
        description = dnsServer.description,
        region = dnsServer.region,
        isBuiltIn = dnsServer.isBuiltIn,
        resolvedIp = resolvedIp,
        gameDownloadIp = gameDownloadIp,
        downloadSpeedBps = downloadSpeedBps,
        downloadSpeedMbps = downloadSpeedMbps,
        latencyMs = latencyMs,
        ttfbMs = ttfbMs,
        downloadedBytes = downloadedBytes,
        downloadTimeMs = downloadTimeMs,
        reusedSpeedFromIp = reusedSpeedFromIp,
        status = status.name,
        errorMessage = errorMessage,
        testTime = testTime
    )
}
