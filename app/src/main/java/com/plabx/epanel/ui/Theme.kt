package com.plabx.epanel.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.plabx.epanel.data.Health

@Composable
fun EPanelTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme(primary = Color(0xFF4FC3F7))
        else -> lightColorScheme(primary = Color(0xFF0277BD))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

/** Fixed status colours, the same in light and dark mode so green always means fine. */
fun Health.color(): Color = when (this) {
    Health.OK -> Color(0xFF2E9E4F)
    Health.WARN -> Color(0xFFD99A00)
    Health.BAD -> Color(0xFFD0352E)
    Health.IDLE -> Color(0xFF8A8F98)
}
