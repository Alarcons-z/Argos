package com.argos.client

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

class MainActivity : ComponentActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        enableEdgeToEdge()
        setContent {
            var theme by remember { mutableStateOf(Cfg.theme) }
            ArgosTheme(theme) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Root(onTheme = { Cfg.theme = it; theme = it })
                }
            }
        }
    }
}

@Composable
fun ArgosTheme(theme: String, content: @Composable () -> Unit) {
    val dark = when (theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val scheme = if (dark) darkColorScheme(
        primary = Color(0xFF0A84FF), background = Color.Black, surface = Color(0xFF1C1C1E),
        onBackground = Color.White, onSurface = Color.White,
        surfaceVariant = Color(0xFF2C2C2E), onSurfaceVariant = Color(0xFF8E8E93), error = Color(0xFFFF453A)
    ) else lightColorScheme(
        primary = Color(0xFF007AFF), background = Color.White, surface = Color.White,
        onBackground = Color.Black, onSurface = Color.Black,
        surfaceVariant = Color(0xFFF2F2F7), onSurfaceVariant = Color(0xFF8E8E93), error = Color(0xFFFF3B30)
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun Root(onTheme: (String) -> Unit) {
    var paired by remember { mutableStateOf(Cfg.token.isNotEmpty()) }
    if (!paired) PairScreen { paired = true }
    else Home(onUnpair = { Cfg.token = ""; paired = false }, onTheme = onTheme)
}
