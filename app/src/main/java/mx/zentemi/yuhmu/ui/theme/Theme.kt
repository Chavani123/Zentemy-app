package mx.zentemi.yuhmu.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

private val LocalDarkTheme = staticCompositionLocalOf { false }

/** Identidad visual Yuhmu: paleta morada del Project Charter (RF-10) + acentos de maíz. */
object Brand {
    // Paleta oficial del Charter
    val purple = Color(0xFF6B2E83)
    val purpleMid = Color(0xFF9B4DCA)
    val purpleLight = Color(0xFFBA7CFF)
    val onAccentSoft = Color(0xFFEDE0F9)

    // Bordes inferiores de los botones 3D
    val purpleDark = Color(0xFF4B1F5E)
    val purpleMidDark = Color(0xFF7A38A8)

    // Acentos
    val gold = Color(0xFFFFC83D)
    val goldDark = Color(0xFFD9A000)
    val orange = Color(0xFFFF9600)
    val green = Color(0xFF58CC02)
    val greenDark = Color(0xFF46A302)
    val red = Color(0xFFFF4B4B)
    val redDark = Color(0xFFD33131)
    val leaf = Color(0xFF58A83A)
    val leafDark = Color(0xFF3F8A2B)
    val pink = Color(0xFFFF8FB1)

    // Neutros
    private val lightInk = Color(0xFF3B2347)
    private val lightBackground = Color(0xFFFCFAFF)
    private val darkInk = Color(0xFFF5EBFC)
    private val darkBackground = Color(0xFF17121E)
    private val darkSurface = Color(0xFF251D30)
    private val lightGradient = Brush.verticalGradient(listOf(Color(0xFFF1E6FF), Color(0xFFFFF3E8), Color(0xFFE9F8FF)))
    private val darkGradient = Brush.verticalGradient(listOf(Color(0xFF251B34), darkBackground, Color(0xFF17242B)))

    val isDark: Boolean @Composable @ReadOnlyComposable get() = LocalDarkTheme.current
    val ink: Color @Composable @ReadOnlyComposable get() = if (isDark) darkInk else lightInk
    val bg: Color @Composable @ReadOnlyComposable get() = if (isDark) darkBackground else lightBackground
    val surface: Color @Composable @ReadOnlyComposable get() = if (isDark) darkSurface else Color.White
    val gray: Color @Composable @ReadOnlyComposable get() = if (isDark) Color(0xFFBEB0C7) else Color(0xFF6C6474)
    val grayLight: Color @Composable @ReadOnlyComposable get() = if (isDark) Color(0xFF3B3046) else Color(0xFFE5DEEC)
    val grayEdge: Color @Composable @ReadOnlyComposable get() = if (isDark) Color(0xFF594A65) else Color(0xFFC9C0D3)
    val lavender: Color @Composable @ReadOnlyComposable get() = if (isDark) Color(0xFF433352) else onAccentSoft
    val mist: Color @Composable @ReadOnlyComposable get() = if (isDark) Color(0xFF2C2238) else Color(0xFFF7F2FF)
    val purpleText: Color @Composable @ReadOnlyComposable get() = if (isDark) Color(0xFFE0BAFF) else purple
    val accentText: Color @Composable @ReadOnlyComposable get() = if (isDark) Color(0xFFD6A6F6) else purpleMid
    val successText: Color @Composable @ReadOnlyComposable get() = if (isDark) Color(0xFFA8E57D) else Color(0xFF327500)
    val dangerText: Color @Composable @ReadOnlyComposable get() = if (isDark) Color(0xFFFFABAF) else redDark
    val greenLight: Color @Composable @ReadOnlyComposable get() = if (isDark) Color(0xFF223C26) else Color(0xFFD7FFB8)
    val redLight: Color @Composable @ReadOnlyComposable get() = if (isDark) Color(0xFF46252D) else Color(0xFFFFDFE0)
    val bgBrush: Brush @Composable @ReadOnlyComposable get() = if (isDark) darkGradient else lightGradient

    val sky = Color(0xFF29B6F6)
    val teal = Color(0xFF1FA89A)
}

@Composable
fun YuhmuTheme(dark: Boolean = false, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDarkTheme provides dark) {
        val scheme = if (dark) darkColorScheme(
            primary = Brand.purpleText,
            onPrimary = Brand.purpleDark,
            primaryContainer = Brand.lavender,
            onPrimaryContainer = Brand.ink,
            secondary = Brand.accentText,
            tertiary = Brand.gold,
            background = Brand.bg,
            onBackground = Brand.ink,
            surface = Brand.surface,
            surfaceContainerHigh = Brand.mist,
            onSurface = Brand.ink,
            onSurfaceVariant = Brand.gray,
            outline = Brand.grayEdge
        ) else lightColorScheme(
            primary = Brand.purple,
            onPrimary = Color.White,
            primaryContainer = Brand.lavender,
            secondary = Brand.purpleMid,
            tertiary = Brand.gold,
            background = Brand.bg,
            onBackground = Brand.ink,
            surface = Brand.surface,
            onSurface = Brand.ink,
            outline = Brand.grayLight
        )
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
