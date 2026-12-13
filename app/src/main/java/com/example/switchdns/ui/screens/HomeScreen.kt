package com.example.switchdns.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.switchdns.data.model.NetworkType
import com.example.switchdns.data.model.SpeedTestResult
import com.example.switchdns.domain.usecase.NetworkDiagnostic
import com.example.switchdns.ui.components.DnsResultItem
import com.example.switchdns.ui.components.GameDomainNote
import com.example.switchdns.ui.components.NetworkInfoCard
import com.example.switchdns.ui.components.NetworkWarning
import com.example.switchdns.ui.components.SpeedTestProgress
import com.example.switchdns.ui.components.addresses
import com.example.switchdns.viewmodel.MainViewModel
import com.example.switchdns.viewmodel.UiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(viewModel: MainViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    var showGuide by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    if (state.showCustomDnsDialog) {
        DnsSourcesDialog(
            customDnsList = state.customDnsList,
            customDnsError = state.customDnsError,
            remoteDnsUrl = state.remoteDnsUrl,
            remoteDnsCount = state.remoteDnsCount,
            remoteDnsError = state.remoteDnsError,
            saving = state.isLoadingDns,
            onEdit = viewModel::clearCustomDnsError,
            onAdd = viewModel::addCustomDns,
            onRemove = viewModel::removeCustomDns,
            onEditRemote = viewModel::clearRemoteDnsError,
            onUpdateRemote = viewModel::updateRemoteDns,
            onClearRemote = viewModel::clearRemoteDns,
            onDismiss = { viewModel.showCustomDnsDialog(false) }
        )
    }
    if (showGuide) {
        SwitchSetupDialog(state.bestResult?.dnsServer, onDismiss = { showGuide = false })
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Switch DNS 测速", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    IconButton(onClick = viewModel::refreshNetworkInfo) {
                        Icon(Icons.Default.Refresh, "刷新网络")
                    }
                    IconButton(enabled = !state.busy, onClick = { viewModel.showCustomDnsDialog(true) }) {
                        Icon(Icons.Default.Dns, "DNS 源管理")
                    }
                    IconButton(onClick = { showGuide = true }) {
                        Icon(Icons.AutoMirrored.Filled.HelpOutline, "配置指南")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { NetworkInfoCard(state.networkInfo) }
            if (state.networkInfo.type == NetworkType.CELLULAR) {
                item {
                    NetworkWarning(
                        "当前使用移动网络",
                        "测速会消耗流量。请先连接与 Nintendo Switch 相同的 Wi-Fi，再开始测速。"
                    )
                }
            }
            item {
                Button(
                    onClick = if (state.isTesting) viewModel::stopSpeedTest else viewModel::startSpeedTest,
                    enabled = state.isTesting || (!state.busy && state.dnsList.isNotEmpty()),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.isTesting) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(if (state.isTesting) Icons.Default.Stop else Icons.Default.PlayArrow, null)
                    Text(
                        if (state.isTesting) "停止测速" else "开始测速",
                        Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
            if (state.isTesting) {
                item {
                    SpeedTestProgress(
                        progress = state.progress,
                        currentDns = state.currentTestingDns,
                        isTesting = state.isTesting,
                        statusMessage = state.statusMessage
                    )
                }
            }
            if (state.networkDiagnostic != NetworkDiagnostic.Normal) {
                item { DiagnosticBanner(state.networkDiagnostic) }
            }
            val best = state.bestResult
            if (best != null && !state.isTesting) {
                item {
                    RecommendedDnsCard(
                        best,
                        onCopy = { viewModel.copyDnsToClipboard(best.dnsServer) },
                        onGuide = { showGuide = true }
                    )
                }
            }
            if (state.hasResults) {
                item { ResultsHeader(state, viewModel::clearHistory) }
                if (state.isTesting) {
                    items(state.testResults, key = { it.dnsServer.id }) { result ->
                        DnsResultItem(result, rank = null, onCopyClick = {
                            viewModel.copyDnsToClipboard(result.dnsServer)
                        })
                    }
                } else {
                    val regions = state.availableRegions
                    if (regions.size >= 2) {
                        item { RegionFilters(regions, state.selectedRegion, viewModel::selectRegion) }
                    }
                    items(state.filteredRankedResults, key = { it.result.dnsServer.id }) { (rank, result) ->
                        DnsResultItem(result, rank, onCopyClick = {
                            viewModel.copyDnsToClipboard(result.dnsServer)
                        })
                    }
                }
            } else if (!state.isTesting) {
                item { ReadySummary(state) }
            }
        }
    }
}

@Composable
private fun RegionFilters(regions: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text("全部") })
        }
        items(regions, key = { it }) { region ->
            FilterChip(
                selected = selected == region,
                onClick = { onSelect(region) },
                label = { Text(region) }
            )
        }
    }
}

