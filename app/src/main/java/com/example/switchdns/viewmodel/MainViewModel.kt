package com.example.switchdns.viewmodel

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.switchdns.data.local.DataStoreCustomDnsManager
import com.example.switchdns.data.local.DataStoreRemoteDnsManager
import com.example.switchdns.data.local.SpeedTestHistoryManager
import com.example.switchdns.data.model.DnsServer
import com.example.switchdns.data.model.NetworkInfo
import com.example.switchdns.data.model.SpeedTestResult
import com.example.switchdns.data.repository.DnsRepository
import com.example.switchdns.data.repository.DnsSources
import com.example.switchdns.domain.speedtest.SpeedTestConfig
import com.example.switchdns.domain.usecase.NetworkDiagnostic
import com.example.switchdns.domain.usecase.SpeedTestProgress
import com.example.switchdns.domain.usecase.SpeedTestUseCase
import com.example.switchdns.util.NetworkUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val dnsRepository = DnsRepository(
        customDnsStore = DataStoreCustomDnsManager(application),
        remoteDnsStore = DataStoreRemoteDnsManager(application)
    )
    private val history = SpeedTestHistoryManager(application)
    private val speedTestUseCase = SpeedTestUseCase()
    private val networkUtils = NetworkUtils(application)

    private val _uiState = MutableStateFlow(UiState(isLoadingDns = true))
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()
    private var speedTestJob: Job? = null

    init {
        loadInitialData()
    }

    private fun loadInitialData() {
        refreshNetworkInfo()
        viewModelScope.launch {
            try {
                dnsRepository.loadDnsList()
                val url = dnsRepository.getRemoteDnsUrl()
                _uiState.update { it.withDnsSources(dnsRepository.sources, url) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(dnsList = dnsRepository.getLocalDnsList(), message = "读取 DNS 源失败，已加载内置 DNS")
                }
            }
            try {
                val results = history.getLastResults().first().map { it.toSpeedTestResult() }
                val time = history.getLastTestTime().first()
                _uiState.update { it.restoreResults(results, time) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { it.copy(message = "读取测速记录失败") }
            } finally {
                _uiState.update { it.copy(isLoadingDns = false) }
            }
        }
    }

    fun refreshNetworkInfo() {
        val network = networkUtils.getNetworkInfo()
        _uiState.update { it.copy(networkInfo = network) }
    }

    fun startSpeedTest() {
        refreshNetworkInfo()
        val previous = _uiState.value.copy(selectedRegion = null)
        if (previous.busy || previous.dnsList.isEmpty() || previous.showCustomDnsDialog) return
        if (!previous.networkInfo.isConnected) {
            _uiState.update { it.copy(message = "网络未连接，请检查网络后重试") }
            return
        }

        speedTestJob = viewModelScope.launch {
            try {
                speedTestUseCase.executeSpeedTest(previous.dnsList).collect { event ->
                    _uiState.update { it.onProgress(event) }
                    if (event is SpeedTestProgress.Completed) {
                        saveResults(event.sortedResults)
                    }
                }
            } catch (e: CancellationException) {
                // 用户停止时保留上次完整记录，不将部分结果写入历史。
                _uiState.update { previous.copy(networkInfo = it.networkInfo, message = null) }
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    previous.copy(networkInfo = it.networkInfo, message = e.message ?: "测速失败")
                }
            }
        }
    }

    private suspend fun saveResults(results: List<SpeedTestResult>) {
        try {
            val time = history.saveResults(results)
            _uiState.update { it.copy(lastTestTime = time, isUpdatingHistory = false) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _uiState.update { it.copy(isUpdatingHistory = false, message = "测速完成，但记录保存失败") }
        }
    }

    fun stopSpeedTest() {
        if (_uiState.value.isTesting) speedTestJob?.cancel()
    }

    fun selectRegion(region: String?) {
        _uiState.update { state ->
            if (state.isTesting) state
            else state.copy(selectedRegion = region?.takeIf { it in state.availableRegions })
        }
    }

    fun clearHistory() {
        if (_uiState.value.busy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isUpdatingHistory = true) }
            try {
                history.clearHistory()
                _uiState.update { it.restoreResults(emptyList(), null) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { it.copy(message = "清空记录失败，请重试") }
            } finally {
                _uiState.update { it.copy(isUpdatingHistory = false) }
            }
        }
    }

    fun showCustomDnsDialog(show: Boolean) {
        if (_uiState.value.busy) return
        _uiState.update {
            it.copy(showCustomDnsDialog = show, customDnsError = null, remoteDnsError = null)
        }
    }

    fun clearCustomDnsError() {
        _uiState.update { it.copy(customDnsError = null) }
    }

    fun addCustomDns(name: String, primaryDns: String, secondaryDns: String?, description: String) {
        if (_uiState.value.busy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingDns = true, customDnsError = null) }
            val result = dnsRepository.addCustomDns(
                name, primaryDns.trim(), secondaryDns?.trim()?.ifBlank { null }, description.trim()
            )
            result.onSuccess { server ->
                _uiState.update {
                    it.withDnsSources(dnsRepository.sources).copy(
                        isLoadingDns = false,
                        showCustomDnsDialog = false,
                        message = "已添加 ${server.name}"
                    )
                }
            }.onFailure { error ->
                val reason = (error as? IllegalArgumentException)?.message ?: "保存失败，请重试"
                _uiState.update { it.copy(isLoadingDns = false, customDnsError = reason) }
            }
        }
    }

    fun removeCustomDns(id: String) {
        if (_uiState.value.busy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingDns = true, customDnsError = null) }
            val removed = dnsRepository.removeCustomDns(id)
            _uiState.update {
                if (removed) it.withDnsSources(dnsRepository.sources).copy(isLoadingDns = false)
                else it.copy(isLoadingDns = false, customDnsError = "删除失败，请重试")
            }
        }
    }

    fun refreshRemoteDnsList() {
        updateRemoteDns(_uiState.value.remoteDnsUrl.ifBlank { SpeedTestConfig.REMOTE_DNS_LIST_URL })
    }

    fun updateRemoteDns(url: String) = changeRemoteDns(url.trim()) {
        val count = dnsRepository.refreshRemoteDnsList(url).getOrThrow()
        "已更新订阅，加载 $count 个远程 DNS"
    }

    fun clearRemoteDns() = changeRemoteDns("") {
        dnsRepository.clearRemoteDns()
        "已清除远程订阅"
    }

    fun clearRemoteDnsError() {
        _uiState.update { it.copy(remoteDnsError = null) }
    }

    private fun changeRemoteDns(url: String, action: suspend () -> String) {
        if (_uiState.value.busy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingDns = true, remoteDnsError = null) }
            try {
                val message = action()
                _uiState.update {
                    it.withDnsSources(dnsRepository.sources, url).copy(
                        isLoadingDns = false, showCustomDnsDialog = false, message = message
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = when {
                    e is IllegalArgumentException -> e.message ?: "订阅地址或内容无效"
                    e.message?.startsWith("HTTP ") == true -> "订阅请求失败（${e.message}）"
                    else -> "订阅操作失败，请检查网络或地址后重试"
                }
                _uiState.update {
                    if (it.showCustomDnsDialog) it.copy(isLoadingDns = false, remoteDnsError = reason)
                    else it.copy(isLoadingDns = false, message = reason)
                }
            }
        }
    }

    fun copyDnsToClipboard(dnsServer: DnsServer) {
        val clipboard = getApplication<Application>()
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = buildString {
            append("主 DNS：${dnsServer.primaryDns}")
            dnsServer.secondaryDns?.let { append("\n备用 DNS：$it") }
        }
        clipboard.setPrimaryClip(ClipData.newPlainText("DNS", text))
        _uiState.update { it.copy(message = "已复制到剪贴板") }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }
}

