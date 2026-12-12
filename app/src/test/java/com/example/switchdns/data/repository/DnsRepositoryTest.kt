package com.example.switchdns.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.switchdns.data.local.CustomDnsStore
import com.example.switchdns.data.local.DataStoreCustomDnsManager
import com.example.switchdns.data.model.DnsServer
import com.example.switchdns.data.source.LocalDnsSource
import com.example.switchdns.util.IpValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class DnsRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    private val builtIn = LocalDnsSource.getBuiltInDnsList()
    private val custom = DnsServer(
        "saved", "家里", "192.0.2.1", isBuiltIn = false, region = "自定义"
    )

    private class FakeStore(var saved: List<DnsServer> = emptyList()) : CustomDnsStore {
        var writes = 0
        var failWrites = false
        override suspend fun getCustomDnsList() = saved

        override suspend fun saveCustomDnsList(list: List<DnsServer>) {
            delay(1)
            if (failWrites) throw IOException("写入失败")
            writes++
            saved = list.toList()
        }
    }

    @Test
    fun catalogHasUniqueIdsAndAddressesAcrossAllRegions() {
        assertEquals(23, builtIn.size)
        assertEquals(builtIn.size, builtIn.distinctBy { it.id }.size)
        assertEquals(builtIn.size, builtIn.distinctBy { it.primaryDns }.size)
        assertTrue(builtIn.all {
            it.isBuiltIn && IpValidator.isValidIpv4(it.primaryDns) &&
                (it.secondaryDns?.let(IpValidator::isValidIpv4) != false)
        })
        assertEquals(
            mapOf("国内" to 10, "国际" to 4, "韩国" to 3, "台湾" to 2, "香港" to 2, "日本" to 2),
            builtIn.groupingBy { it.region }.eachCount()
        )
    }

    @Test
    fun loadMergesSavedEntriesWithBuiltInsTakingPrecedenceOnEitherKey() = runTest {
        val store = FakeStore(listOf(
            custom.copy(id = builtIn.first().id),
            custom.copy(primaryDns = builtIn.last().primaryDns),
            custom, custom.copy(id = "other"), custom.copy(primaryDns = "192.0.2.2")
        ))
        val repository = DnsRepository(customDnsStore = store)
        assertEquals(builtIn + custom, repository.loadDnsList())
        assertEquals(builtIn + custom, repository.dnsList.value)
        assertEquals(0, store.writes)
        assertFalse(repository.isLoading.value)
    }

    @Test
    fun addBeforeInitialLoadPersistsOnlyCustomEntriesAndUpdatesFlow() = runTest {
        val store = FakeStore(listOf(custom))
        val repository = DnsRepository(customDnsStore = store)
        val added = repository.addCustomDns("  测试  ", "192.0.2.2", "192.0.2.3", "备注").getOrThrow()
        assertFalse(added.isBuiltIn)
        assertEquals("自定义", added.region)
        assertEquals("测试", added.name)
        assertEquals("192.0.2.2", added.primaryDns)
        assertEquals("192.0.2.3", added.secondaryDns)
        assertEquals("备注", added.description)
        assertEquals(listOf(custom, added), store.saved)
        assertEquals(builtIn + custom + added, repository.dnsList.value)
        assertEquals(added, repository.findDnsById(added.id))
        assertEquals(repository.dnsList.value, DnsRepository(customDnsStore = store).loadDnsList())
    }

    @Test
    fun rejectsInvalidNamesAddressesAndDuplicatePrimariesWithoutSaving() = runTest {
        val store = FakeStore(listOf(custom))
        val repository = DnsRepository(customDnsStore = store)
        val original = repository.loadDnsList()
        assertTrue(repository.addCustomDns("   ", "192.0.2.2").isFailure)
        assertTrue(repository.addCustomDns("测试", "192.0.2.02").isFailure)
        assertTrue(repository.addCustomDns("测试", "192.0.2.2", "256.0.2.3").isFailure)
        assertTrue(repository.addCustomDns("测试", "192.0.2.2 ", null).isFailure)
        assertTrue(repository.addCustomDns("测试", builtIn.first().primaryDns).isFailure)
        assertTrue(repository.addCustomDns("测试", custom.primaryDns).isFailure)
        assertEquals(original, repository.dnsList.value)
        assertEquals(0, store.writes)
    }

    @Test
    fun removeOnlyDeletesSavedCustomEntries() = runTest {
        val store = FakeStore(listOf(custom))
        val repository = DnsRepository(customDnsStore = store)
        repository.loadDnsList()
        assertFalse(repository.removeCustomDns(builtIn.first().id))
        assertFalse(repository.removeCustomDns("missing"))
        assertTrue(repository.removeCustomDns(custom.id))
        assertFalse(repository.removeCustomDns(custom.id))
        assertEquals(1, store.writes)
        assertTrue(store.saved.isEmpty())
        assertEquals(builtIn, repository.dnsList.value)
        assertEquals(builtIn, repository.loadDnsList())
    }

    @Test
    fun fallbackRetainsCustomDnsAcrossReloads() = runTest {
        val repository = DnsRepository()
        val added = repository.addCustomDns("测试", custom.primaryDns).getOrThrow()
        assertEquals(builtIn + added, repository.loadDnsList())
        assertTrue(repository.removeCustomDns(added.id))
        assertEquals(builtIn, repository.loadDnsList())
    }

    @Test
    fun failedWritesLeavePreviousStateIntact() = runTest {
        val store = FakeStore(listOf(custom)).apply { failWrites = true }
        val repository = DnsRepository(customDnsStore = store)
        val original = repository.loadDnsList()
        assertTrue(repository.addCustomDns("测试", "192.0.2.2").isFailure)
        assertFalse(repository.removeCustomDns(custom.id))
        assertEquals(original, repository.dnsList.value)
        assertEquals(listOf(custom), store.saved)
    }

    @Test
    fun concurrentAddsDoNotLoseUpdatesOrCreateDuplicates() = runTest {
        val store = FakeStore()
        val repository = DnsRepository(customDnsStore = store)
        val results = listOf(1, 2, 1).map { i ->
            async { repository.addCustomDns("DNS $i", "192.0.2.$i") }
        }.awaitAll()
        assertEquals(2, results.count { it.isSuccess })
        assertEquals(setOf("192.0.2.1", "192.0.2.2"), store.saved.map { it.primaryDns }.toSet())
        assertEquals(builtIn + store.saved, repository.dnsList.value)
    }

    @Test
    fun preferencesSurviveReopeningTheDataStore() = runTest {
        val file = File(folder.root, "custom.preferences_pb")
        suspend fun <T> withRepository(block: suspend (DnsRepository) -> T): T {
            val job = SupervisorJob()
            val dataStore = PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO + job),
                produceFile = { file }
            )
            try {
                return block(DnsRepository(customDnsStore = DataStoreCustomDnsManager(dataStore)))
            } finally {
                job.cancelAndJoin()
            }
        }
        val saved = withRepository {
            assertEquals(builtIn, it.loadDnsList())
            it.addCustomDns("测试", "192.0.2.1", "192.0.2.2", "备注").getOrThrow()
        }
        withRepository {
            assertEquals(builtIn + saved, it.loadDnsList())
            assertTrue(it.removeCustomDns(saved.id))
        }
        withRepository { assertEquals(builtIn, it.loadDnsList()) }
    }
}
