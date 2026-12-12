package fr.fractio.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.fractio.R
import fr.fractio.core.Allure

/**
 * Palette inspirée des couleurs traditionnelles japonaises, en pastel,
 * posées sur un fond papier washi et une encre sumi.
 */
object Washi {
    /** 生成 kinari : papier washi. */
    val papier = Color(0xFFFBF7F0)
    val papierClair = Color(0xFFFFFDF8)
    val papierFonce = Color(0xFFF1E9DC)
    val trait = Color(0xFFE3D8C8)

    /** 墨 sumi : encre. */
    val sumi = Color(0xFF3A3238)
    val sumiDoux = Color(0xFF7D7176)

    /** 桜 sakura */
    val sakura = Color(0xFFF7D3DA)
    val sakuraPale = Color(0xFFFCEBEE)
    /** 梅 ume : rose prune, couleur d'accent. */
    val ume = Color(0xFFC9718A)

    /** 瓶覗 kamenozoki : bleu d'eau */
    val mizu = Color(0xFFB7DDE9)
    val mizuPale = Color(0xFFE6F3F7)
    val mizuFonce = Color(0xFF5E97AE)

    /** 若葉 wakaba : vert thé */
    val matcha = Color(0xFFC6E0B4)
    val matchaPale = Color(0xFFEAF4E2)
    val matchaFonce = Color(0xFF6E9E5C)

    /** 梔子 kuchinashi : jaune doux */
    val kuchinashi = Color(0xFFF8DFA1)
    val kuchinashiPale = Color(0xFFFDF4DC)

    /** 珊瑚 sango : corail */
    val sango = Color(0xFFF6B4A0)
    val sangoPale = Color(0xFFFCE6DF)
    val sangoFonce = Color(0xFFC8604B)

    /** 藤 fuji : glycine */
    val fuji = Color(0xFFD3CBEB)
    val fujiPale = Color(0xFFEFEBF8)
    val fujiFonce = Color(0xFF8679B8)

    /** Fonds de cartes, en alternance. */
    val pales = listOf(sakuraPale, mizuPale, matchaPale, fujiPale, kuchinashiPale, sangoPale)
}

/** Couleur de chaque allure, du plus calme (vert thé) au plus dur (rose nadeshiko). */
val Allure.couleur: Color
    get() = when (this) {
        Allure.MARCHE -> Washi.matcha
        Allure.FOOTING -> Washi.mizu
        Allure.TEMPO -> Washi.kuchinashi
        Allure.VITE -> Washi.sango
        Allure.SPRINT -> Color(0xFFEE9CB0)
    }

/** Teinte plus soutenue, pour les traits et pastilles. */
val Allure.couleurFoncee: Color
    get() = when (this) {
        Allure.MARCHE -> Washi.matchaFonce
        Allure.FOOTING -> Washi.mizuFonce
        Allure.TEMPO -> Color(0xFFC79A2E)
        Allure.VITE -> Washi.sangoFonce
        Allure.SPRINT -> Color(0xFFC0506F)
    }

/** Couleur du texte posé sur [couleur] : toujours l'encre. */
val Allure.couleurTexte: Color get() = Washi.sumi

private val schema = lightColorScheme(
    primary = Washi.ume,
    onPrimary = Color.White,
    primaryContainer = Washi.sakura,
    onPrimaryContainer = Washi.sumi,
    secondary = Washi.mizuFonce,
    onSecondary = Color.White,
    secondaryContainer = Washi.mizuPale,
    onSecondaryContainer = Washi.sumi,
    tertiary = Washi.matchaFonce,
    onTertiary = Color.White,
    tertiaryContainer = Washi.matchaPale,
    onTertiaryContainer = Washi.sumi,
    background = Washi.papier,
    onBackground = Washi.sumi,
    surface = Washi.papier,
    onSurface = Washi.sumi,
    surfaceVariant = Washi.papierFonce,
    onSurfaceVariant = Washi.sumiDoux,
    surfaceTint = Washi.papier,
    surfaceBright = Washi.papierClair,
    surfaceDim = Washi.papierFonce,
    surfaceContainerLowest = Washi.papierClair,
    surfaceContainerLow = Color(0xFFF8F2E8),
    surfaceContainer = Color(0xFFF5EEE3),
    surfaceContainerHigh = Color(0xFFF1E9DC),
    surfaceContainerHighest = Color(0xFFECE3D5),
    outline = Color(0xFFCBBFAE),
    outlineVariant = Washi.trait,
    error = Washi.sangoFonce,
    onError = Color.White,
    errorContainer = Washi.sangoPale,
    onErrorContainer = Washi.sumi,
    inverseSurface = Washi.sumi,
    inverseOnSurface = Washi.papier,
    inversePrimary = Washi.sakura,
    scrim = Color(0x663A3238),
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

/** Thème clair unique : le papier washi, de jour comme de nuit. */
@Composable
fun ThemeFractio(contenu: @Composable () -> Unit) {
    MaterialTheme(colorScheme = schema, typography = typo, shapes = formes, content = contenu)
}
