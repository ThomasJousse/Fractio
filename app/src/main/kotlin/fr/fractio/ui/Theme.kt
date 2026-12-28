package fr.fractio.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.fractio.R

private val schemaClair = lightColorScheme(
    primary = WashiClair.ume,
    onPrimary = Color.White,
    primaryContainer = WashiClair.sakura,
    onPrimaryContainer = WashiClair.sumi,
    secondary = WashiClair.mizuFonce,
    onSecondary = Color.White,
    secondaryContainer = WashiClair.mizuPale,
    onSecondaryContainer = WashiClair.sumi,
    tertiary = WashiClair.matchaFonce,
    onTertiary = Color.White,
    tertiaryContainer = WashiClair.matchaPale,
    onTertiaryContainer = WashiClair.sumi,
    background = WashiClair.papier,
    onBackground = WashiClair.sumi,
    surface = WashiClair.papier,
    onSurface = WashiClair.sumi,
    surfaceVariant = WashiClair.papierFonce,
    onSurfaceVariant = WashiClair.sumiDoux,
    surfaceTint = WashiClair.papier,
    surfaceBright = WashiClair.papierClair,
    surfaceDim = WashiClair.papierFonce,
    surfaceContainerLowest = WashiClair.papierClair,
    surfaceContainerLow = Color(0xFFF8F2E8),
    surfaceContainer = Color(0xFFF5EEE3),
    surfaceContainerHigh = Color(0xFFF1E9DC),
    surfaceContainerHighest = Color(0xFFECE3D5),
    outline = Color(0xFFCBBFAE),
    outlineVariant = WashiClair.trait,
    error = WashiClair.sangoFonce,
    onError = Color.White,
    errorContainer = WashiClair.sangoPale,
    onErrorContainer = WashiClair.sumi,
    inverseSurface = WashiClair.sumi,
    inverseOnSurface = WashiClair.papier,
    inversePrimary = WashiClair.sakura,
    scrim = Color(0x663A3238),
)

private val schemaSombre = darkColorScheme(
    primary = WashiSombre.ume,
    onPrimary = WashiSombre.papier,
    primaryContainer = WashiSombre.sakura,
    onPrimaryContainer = WashiSombre.sumi,
    secondary = WashiSombre.mizuFonce,
    onSecondary = WashiSombre.papier,
    secondaryContainer = WashiSombre.mizuPale,
    onSecondaryContainer = WashiSombre.sumi,
    tertiary = WashiSombre.matchaFonce,
    onTertiary = WashiSombre.papier,
    tertiaryContainer = WashiSombre.matchaPale,
    onTertiaryContainer = WashiSombre.sumi,
    background = WashiSombre.papier,
    onBackground = WashiSombre.sumi,
    surface = WashiSombre.papier,
    onSurface = WashiSombre.sumi,
    surfaceVariant = WashiSombre.papierFonce,
    onSurfaceVariant = WashiSombre.sumiDoux,
    surfaceTint = WashiSombre.papier,
    surfaceBright = Color(0xFF342E38),
    surfaceDim = Color(0xFF151217),
    surfaceContainerLowest = WashiSombre.papierClair,
    surfaceContainerLow = Color(0xFF201C22),
    surfaceContainer = Color(0xFF252128),
    surfaceContainerHigh = WashiSombre.papierFonce,
    surfaceContainerHighest = Color(0xFF36303A),
    outline = Color(0xFF5D5361),
    outlineVariant = WashiSombre.trait,
    error = WashiSombre.sangoFonce,
    onError = WashiSombre.papier,
    errorContainer = WashiSombre.sangoPale,
    onErrorContainer = WashiSombre.sumi,
    inverseSurface = WashiSombre.sumi,
    inverseOnSurface = WashiSombre.papier,
    inversePrimary = WashiSombre.sakura,
    scrim = Color(0x99000000),
)

@OptIn(ExperimentalTextApi::class)
private fun nunito(poids: Int) = Font(
    R.font.nunito,
    weight = FontWeight(poids),
    variationSettings = FontVariation.Settings(FontVariation.weight(poids)),
)

/** Nunito : sans-serif aux terminaisons arrondies. */
val Nunito = FontFamily(nunito(400), nunito(500), nunito(600), nunito(700), nunito(800), nunito(900))

private val typo: Typography = Typography().let { t ->
    fun TextStyle.n(poids: Int) = copy(fontFamily = Nunito, fontWeight = FontWeight(poids))
    Typography(
        displayLarge = t.displayLarge.n(800),
        displayMedium = t.displayMedium.n(800),
        displaySmall = t.displaySmall.n(800),
        headlineLarge = t.headlineLarge.n(800),
        headlineMedium = t.headlineMedium.n(800),
        headlineSmall = t.headlineSmall.n(800),
        titleLarge = t.titleLarge.n(800),
        titleMedium = t.titleMedium.n(700),
        titleSmall = t.titleSmall.n(700),
        bodyLarge = t.bodyLarge.n(500),
        bodyMedium = t.bodyMedium.n(500),
        bodySmall = t.bodySmall.n(500),
        labelLarge = t.labelLarge.n(700),
        labelMedium = t.labelMedium.n(700),
        labelSmall = t.labelSmall.n(700),
    )
}

private val formes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

/** Thème Washi de Fractio : clair (papier washi) ou sombre (encre sumi nocturne). */
@Composable
fun ThemeFractio(
    sombre: Boolean = isSystemInDarkTheme(),
    contenu: @Composable () -> Unit,
) {
    val palette = if (sombre) WashiSombre else WashiClair
    val schema = if (sombre) schemaSombre else schemaClair
    CompositionLocalProvider(LocalWashi provides palette) {
        MaterialTheme(colorScheme = schema, typography = typo, shapes = formes, content = contenu)
    }
}
