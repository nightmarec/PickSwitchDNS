package com.example.switchdns.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.switchdns.data.model.DnsServer
import com.example.switchdns.data.model.SpeedTestResult
import com.example.switchdns.data.model.TestStatus

@Composable
fun DnsResultItem(
    result: SpeedTestResult,
    rank: Int?,
    onCopyClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val server = result.dnsServer
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.surface)
    ) {
        Column(Modifier.padding(start = 16.dp, end = 12.dp, bottom = 14.dp, top = 4.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (rank != null) {
                    Text(
                        "#$rank", style = type.labelLarge,
                        color = if (result.isSuccess) colors.primary else colors.onSurfaceVariant
                    )
                }
                Text(
                    server.name, Modifier.weight(1f), style = type.titleMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                if (server.region.isNotBlank()) DetailBadge(server.region)
                IconButton(onClick = onCopyClick) {
                    Icon(
                        Icons.Default.ContentCopy, "复制 ${server.name} DNS",
                        modifier = Modifier.size(20.dp), tint = colors.onSurfaceVariant
                    )
                }
            }
            Text(server.addresses(), style = type.bodyMedium)
            result.resolvedIp?.let { ip ->
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("CDN  $ip", style = type.bodySmall, color = colors.onSurfaceVariant)
                    if (result.reusedSpeedFromIp) DetailBadge("复用同节点测速")
                }
            }
            GameDomainNote(result)
            val metrics = Modifier.padding(top = 8.dp)
            when (result.status) {
                TestStatus.SUCCESS -> {
                    Row(
                        modifier = metrics.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(result.formattedSpeed, style = type.titleMedium, fontWeight = FontWeight.Bold)
                        val ttfb = if (result.ttfbMs > 0) " · 首包 ${result.ttfbMs}ms" else ""
                        Text(
                            "DNS ${result.latencyMs}ms$ttfb",
                            style = type.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
                TestStatus.FAILED, TestStatus.TIMEOUT -> {
                    val status = if (result.status == TestStatus.TIMEOUT) "超时" else "失败"
                    val reason = result.errorMessage?.takeIf { it.isNotBlank() }
                    Text(
                        if (reason == null) status else "$status · $reason",
                        modifier = metrics, style = type.bodyMedium, color = colors.error,
                        maxLines = 3, overflow = TextOverflow.Ellipsis
                    )
                }
                TestStatus.TESTING -> Text("测速中…", metrics, style = type.bodyMedium)
                TestStatus.PENDING -> Text("等待测速", metrics, style = type.bodyMedium)
            }
        }
    }
}

@Composable
internal fun GameDomainNote(result: SpeedTestResult) {
    val ip = result.gameDownloadIp?.takeIf { it.isNotBlank() } ?: return
    val label = when (result.isGameDomainConsistent) {
        true -> "游戏服同节点"
        false -> "游戏服节点 $ip（不同网段）"
        null -> "游戏服节点 $ip"
    }
    DetailBadge(label)
}

internal fun DnsServer.addresses(): String = buildString {
    append("主 DNS  $primaryDns")
    secondaryDns?.takeIf { it.isNotBlank() }?.let { append("\n备用 DNS  $it") }
}

@Composable
private fun DetailBadge(label: String) {
    Text(
        label,
        modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
