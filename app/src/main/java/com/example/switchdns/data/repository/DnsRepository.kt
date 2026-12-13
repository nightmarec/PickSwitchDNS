package com.example.switchdns.data.repository

import com.example.switchdns.data.local.CustomDnsStore
import com.example.switchdns.data.local.RemoteDnsStore
import com.example.switchdns.data.model.DnsServer
import com.example.switchdns.data.source.LocalDnsSource
import com.example.switchdns.data.source.RemoteDnsSource
import com.example.switchdns.domain.speedtest.SpeedTestConfig
import com.example.switchdns.util.IpValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 同一次合并得到的有效条目，远程列表不含被内置或自定义 DNS 遮盖的缓存。 */
data class DnsSources(
    val dnsList: List<DnsServer>,
    val customDnsList: List<DnsServer> = emptyList(),
    val remoteDnsList: List<DnsServer> = emptyList()
)

class DnsRepository(
    private val remoteDnsSource: RemoteDnsSource = RemoteDnsSource(),
    private val customDnsStore: CustomDnsStore? = null,
    private val remoteDnsStore: RemoteDnsStore? = null
) {
    private val _dnsList = MutableStateFlow<List<DnsServer>>(emptyList())
    val dnsList: StateFlow<List<DnsServer>> = _dnsList.asStateFlow()

    @Volatile
    var sources = DnsSources(emptyList())
        private set

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val mutex = Mutex()
    private val builtIn = LocalDnsSource.getBuiltInDnsList()
    private var inMemoryCustom = emptyList<DnsServer>()
    private var inMemoryRemote = emptyList<DnsServer>()
    private var inMemoryRemoteUrl = ""

    suspend fun loadDnsList(includeRemote: Boolean = false): List<DnsServer> = mutex.withLock {
        _isLoading.value = true
        try {
            val custom = readCustom()
            publish(custom, readRemote())
            if (includeRemote) refreshRemoteLocked(null, custom)
            _dnsList.value
        } finally {
            _isLoading.value = false
        }
    }

    fun getLocalDnsList(): List<DnsServer> = builtIn

    suspend fun getRemoteDnsUrl(): String = mutex.withLock { readRemoteUrl() }

    suspend fun refreshRemoteDnsList(): Boolean = refreshRemote(null).isSuccess

    suspend fun refreshRemoteDnsList(url: String): Result<Int> = refreshRemote(url.trim())

    private suspend fun refreshRemote(url: String?): Result<Int> = mutex.withLock {
        _isLoading.value = true
        try {
            refreshRemoteLocked(url)
        } finally {
            _isLoading.value = false
        }
    }

    private suspend fun refreshRemoteLocked(url: String?, custom: List<DnsServer>? = null): Result<Int> {
        return try {
            val address = url ?: readRemoteUrl().ifBlank { SpeedTestConfig.REMOTE_DNS_LIST_URL }
            val servers = remoteDnsSource.fetchDnsListResult(address).getOrThrow()
            val localCustom = custom ?: readCustom()
            // 缓存保留被自定义 DNS 遮盖的条目，删除自定义 DNS 后即可重新显示。
            if (remoteDnsStore != null) {
                remoteDnsStore.saveRemoteConfig(address, servers)
            } else {
                inMemoryRemoteUrl = address
                inMemoryRemote = servers
            }
            publish(localCustom, servers)
            Result.success(sources.remoteDnsList.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun clearRemoteDns() = mutex.withLock {
        val custom = readCustom()
        remoteDnsStore?.clearRemoteConfig()
        inMemoryRemoteUrl = ""
        inMemoryRemote = emptyList()
        publish(custom, emptyList())
    }

    suspend fun addCustomDns(
        name: String,
        primaryDns: String,
        secondaryDns: String? = null,
        description: String = ""
    ): Result<DnsServer> = mutex.withLock {
        try {
            require(name.isNotBlank()) { "DNS 名称不能为空" }
            require(IpValidator.isValidIpv4(primaryDns)) { "主 DNS 地址无效" }
            require(secondaryDns == null || IpValidator.isValidIpv4(secondaryDns)) {
                "备用 DNS 地址无效"
            }
            val custom = readCustom()
            val server = DnsServer(
                id = "custom_$primaryDns",
                name = name.trim(),
                primaryDns = primaryDns,
                secondaryDns = secondaryDns,
                description = description,
                isBuiltIn = false,
                region = "自定义"
            )
            require((builtIn + custom).none { it.primaryDns == primaryDns || it.id == server.id }) {
                "DNS 已存在"
            }
            saveCustom(custom + server)
            Result.success(server)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun removeCustomDns(id: String): Boolean = mutex.withLock {
        try {
            val custom = readCustom()
            if (custom.none { it.id == id }) return@withLock false
            saveCustom(custom.filterNot { it.id == id })
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    // 直接增删时也读取已保存的条目，无需预先调用 loadDnsList。
    private suspend fun readCustom(): List<DnsServer> {
        val stored = customDnsStore?.getCustomDnsList() ?: return inMemoryCustom
        return unique(builtIn + stored.filterNot { it.isBuiltIn }).drop(builtIn.size)
    }

    private suspend fun saveCustom(custom: List<DnsServer>) {
        val remote = readRemote()
        if (customDnsStore == null) inMemoryCustom = custom
        else customDnsStore.saveCustomDnsList(custom)
        publish(custom, remote)
    }

    // readCustom 已与内置列表去重。保留合并顺序，来源不依赖可由订阅指定的 ID、地区或名称。
    private fun publish(custom: List<DnsServer>, remote: List<DnsServer>) {
        val local = builtIn + custom
        val merged = unique(local + remote)
        sources = DnsSources(merged, custom, merged.drop(local.size))
        _dnsList.value = merged
    }

    private suspend fun readRemoteUrl() = remoteDnsStore?.getRemoteUrl() ?: inMemoryRemoteUrl

    private suspend fun readRemote() = remoteDnsStore?.getCachedRemoteDns() ?: inMemoryRemote

    private fun unique(servers: List<DnsServer>): List<DnsServer> {
        val ids = mutableSetOf<String>()
        val addresses = mutableSetOf<String>()
        return servers.filter { server ->
            if (server.id in ids || server.primaryDns in addresses) return@filter false
            ids += server.id
            addresses += server.primaryDns
            true
        }
    }

    fun findDnsById(id: String): DnsServer? = _dnsList.value.find { it.id == id }
}
