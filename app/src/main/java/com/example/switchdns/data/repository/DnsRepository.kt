package com.example.switchdns.data.repository

import com.example.switchdns.data.local.CustomDnsStore
import com.example.switchdns.data.model.DnsServer
import com.example.switchdns.data.source.LocalDnsSource
import com.example.switchdns.data.source.RemoteDnsSource
import com.example.switchdns.util.IpValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class DnsRepository(
    private val remoteDnsSource: RemoteDnsSource = RemoteDnsSource(),
    private val customDnsStore: CustomDnsStore? = null
) {
    private val _dnsList = MutableStateFlow<List<DnsServer>>(emptyList())
    val dnsList: StateFlow<List<DnsServer>> = _dnsList.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val mutex = Mutex()
    private val builtIn = LocalDnsSource.getBuiltInDnsList()
    private var inMemoryCustom = emptyList<DnsServer>()
    private var remote = emptyList<DnsServer>()

    suspend fun loadDnsList(includeRemote: Boolean = false): List<DnsServer> = mutex.withLock {
        _isLoading.value = true
        try {
            val custom = readCustom()
            remote = emptyList()
            _dnsList.value = merge(custom)
            if (includeRemote) {
                remote = remoteDnsSource.fetchDnsList()
                _dnsList.value = merge(custom)
            }
            _dnsList.value
        } finally {
            _isLoading.value = false
        }
    }

    fun getLocalDnsList(): List<DnsServer> = builtIn

    suspend fun refreshRemoteDnsList(): Boolean = mutex.withLock {
        _isLoading.value = true
        try {
            val servers = remoteDnsSource.fetchDnsList()
            if (servers.isEmpty()) return@withLock false
            val custom = readCustom()
            remote = servers
            _dnsList.value = merge(custom)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        } finally {
            _isLoading.value = false
        }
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
            require(merge(custom).none { it.primaryDns == primaryDns || it.id == server.id }) {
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
        if (customDnsStore == null) inMemoryCustom = custom
        else customDnsStore.saveCustomDnsList(custom)
        _dnsList.value = merge(custom)
    }

    private fun merge(custom: List<DnsServer>) = unique(builtIn + custom + remote)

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
