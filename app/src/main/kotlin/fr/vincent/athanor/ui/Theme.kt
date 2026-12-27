package fr.vincent.athanor.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import fr.vincent.athanor.R

/** Vert émaillé pour l'interface ; la braise est réservée à la chaleur. */
private val Light = lightColorScheme(
    primary = Color(0xFF1D5145), onPrimary = Color.White,
    primaryContainer = Color(0xFFCDE5DB), onPrimaryContainer = Color(0xFF07281F),
    secondary = Color(0xFF1D5145), secondaryContainer = Color(0xFFD9E7E0), onSecondaryContainer = Color(0xFF14342A),
    tertiary = Color(0xFFC2410C), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDFCB), onTertiaryContainer = Color(0xFF451500),
    background = Color(0xFFF1F5F2), onBackground = Color(0xFF14201C),
    surface = Color(0xFFF1F5F2), onSurface = Color(0xFF14201C),
    surfaceVariant = Color(0xFFDFE8E3), onSurfaceVariant = Color(0xFF47584F),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFE7EEEA), surfaceContainerHighest = Color(0xFFDFE8E3),
    outline = Color(0xFF73857C), outlineVariant = Color(0xFFC6D3CC),
    error = Color(0xFFB3261E), errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF94D3BE), onPrimary = Color(0xFF00382C),
    primaryContainer = Color(0xFF1D5145), onPrimaryContainer = Color(0xFFCDE5DB),
    secondary = Color(0xFF94D3BE), secondaryContainer = Color(0xFF274239), onSecondaryContainer = Color(0xFFD0E8DD),
    tertiary = Color(0xFFFF9A62), onTertiary = Color(0xFF4A1800),
    tertiaryContainer = Color(0xFF6E2A07), onTertiaryContainer = Color(0xFFFFDFCB),
    background = Color(0xFF0D1412), onBackground = Color(0xFFE1E9E5),
    surface = Color(0xFF0D1412), onSurface = Color(0xFFE1E9E5),
    surfaceVariant = Color(0xFF2A3631), onSurfaceVariant = Color(0xFFAFBEB6),
    surfaceContainerLowest = Color(0xFF090F0D), surfaceContainerLow = Color(0xFF151E1B), surfaceContainer = Color(0xFF18221E),
    surfaceContainerHigh = Color(0xFF222D29), surfaceContainerHighest = Color(0xFF2C3833),
    outline = Color(0xFF82938A), outlineVariant = Color(0xFF36443D),
    error = Color(0xFFFFB4AB), errorContainer = Color(0xFF8C1D18), onErrorContainer = Color(0xFFFFDAD6),
)

@OptIn(ExperimentalTextApi::class)
private val Atkinson = FontFamily(
    listOf(FontWeight.Light, FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map {
        Font(R.font.atkinson, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)))
    },
)

private fun Typography.with(font: FontFamily): Typography {
    fun TextStyle.f(weight: FontWeight? = null) = copy(fontFamily = font, fontWeight = weight ?: fontWeight)
    return Typography(
        displayLarge.f(FontWeight.Light), displayMedium.f(), displaySmall.f(FontWeight.SemiBold),
        headlineLarge.f(FontWeight.Bold), headlineMedium.f(FontWeight.Bold), headlineSmall.f(FontWeight.Bold),
        titleLarge.f(FontWeight.Bold), titleMedium.f(FontWeight.Bold), titleSmall.f(FontWeight.Bold),
        bodyLarge.f(), bodyMedium.f(), bodySmall.f(), labelLarge.f(FontWeight.SemiBold), labelMedium.f(FontWeight.SemiBold), labelSmall.f(FontWeight.SemiBold),
    )
}

@Composable
fun StoveTheme(content: @Composable () -> Unit) {
    val colors: ColorScheme = if (isSystemInDarkTheme()) Dark else Light
    MaterialTheme(colors, typography = Typography().with(Atkinson), content = content)
}

/** Refroidissement : ni la braise de « allumé », ni le gris de « éteint ». */
val cold: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF8FCBE6) else Color(0xFF2C6A86)

/** Du bleu (16° et moins) au rouge braise (22° et plus), en passant par l'ambre. Un texte blanc reste lisible dessus. */
fun temperatureColor(degrees: Int): Color {
    val scale = listOf(Color(0xFF2C6A86), Color(0xFF8A6100), Color(0xFFB04A08), Color(0xFFB3261E))
    val position = ((degrees - 16) / 2f).coerceIn(0f, 3f)
    val from = position.toInt().coerceAtMost(2)
    return lerp(scale[from], scale[from + 1], position - from)
}
