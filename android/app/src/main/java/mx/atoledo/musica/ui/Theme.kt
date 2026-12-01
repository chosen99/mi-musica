package mx.atoledo.musica.ui

import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import mx.atoledo.musica.data.AppTheme

private val Bg = Color(0xFF0F0F12)
private val OnBg = Color(0xFFECECF1)

/** El tema original de la app (naranja), con sus valores exactos. */
private val OrangeScheme = darkColorScheme(
    primary = Color(0xFFFF8A3D),
    onPrimary = Color(0xFF1E1006),
    primaryContainer = Color(0xFF5A2E10),
    onPrimaryContainer = Color(0xFFFFDCC6),
    secondary = Color(0xFFFFB37A),
    onSecondary = Color(0xFF1E1006),
    tertiary = Color(0xFF8E2DE2),
    background = Bg,
    onBackground = OnBg,
    surface = Bg,
    onSurface = OnBg,
    surfaceVariant = Color(0xFF26262E),
    onSurfaceVariant = Color(0xFFAEAEBA),
    surfaceContainerLowest = Color(0xFF0B0B0E),
    surfaceContainerLow = Color(0xFF151519),
    surfaceContainer = Color(0xFF19191E),
    surfaceContainerHigh = Color(0xFF212128),
    surfaceContainerHighest = Color(0xFF2A2A32),
    secondaryContainer = Color(0xFF3A2A20),
    onSecondaryContainer = Color(0xFFFFDCC6),
)

/** Deriva un esquema oscuro completo a partir de dos colores de acento. */
private fun schemeFrom(accent: Color, accent2: Color): ColorScheme {
    val ink = lerp(accent, Color.Black, 0.88f)
    val light = lerp(accent, Color.White, 0.8f)
    return OrangeScheme.copy(
        primary = accent,
        onPrimary = ink,
        primaryContainer = lerp(accent, Color.Black, 0.65f),
        onPrimaryContainer = light,
        secondary = lerp(accent, Color.White, 0.3f),
        onSecondary = ink,
        tertiary = accent2,
        secondaryContainer = lerp(accent, Bg, 0.8f),
        onSecondaryContainer = light,
    )
}

/** Fondo negro puro para pantallas AMOLED: ahorra batería y da más contraste. */
private fun ColorScheme.pureBlack() = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0A0A0C),
    surfaceContainer = Color(0xFF111114),
    surfaceContainerHigh = Color(0xFF19191D),
    surfaceContainerHighest = Color(0xFF222227),
)

val dynamicColorAvailable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
fun MusicaTheme(theme: AppTheme, pureBlack: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val scheme = remember(theme, pureBlack) {
        val base = when {
            theme == AppTheme.DYNAMIC && dynamicColorAvailable -> dynamicDarkColorScheme(context)
            theme == AppTheme.NARANJA || theme == AppTheme.DYNAMIC -> OrangeScheme
            else -> schemeFrom(theme.accent, theme.accent2)
        }
        if (pureBlack) base.pureBlack() else base
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
