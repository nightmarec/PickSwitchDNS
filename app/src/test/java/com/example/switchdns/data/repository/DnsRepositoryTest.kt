package com.example.switchdns.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.example.switchdns.data.local.CustomDnsStore
import com.example.switchdns.data.local.DataStoreCustomDnsManager
import com.example.switchdns.data.local.DataStoreRemoteDnsManager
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
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class DnsRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    private val builtIn = LocalDnsSource.getBuiltInDnsList()
    private val custom = DnsServer(
        "saved", "家里", "192.0.2.1", isBuiltIn = false, region = "自定义"
    )
    private val remote = DnsServer(
        "remote", "订阅", "192.0.2.9", "192.0.2.10", "备注", isBuiltIn = false, region = "日本"
    )
    private val remoteJson = """
        {"id":"remote","name":"订阅","primary":"192.0.2.9","secondary":"192.0.2.10",
         "description":"备注","region":"日本"}
    """.trimIndent()

    private suspend fun <T> withDataStore(
        name: String,
        block: suspend (DataStore<Preferences>) -> T
    ): T {
        val job = SupervisorJob()
        val store = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + job),
            produceFile = { folder.root.resolve("$name.preferences_pb") }
        )
        try {
            return block(store)
        } finally {
            job.cancelAndJoin()
        }
    }

    private suspend fun withRemoteStore(block: suspend (DataStoreRemoteDnsManager) -> Unit) {
        withDataStore("remote") { block(DataStoreRemoteDnsManager(it)) }
    }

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
    fun refreshPersistsUrlAndServersAcrossReopensAndClearKeepsCustomDns() = runTest {
        val customStore = FakeStore(listOf(custom))
        MockWebServer().use { server ->
            val url = server.url("/subscription").toString()
            server.enqueue(MockResponse().setBody("""{"servers":[$remoteJson]}"""))
            withRemoteStore { store ->
                val repository = DnsRepository(customDnsStore = customStore, remoteDnsStore = store)
                assertEquals("", repository.getRemoteDnsUrl())
                assertEquals(1, repository.refreshRemoteDnsList("  $url  ").getOrThrow())
                assertEquals(url, repository.getRemoteDnsUrl())
                assertEquals(builtIn + custom + remote, repository.dnsList.value)
                assertFalse(repository.isLoading.value)
            }
            withRemoteStore { store ->
                val repository = DnsRepository(customDnsStore = customStore, remoteDnsStore = store)
                assertEquals(url, repository.getRemoteDnsUrl())
                assertEquals(listOf(remote), store.getCachedRemoteDns())
                assertEquals(builtIn + custom + remote, repository.loadDnsList())
                assertEquals(1, server.requestCount)
                assertFalse(repository.removeCustomDns(remote.id))
                assertEquals(0, customStore.writes)
                repository.clearRemoteDns()
                assertEquals(builtIn + custom, repository.dnsList.value)
                assertEquals(listOf(custom), customStore.saved)
            }
            withRemoteStore { store ->
                assertEquals("", store.getRemoteUrl())
                assertTrue(store.getCachedRemoteDns().isEmpty())
                assertEquals(builtIn + custom, DnsRepository(
                    customDnsStore = customStore, remoteDnsStore = store
                ).loadDnsList())
            }
        }
    }

    @Test
    fun sourceMembershipComesFromStorageEvenWithMisleadingIdsAndRegions() = runTest {
        withRemoteStore { store ->
            val saved = custom.copy(id = "remote_saved", region = "远程")
            val subscribed = remote.copy(id = "custom_192.0.2.9", region = "自定义")
            store.saveRemoteConfig("https://example.invalid/dns", listOf(subscribed))
            val repository = DnsRepository(customDnsStore = FakeStore(listOf(saved)), remoteDnsStore = store)
            val all = repository.loadDnsList()
            val loaded = repository.sources
            assertEquals(builtIn + saved + subscribed, all)
            assertEquals(all, loaded.dnsList)
            assertEquals(listOf(saved), loaded.customDnsList)
            assertEquals(listOf(subscribed), loaded.remoteDnsList)
            assertFalse(repository.removeCustomDns(subscribed.id))
            assertTrue(repository.refreshRemoteDnsList("invalid").isFailure)
            assertEquals(loaded, repository.sources)
            repository.clearRemoteDns()
            assertEquals(DnsSources(builtIn + saved, listOf(saved)), repository.sources)
        }
    }

    @Test
    fun identicalMergedListCanChangeSourceWhenCustomOverridesCachedServer() = runTest {
        withRemoteStore { store ->
            val stored = custom.copy(id = "custom_${custom.primaryDns}")
            store.saveRemoteConfig("https://example.invalid/dns", listOf(stored))
            val repository = DnsRepository(remoteDnsStore = store)
            val all = repository.loadDnsList()
            val subscribed = DnsSources(all, remoteDnsList = listOf(stored))
            assertEquals(subscribed, repository.sources)
            assertEquals(stored, repository.addCustomDns(stored.name, stored.primaryDns).getOrThrow())
            assertEquals(DnsSources(all, customDnsList = listOf(stored)), repository.sources)
            assertEquals(listOf(stored), store.getCachedRemoteDns())
            assertTrue(repository.removeCustomDns(stored.id))
            assertEquals(subscribed, repository.sources)
        }
    }

    @Test
    fun refreshCountsOnlyVisibleServersAndRemovingCustomRevealsCachedConflicts() = runTest {
        MockWebServer().use { server ->
            val url = server.url("/dns").toString()
            server.enqueue(MockResponse().setBody("""
                {"servers":[
                    {"id":"${builtIn.first().id}","name":"内置 ID","primary":"192.0.2.3"},
                    {"id":"builtin-ip","name":"内置 IP","primary":"${builtIn.last().primaryDns}"},
                    {"id":"saved","name":"自定义 ID","primary":"192.0.2.4"},
                    {"id":"custom-ip","name":"自定义 IP","primary":"192.0.2.1"},
                    $remoteJson,
                    {"id":"remote","name":"订阅 ID","primary":"192.0.2.6"},
                    {"id":"remote-ip","name":"订阅 IP","primary":"192.0.2.9"}
                ]}
            """.trimIndent()))
            withRemoteStore { store ->
                val customStore = FakeStore(listOf(custom))
                val repository = DnsRepository(customDnsStore = customStore, remoteDnsStore = store)
                assertEquals(1, repository.refreshRemoteDnsList(url).getOrThrow())
                assertEquals(builtIn + custom + remote, repository.dnsList.value)
                assertEquals(listOf(custom), repository.sources.customDnsList)
                assertEquals(listOf(remote), repository.sources.remoteDnsList)
                val cached = store.getCachedRemoteDns()
                assertEquals(7, cached.size)
                assertTrue(repository.removeCustomDns(custom.id))
                assertFalse(repository.removeCustomDns(custom.id))
                assertEquals(builtIn + cached[2] + cached[3] + remote, repository.dnsList.value)
                assertTrue(repository.sources.customDnsList.isEmpty())
                assertEquals(listOf(cached[2], cached[3], remote), repository.sources.remoteDnsList)
                assertEquals(cached, store.getCachedRemoteDns())
                assertEquals(repository.dnsList.value, repository.loadDnsList())

                val added = repository.addCustomDns("本地优先", remote.primaryDns).getOrThrow()
                assertEquals(added, repository.dnsList.value.single { it.primaryDns == remote.primaryDns })
                assertTrue(repository.removeCustomDns(added.id))
                assertEquals(remote, repository.findDnsById(remote.id))
                assertEquals(cached, store.getCachedRemoteDns())
            }
        }
    }

    @Test
    fun storedUrlSupportsBothRefreshPathsAndFailuresPreserveOldSubscription() = runTest {
        MockWebServer().use { server ->
            val url = server.url("/saved").toString()
            val badUrl = server.url("/broken").toString()
            withRemoteStore { store ->
                store.saveRemoteUrl(url)
                store.saveCachedRemoteDns(listOf(remote))
            }
            withRemoteStore { store ->
                val repository = DnsRepository(remoteDnsStore = store)
                server.enqueue(MockResponse().setResponseCode(500))
                assertEquals(builtIn + remote, repository.loadDnsList(includeRemote = true))
                assertEquals("/saved", server.takeRequest().path)
                server.enqueue(MockResponse().setBody("""{"servers":[]}"""))
                assertTrue(repository.refreshRemoteDnsList(badUrl).isFailure)
                assertTrue(repository.refreshRemoteDnsList("  ").isFailure)
                assertEquals("/broken", server.takeRequest().path)
                assertEquals(url, repository.getRemoteDnsUrl())
                assertEquals(listOf(remote), store.getCachedRemoteDns())
                assertEquals(builtIn + remote, repository.dnsList.value)
                assertFalse(repository.isLoading.value)

                server.enqueue(MockResponse().setBody("""
                    {"servers":[{"id":"new","name":"更新","primary":"192.0.2.123"}]}
                """.trimIndent()))
                assertTrue(repository.refreshRemoteDnsList())
                assertEquals("/saved", server.takeRequest().path)
                assertEquals("new", store.getCachedRemoteDns().single().id)
                assertNull(repository.findDnsById(remote.id))
                server.enqueue(MockResponse().setBody("""{"servers":[$remoteJson]}"""))
                assertEquals(builtIn + remote, repository.loadDnsList(includeRemote = true))
                assertEquals("/saved", server.takeRequest().path)
            }
        }
    }

    @Test
    fun noStoreRetainsSubscriptionInMemoryAndCountsFullyShadowedRefreshAsZero() = runTest {
        MockWebServer().use { server ->
            val url = server.url("/memory").toString()
            val repository = DnsRepository()
            val added = repository.addCustomDns("本地", remote.primaryDns).getOrThrow()
            server.enqueue(MockResponse().setBody("""{"servers":[$remoteJson]}"""))
            assertEquals(0, repository.refreshRemoteDnsList(url).getOrThrow())
            assertEquals(builtIn + added, repository.loadDnsList())
            assertEquals(url, repository.getRemoteDnsUrl())
            assertTrue(repository.removeCustomDns(added.id))
            assertEquals(builtIn + remote, repository.dnsList.value)
            server.enqueue(MockResponse().setResponseCode(404))
            assertFalse(repository.refreshRemoteDnsList())
            assertEquals(builtIn + remote, repository.loadDnsList())
            repository.clearRemoteDns()
            assertEquals("", repository.getRemoteDnsUrl())
            assertEquals(builtIn, repository.loadDnsList())
        }
    }

    @Test
    fun customAndRemoteRemainIndependentEvenWithSharedPreferences() = runTest {
        withDataStore("shared") { preferences ->
            val customStore = DataStoreCustomDnsManager(preferences)
            val remoteStore = DataStoreRemoteDnsManager(preferences)
            customStore.saveCustomDnsList(listOf(custom))
            remoteStore.saveRemoteConfig("https://example.invalid/dns", listOf(remote))
            val repository = DnsRepository(customDnsStore = customStore, remoteDnsStore = remoteStore)
            assertEquals(builtIn + custom + remote, repository.loadDnsList())
            assertTrue(repository.removeCustomDns(custom.id))
            assertEquals(listOf(remote), remoteStore.getCachedRemoteDns())
            val added = repository.addCustomDns("本地", custom.primaryDns).getOrThrow()
            repository.clearRemoteDns()
            assertEquals(listOf(added), customStore.getCustomDnsList())
            assertTrue(remoteStore.getCachedRemoteDns().isEmpty())
            assertEquals(builtIn + added, repository.loadDnsList())
        }
    }

    @Test
    fun preferencesSurviveReopeningTheDataStore() = runTest {
        suspend fun <T> withRepository(block: suspend (DnsRepository) -> T) = withDataStore("custom") {
            block(DnsRepository(customDnsStore = DataStoreCustomDnsManager(it)))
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