@Composable
private fun DiagnosticBanner(diagnostic: NetworkDiagnostic) {
    when (diagnostic) {
        is NetworkDiagnostic.FakeIpDetected -> NetworkWarning(
            "检测到疑似代理或 VPN 的 Fake-IP",
            "解析返回 ${diagnostic.sampleIps.take(2).joinToString("、")}。" +
                "代理常使用 198.18.x.x 等虚拟地址，测速结果可能失真。请关闭 VPN 或代理后重测。"
        )
        is NetworkDiagnostic.AllSameIpDetected -> NetworkWarning(
            "所有成功解析的 DNS 都指向同一 IP",
            "${diagnostic.dnsCount} 个 DNS 均返回 ${diagnostic.sharedIp}，可能存在透明代理或运营商 DNS 劫持。请检查网络后重测。"
        )
        NetworkDiagnostic.AllDnsFailed -> NetworkWarning(
            "所有 DNS 解析失败",
            "请检查 Wi-Fi 是否可以上网，以及路由器或防火墙是否拦截了 DNS 请求。",
            isError = true
        )
        NetworkDiagnostic.Normal -> Unit
    }
}

@Composable
private fun RecommendedDnsCard(result: SpeedTestResult, onCopy: () -> Unit, onGuide: () -> Unit) {
    val server = result.dnsServer
    val type = MaterialTheme.typography
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (server.region.isBlank()) "推荐 DNS" else "推荐 DNS · ${server.region}",
                style = type.labelLarge
            )
            Text(server.name, style = type.titleLarge)
            Text(result.formattedSpeed, style = type.headlineMedium)
            Text(server.addresses(), style = type.bodyLarge)
            result.resolvedIp?.let { Text("CDN  $it", style = type.bodyMedium) }
            GameDomainNote(result)
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(onClick = onCopy, contentPadding = PaddingValues(horizontal = 16.dp)) {
                    Text("复制 DNS")
                }
                TextButton(onClick = onGuide) {
                    Text("如何配置到 Switch", color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }
    }
}

@Composable
private fun ResultsHeader(state: UiState, onClear: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("测速结果", style = MaterialTheme.typography.titleMedium)
            Text(
                buildString {
                    append("成功 ${state.successCount}/${state.testResults.size}")
                    if (state.uniqueIpCount > 0) append(" · ${state.uniqueIpCount} 个 CDN 节点")
                },
                style = MaterialTheme.typography.bodyMedium
            )
            state.lastTestTime?.let { time ->
                val date = remember(time) {
                    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(time))
                }
                Text(
                    "上次测速  $date", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (!state.isTesting) {
            TextButton(onClick = onClear, enabled = !state.busy) { Text("清空记录") }
        }
    }
}

@Composable
private fun ReadySummary(state: UiState) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            if (state.isLoadingDns) "正在加载 DNS…"
            else buildString {
                val custom = state.customDnsList.size
                val remote = state.remoteDnsCount
                append("已准备 ${state.dnsList.size} 个 DNS\n")
                append("内置 ${state.dnsList.size - custom - remote} · 自定义 $custom")
                if (remote > 0) append(" · 远程 $remote")
            },
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Text(
            "点击「开始测速」，比较 Switch 游戏下载速度",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
