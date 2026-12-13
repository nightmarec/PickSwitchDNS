package com.example.switchdns.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.switchdns.data.model.DnsServer
import com.example.switchdns.ui.components.addresses

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DnsSourcesDialog(
    customDnsList: List<DnsServer>,
    customDnsError: String?,
    remoteDnsUrl: String,
    remoteDnsCount: Int,
    remoteDnsError: String?,
    saving: Boolean,
    onEdit: () -> Unit,
    onAdd: (String, String, String?, String) -> Unit,
    onRemove: (String) -> Unit,
    onEditRemote: () -> Unit,
    onUpdateRemote: (String) -> Unit,
    onClearRemote: () -> Unit,
    onDismiss: () -> Unit
) {
    var remoteTab by rememberSaveable { mutableStateOf(false) }
    var url by rememberSaveable(remoteDnsUrl) { mutableStateOf(remoteDnsUrl) }
    var name by rememberSaveable { mutableStateOf("") }
    var primary by rememberSaveable { mutableStateOf("") }
    var secondary by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    val ipKeyboard = KeyboardOptions(keyboardType = KeyboardType.Ascii)
    val error = if (remoteTab) remoteDnsError else customDnsError
    // 在宿主窗口读取键盘和系统栏占用的高度，避免弹窗底部按钮被输入法遮住。
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val availableHeight = LocalConfiguration.current.screenHeightDp.dp -
        insets.calculateTopPadding() - insets.calculateBottomPadding()

    AlertDialog(
        modifier = Modifier.heightIn(max = availableHeight.coerceAtLeast(240.dp)),
        onDismissRequest = onDismiss,
        title = { Text("DNS 源管理") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryTabRow(selectedTabIndex = if (remoteTab) 1 else 0) {
                    Tab(
                        selected = !remoteTab, enabled = !saving,
                        onClick = { remoteTab = false }, text = { Text("自定义 DNS") }
                    )
                    Tab(
                        selected = remoteTab, enabled = !saving,
                        onClick = { remoteTab = true }, text = { Text("远程订阅") }
                    )
                }
                if (error != null) {
                    Text(
                        error, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (remoteTab) {
                    RemoteDnsTab(
                        url = url,
                        onUrlChange = {
                            url = it
                            onEditRemote()
                        },
                        count = remoteDnsCount,
                        hasSubscription = remoteDnsUrl.isNotBlank() || remoteDnsCount > 0,
                        hasError = remoteDnsError != null,
                        saving = saving,
                        onClear = onClearRemote
                    )
                } else Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it
                            onEdit()
                        },
                        label = { Text("名称（必填）") },
                        enabled = !saving, singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = primary,
                        onValueChange = {
                            primary = it
                            onEdit()
                        },
                        label = { Text("主 DNS（必填 IPv4）") },
                        keyboardOptions = ipKeyboard,
                        enabled = !saving, singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = secondary,
                        onValueChange = {
                            secondary = it
                            onEdit()
                        },
                        label = { Text("备用 DNS（选填 IPv4）") },
                        keyboardOptions = ipKeyboard,
                        enabled = !saving, singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = description,
                        onValueChange = {
                            description = it
                            onEdit()
                        },
                        label = { Text("备注（选填）") },
                        enabled = !saving, singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    HorizontalDivider()
                    Text("已添加（${customDnsList.size}）", style = MaterialTheme.typography.titleSmall)
                    customDnsList.forEach { server ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(server.name, style = MaterialTheme.typography.titleSmall)
                                Text(server.addresses(), style = MaterialTheme.typography.bodySmall)
                                if (server.description.isNotBlank()) {
                                    Text(server.description, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            IconButton(enabled = !saving, onClick = { onRemove(server.id) }) {
                                Icon(Icons.Default.Delete, "删除 ${server.name}")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (remoteTab) {
                TextButton(enabled = !saving, onClick = { onUpdateRemote(url) }) { Text("更新订阅") }
            } else {
                TextButton(
                    enabled = !saving,
                    onClick = { onAdd(name, primary, secondary.ifBlank { null }, description) }
                ) { Text("添加") }
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text("关闭") }
        }
    )
}

@Composable
private fun RemoteDnsTab(
    url: String,
    onUrlChange: (String) -> Unit,
    count: Int,
    hasSubscription: Boolean,
    hasError: Boolean,
    saving: Boolean,
    onClear: () -> Unit
) {
    Column(
        Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = url,
            onValueChange = onUrlChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("订阅 JSON 地址") },
            placeholder = { Text("https://example.org/dns.json") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            singleLine = true,
            isError = hasError,
            enabled = !saving
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (saving) "正在处理订阅…" else "当前已加载 $count 个远程 DNS",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium
            )
            TextButton(enabled = !saving && hasSubscription, onClick = onClear) { Text("清除订阅") }
        }
        HorizontalDivider()
        Text("JSON 示例", style = MaterialTheme.typography.titleSmall)
        Text("每项只需填写 name 和 primary，其余字段可选。", style = MaterialTheme.typography.bodySmall)
        Text(
            """
            {
              "version": "1",
              "updated": "2026-01-01",
              "servers": [{
                "name": "示例 DNS",
                "primary": "192.0.2.1",
                "secondary": "192.0.2.2",
                "region": "日本",
                "description": "示例"
              }]
            }
            """.trimIndent(),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
internal fun SwitchSetupDialog(recommended: DnsServer?, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Switch 配置指南") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("1. 在 Nintendo Switch 主菜单打开「设置」→「互联网」→「互联网设置」。")
                Text("2. 选择当前连接的 Wi-Fi，打开「更改设置」。")
                Text("3. 将「DNS 设置」改为「手动」，填入主 DNS 和备用 DNS。")
                recommended?.let {
                    Text("推荐使用 ${it.name}\n${it.addresses()}", style = MaterialTheme.typography.titleSmall)
                }
                Text("4. 选择「保存」，再选择「测试连接」。")
                HorizontalDivider()
                Text("更换 DNS 可能改善游戏下载和 eShop 访问速度，不会降低 P2P 联机延迟。")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("知道了") } }
    )
}