data class RankedSpeedTestResult(val rank: Int, val result: SpeedTestResult)

private val regionOrder = listOf("韩国", "台湾", "香港", "日本", "国内", "国际", "自定义", "远程")

data class UiState(
    val networkInfo: NetworkInfo = NetworkInfo.DISCONNECTED,
    val dnsList: List<DnsServer> = emptyList(),
    val testResults: List<SpeedTestResult> = emptyList(),
    val bestResult: SpeedTestResult? = null,
    val lastTestTime: Long? = null,
    val currentTestingDns: DnsServer? = null,
    val progress: Float = 0f,
    val statusMessage: String = "",
    val uniqueIpCount: Int = 0,
    val networkDiagnostic: NetworkDiagnostic = NetworkDiagnostic.Normal,
    val isTesting: Boolean = false,
    val isLoadingDns: Boolean = false,
    val isUpdatingHistory: Boolean = false,
    val showCustomDnsDialog: Boolean = false,
    val customDnsError: String? = null,
    val message: String? = null,
    val selectedRegion: String? = null,
    val customDnsList: List<DnsServer> = emptyList(),
    val remoteDnsList: List<DnsServer> = emptyList(),
    val remoteDnsUrl: String = "",
    val remoteDnsError: String? = null
) {
    val busy: Boolean get() = isTesting || isLoadingDns || isUpdatingHistory
    val successCount: Int get() = testResults.count { it.isSuccess }
    val hasResults: Boolean get() = testResults.isNotEmpty()
    val remoteDnsCount: Int get() = remoteDnsList.size

    val availableRegions: List<String>
        get() {
            val regions = testResults.map { it.dnsServer.region.trim() }.filter { it.isNotEmpty() }.toSet()
            return regionOrder.filter { it in regions } + regions.filterNot { it in regionOrder }
        }

    val filteredRankedResults: List<RankedSpeedTestResult>
        get() = testResults.mapIndexedNotNull { index, result ->
            if (selectedRegion == null || result.dnsServer.region.trim() == selectedRegion) {
                RankedSpeedTestResult(index + 1, result)
            } else null
        }

    internal fun withDnsSources(sources: DnsSources, url: String = remoteDnsUrl) = copy(
        dnsList = sources.dnsList,
        customDnsList = sources.customDnsList,
        remoteDnsList = sources.remoteDnsList,
        remoteDnsUrl = url
    )

    internal fun restoreResults(results: List<SpeedTestResult>, time: Long?) = copy(
        testResults = results,
        selectedRegion = selectedRegion?.takeIf { region ->
            results.any { it.dnsServer.region.trim() == region }
        },
        // 与测速排序保持一致，旧记录只有 MB/s 时换算为字节/秒。
        bestResult = results.filter { it.isSuccess }.maxWithOrNull(
            compareBy<SpeedTestResult> {
                if (it.downloadSpeedBps > 0) it.downloadSpeedBps
                else (it.downloadSpeedMbps * 1024 * 1024).toLong()
            }.thenByDescending { it.latencyMs }
        ),
        lastTestTime = time?.takeIf { results.isNotEmpty() },
        uniqueIpCount = results.mapNotNull { it.resolvedIp }.distinct().size,
        networkDiagnostic = NetworkDiagnostic.Normal,
        progress = if (results.isEmpty()) 0f else 1f,
        statusMessage = "",
        currentTestingDns = null
    )

    internal fun onProgress(event: SpeedTestProgress): UiState = when (event) {
        is SpeedTestProgress.Started -> restoreResults(emptyList(), null).copy(
            isTesting = true,
            statusMessage = "正在并发解析 DNS (0/${event.totalDns})…",
            message = null
        )
        is SpeedTestProgress.ResolvingDns -> copy(
            progress = event.progress,
            statusMessage = "正在并发解析 DNS (${event.resolvedCount}/${event.totalDns})…"
        )
        is SpeedTestProgress.DnsResolved -> copy(
            progress = 0.25f,
            uniqueIpCount = event.uniqueIpCount,
            networkDiagnostic = event.diagnostic,
            statusMessage = if (event.uniqueIpCount > 0) {
                "去重后共 ${event.uniqueIpCount} 个 CDN 节点，开始下载测速…"
            } else "所有 DNS 解析失败"
        )
        is SpeedTestProgress.TestingIp -> {
            val server = event.linkedDnsServers.firstOrNull()
            val name = server?.name.orEmpty() + if (event.linkedDnsServers.size > 1) " 等" else ""
            copy(
                progress = event.progress,
                currentTestingDns = server,
                testResults = event.completedResults,
                statusMessage = "正在测速 (${event.currentIpIndex}/${event.totalUniqueIps})：" +
                    event.ip + if (name.isBlank()) "" else "（$name）"
            )
        }
        is SpeedTestProgress.IpCompleted -> copy(
            progress = event.progress,
            currentTestingDns = null,
            testResults = event.completedResults,
            statusMessage = "已完成 ${event.currentIpIndex}/${event.totalUniqueIps} 个 CDN 节点测速"
        )
        is SpeedTestProgress.Completed -> copy(
            isTesting = false,
            isUpdatingHistory = true,
            progress = 1f,
            statusMessage = "测速完成",
            currentTestingDns = null,
            uniqueIpCount = event.uniqueIpCount,
            networkDiagnostic = event.diagnostic,
            testResults = event.sortedResults,
            bestResult = event.bestResult
        )
    }
}
