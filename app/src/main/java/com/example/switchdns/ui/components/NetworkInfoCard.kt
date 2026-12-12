package com.example.switchdns.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.SignalWifi4Bar
import androidx.compose.material.icons.filled.SignalWifiOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.switchdns.data.model.NetworkInfo
import com.example.switchdns.data.model.NetworkType
import com.example.switchdns.ui.theme.WarningContainer

private val AmberText = Color(0xFF784500)

@Composable
fun NetworkInfoCard(networkInfo: NetworkInfo, modifier: Modifier = Modifier) {
    val cellular = networkInfo.type == NetworkType.CELLULAR
    val accent = when {
        !networkInfo.isConnected -> MaterialTheme.colorScheme.error
        cellular -> AmberText
        else -> Color(0xFF196745)
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                when (networkInfo.type) {
                    NetworkType.WIFI -> Icons.Default.SignalWifi4Bar
                    NetworkType.CELLULAR -> Icons.Default.SignalCellularAlt
                    NetworkType.ETHERNET -> Icons.Default.Lan
                    NetworkType.NONE -> Icons.Default.SignalWifiOff
                },
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = accent
            )
            Column(Modifier.weight(1f)) {
                Text(networkInfo.displayName, style = MaterialTheme.typography.titleMedium)
                if (networkInfo.type == NetworkType.WIFI && networkInfo.ipAddress != null) {
                    Text(
                        "本机 IP  ${networkInfo.ipAddress}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                when {
                    !networkInfo.isConnected -> "未连接"
                    cellular -> "使用移动数据"
                    else -> "已连接"
                },
                style = MaterialTheme.typography.labelLarge,
                color = accent
            )
        }
    }
}

@Composable
internal fun NetworkWarning(title: String, advice: String, isError: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isError) colors.errorContainer else WarningContainer,
            contentColor = if (isError) colors.onErrorContainer else AmberText
        )
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(advice, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
