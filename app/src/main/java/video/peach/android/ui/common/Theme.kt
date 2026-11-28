package video.peach.android.ui.common

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

object PeachColors {
    val Success = Color(0xFF2E9E6B)
    val Warning = Color(0xFFE08A3C)
    val StarGold = Color(0xFFF5B400)
}

private val Light = lightColorScheme(
    primary = Color(0xFFD94B6A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDCE3),
    onPrimaryContainer = Color(0xFF400014),
    secondary = Color(0xFF6B565D),
    secondaryContainer = Color(0xFFF6E4E8),
    onSecondaryContainer = Color(0xFF28161C),
    tertiary = Color(0xFFE08A3C),
    background = Color(0xFFFCFAFA),
    surface = Color(0xFFFCFAFA),
    surfaceVariant = Color(0xFFF3ECEE),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8F3F4),
    surfaceContainer = Color(0xFFF4EDEF),
    surfaceContainerHigh = Color(0xFFEEE6E8),
    surfaceContainerHighest = Color(0xFFE8DFE2),
    outline = Color(0xFF918588),
    outlineVariant = Color(0xFFE6DCDE),
    onBackground = Color(0xFF1B1718),
    onSurface = Color(0xFF1B1718),
    onSurfaceVariant = Color(0xFF665C5F)
)

private val Dark = darkColorScheme(
    primary = Color(0xFFFF8DA4),
    onPrimary = Color(0xFF560A21),
    primaryContainer = Color(0xFF7B1F3B),
    onPrimaryContainer = Color(0xFFFFD9E1),
    secondary = Color(0xFFE0BFC6),
    secondaryContainer = Color(0xFF2D2528),
    onSecondaryContainer = Color(0xFFF5E6E9),
    tertiary = Color(0xFFF3B36C),
    background = Color(0xFF0E0D0F),
    surface = Color(0xFF141316),
    surfaceVariant = Color(0xFF232026),
    surfaceContainerLowest = Color(0xFF0B0A0C),
    surfaceContainerLow = Color(0xFF17151A),
    surfaceContainer = Color(0xFF1C191F),
    surfaceContainerHigh = Color(0xFF252129),
    surfaceContainerHighest = Color(0xFF2F2A34),
    outline = Color(0xFF7A7075),
    outlineVariant = Color(0xFF342F38),
    onBackground = Color(0xFFF4EFF0),
    onSurface = Color(0xFFF4EFF0),
    onSurfaceVariant = Color(0xFFB5AAB0)
)

private val PeachTypography = Typography(
    headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
    headlineSmall = TextStyle(fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun PeachTheme(mode: String, content: @Composable () -> Unit) {
    val dark = mode == "dark" || (mode == "system" && isSystemInDarkTheme())
    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.let { activity ->
            WindowCompat.getInsetsController(activity.window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        typography = PeachTypography,
        content = content
    )
}
