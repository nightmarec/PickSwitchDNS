package com.example.switchdns.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.switchdns.data.model.DnsServer
import com.example.switchdns.ui.components.addresses

@Composable
internal fun CustomDnsDialog(
    servers: List<DnsServer>,
    error: String?,
    saving: Boolean,
    onEdit: () -> Unit,
    onAdd: (String, String, String?, String) -> Unit,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var primary by rememberSaveable { mutableStateOf("") }
    var secondary by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    val ipKeyboard = KeyboardOptions(keyboardType = KeyboardType.Ascii)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("自定义 DNS") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (error != null) {
                    Text(
                        error, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Column(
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
                    Text("已添加（${servers.size}）", style = MaterialTheme.typography.titleSmall)
                    servers.forEach { server ->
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
            TextButton(
                enabled = !saving,
                onClick = { onAdd(name, primary, secondary.ifBlank { null }, description) }
            ) { Text("添加") }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text("关闭") }
        }
    )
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
