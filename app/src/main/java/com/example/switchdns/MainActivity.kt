package com.example.switchdns

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import com.example.switchdns.ui.screens.HomeScreen
import com.example.switchdns.ui.theme.Primary
import com.example.switchdns.ui.theme.SwitchDNSTheme

/**
 * Switch DNS 测速应用主入口
 *
 * 功能：通过 HTTP 下载测速，找出最适合下载 Switch 游戏的 DNS
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Primary.toArgb()))

        setContent {
            SwitchDNSTheme {
                Surface(
                    modifier = Modifier.fillMaxSize()
                ) {
                    HomeScreen()
                }
            }
        }
    }
}
