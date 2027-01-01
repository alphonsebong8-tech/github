package app.podcasts.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val white = Color(0xFFFFFFFF)
private val black = Color(0xFF000000)

/** Fond blanc ou noir, gris neutres. La seule couleur est celle que l'utilisateur a choisie pour son téléphone. */
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val phone = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme(primary = Color(0xFF8AB4F8), onPrimary = black)
        else -> lightColorScheme(primary = Color(0xFF1A5FB4), onPrimary = white)
    }
    val colors = if (dark) phone.copy(
        background = black, surface = black, onBackground = Color(0xFFF2F2F2), onSurface = Color(0xFFF2F2F2),
        onSurfaceVariant = Color(0xFFA0A0A5), surfaceVariant = Color(0xFF2A2A2D),
        surfaceContainerLowest = black, surfaceContainerLow = Color(0xFF141416), surfaceContainer = Color(0xFF1B1B1D),
        surfaceContainerHigh = Color(0xFF232326), surfaceContainerHighest = Color(0xFF2E2E31),
        outline = Color(0xFF77777C), outlineVariant = Color(0xFF343437),
    ) else phone.copy(
        background = white, surface = white, onBackground = Color(0xFF111111), onSurface = Color(0xFF111111),
        onSurfaceVariant = Color(0xFF63636A), surfaceVariant = Color(0xFFE9E9EB),
        surfaceContainerLowest = white, surfaceContainerLow = Color(0xFFF7F7F8), surfaceContainer = Color(0xFFF2F2F4),
        surfaceContainerHigh = Color(0xFFF4F4F5), surfaceContainerHighest = Color(0xFFE4E4E7),
        outline = Color(0xFF85858B), outlineVariant = Color(0xFFDADADD),
    )
    MaterialTheme(colorScheme = colors, typography = type, content = content)
}

/** FontFamily.Default : la police réglée dans le téléphone. */
private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = FontFamily.Default, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

private val type = Typography(
    headlineSmall = text(22, 28, FontWeight.Medium),
    titleLarge = text(20, 26, FontWeight.Medium),
    titleMedium = text(16, 22, FontWeight.Medium),
    titleSmall = text(14, 20, FontWeight.Medium),
    bodyLarge = text(16, 22),
    bodyMedium = text(14, 20),
    bodySmall = text(13, 18),
    labelLarge = text(15, 20, FontWeight.Medium),
    labelMedium = text(13, 18, FontWeight.Medium),
    labelSmall = text(11, 14, FontWeight.Medium),
)
