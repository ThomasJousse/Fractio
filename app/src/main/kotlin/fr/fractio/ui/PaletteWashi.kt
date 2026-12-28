package fr.fractio.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import fr.fractio.core.Allure

/**
 * Palette inspirée des couleurs traditionnelles japonaises, déclinée en deux ambiances :
 * - Clair : pastels sur papier washi (生成 kinari) et encre sumi (墨)
 * - Sombre : encre sumi profonde et pastels nocturnes doux, agréables de nuit
 */
@Immutable
data class PaletteWashi(
    val estSombre: Boolean,
    val papier: Color,
    val papierClair: Color,
    val papierFonce: Color,
    val trait: Color,
    val sumi: Color,
    val sumiDoux: Color,
    val voile: Color,
    val voileSortie: Color,
    val traitSeigaiha: Color,
    val sakura: Color,
    val sakuraPale: Color,
    val ume: Color,
    val mizu: Color,
    val mizuPale: Color,
    val mizuFonce: Color,
    val matcha: Color,
    val matchaPale: Color,
    val matchaFonce: Color,
    val kuchinashi: Color,
    val kuchinashiPale: Color,
    val kuchinashiFonce: Color,
    val sango: Color,
    val sangoPale: Color,
    val sangoFonce: Color,
    val fuji: Color,
    val fujiPale: Color,
    val fujiFonce: Color,
    val nadeshiko: Color,
    val nadeshikoFonce: Color,
) {
    val pales: List<Color> = listOf(sakuraPale, mizuPale, matchaPale, fujiPale, kuchinashiPale, sangoPale)
}

val WashiClair = PaletteWashi(
    estSombre = false,
    papier = Color(0xFFFBF7F0),
    papierClair = Color(0xFFFFFDF8),
    papierFonce = Color(0xFFF1E9DC),
    trait = Color(0xFFE3D8C8),
    sumi = Color(0xFF3A3238),
    sumiDoux = Color(0xFF7D7176),
    voile = Color.White.copy(alpha = 0.65f),
    voileSortie = Color.White.copy(alpha = 0.55f),
    traitSeigaiha = Color.White.copy(alpha = 0.55f),
    sakura = Color(0xFFF7D3DA),
    sakuraPale = Color(0xFFFCEBEE),
    ume = Color(0xFFC9718A),
    mizu = Color(0xFFB7DDE9),
    mizuPale = Color(0xFFE6F3F7),
    mizuFonce = Color(0xFF5E97AE),
    matcha = Color(0xFFC6E0B4),
    matchaPale = Color(0xFFEAF4E2),
    matchaFonce = Color(0xFF6E9E5C),
    kuchinashi = Color(0xFFF8DFA1),
    kuchinashiPale = Color(0xFFFDF4DC),
    kuchinashiFonce = Color(0xFFC79A2E),
    sango = Color(0xFFF6B4A0),
    sangoPale = Color(0xFFFCE6DF),
    sangoFonce = Color(0xFFC8604B),
    fuji = Color(0xFFD3CBEB),
    fujiPale = Color(0xFFEFEBF8),
    fujiFonce = Color(0xFF8679B8),
    nadeshiko = Color(0xFFEE9CB0),
    nadeshikoFonce = Color(0xFFC0506F),
)

val WashiSombre = PaletteWashi(
    estSombre = true,
    papier = Color(0xFF1A171C),
    papierClair = Color(0xFF242026),
    papierFonce = Color(0xFF2E2931),
    trait = Color(0xFF3B343E),
    sumi = Color(0xFFF3EDE6),
    sumiDoux = Color(0xFFB2A7AD),
    voile = Color(0xFF1A171C).copy(alpha = 0.45f),
    voileSortie = Color(0xFFF3EDE6).copy(alpha = 0.12f),
    traitSeigaiha = Color(0xFFF3EDE6).copy(alpha = 0.08f),
    sakura = Color(0xFF533540),
    sakuraPale = Color(0xFF2B2127),
    ume = Color(0xFFE89CB1),
    mizu = Color(0xFF284552),
    mizuPale = Color(0xFF1F2B32),
    mizuFonce = Color(0xFF8BC6DC),
    matcha = Color(0xFF2F4630),
    matchaPale = Color(0xFF202B22),
    matchaFonce = Color(0xFF9BCF89),
    kuchinashi = Color(0xFF4A3D21),
    kuchinashiPale = Color(0xFF2C261D),
    kuchinashiFonce = Color(0xFFE8C974),
    sango = Color(0xFF54312B),
    sangoPale = Color(0xFF302221),
    sangoFonce = Color(0xFFEE9A87),
    fuji = Color(0xFF3D3654),
    fujiPale = Color(0xFF262332),
    fujiFonce = Color(0xFFB8AEE0),
    nadeshiko = Color(0xFF4F2838),
    nadeshikoFonce = Color(0xFFED93AA),
)

val LocalWashi = staticCompositionLocalOf { WashiClair }

/** Accès direct aux couleurs Washi du thème actif (clair ou sombre). */
object Washi {
    val estSombre: Boolean @Composable @ReadOnlyComposable get() = LocalWashi.current.estSombre
    val papier: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.papier
    val papierClair: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.papierClair
    val papierFonce: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.papierFonce
    val trait: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.trait
    val sumi: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.sumi
    val sumiDoux: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.sumiDoux
    val voile: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.voile
    val voileSortie: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.voileSortie
    val traitSeigaiha: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.traitSeigaiha
    val sakura: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.sakura
    val sakuraPale: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.sakuraPale
    val ume: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.ume
    val mizu: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.mizu
    val mizuPale: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.mizuPale
    val mizuFonce: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.mizuFonce
    val matcha: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.matcha
    val matchaPale: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.matchaPale
    val matchaFonce: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.matchaFonce
    val kuchinashi: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.kuchinashi
    val kuchinashiPale: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.kuchinashiPale
    val kuchinashiFonce: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.kuchinashiFonce
    val sango: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.sango
    val sangoPale: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.sangoPale
    val sangoFonce: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.sangoFonce
    val fuji: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.fuji
    val fujiPale: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.fujiPale
    val fujiFonce: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.fujiFonce
    val nadeshiko: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.nadeshiko
    val nadeshikoFonce: Color @Composable @ReadOnlyComposable get() = LocalWashi.current.nadeshikoFonce
    val pales: List<Color> @Composable @ReadOnlyComposable get() = LocalWashi.current.pales
}

/** Couleur de chaque allure pour les pastilles et sélecteurs. */
val Allure.couleur: Color
    @Composable @ReadOnlyComposable get() = when (this) {
        Allure.MARCHE -> Washi.matcha
        Allure.FOOTING -> Washi.mizu
        Allure.TEMPO -> Washi.kuchinashi
        Allure.VITE -> Washi.sango
        Allure.SPRINT -> Washi.nadeshiko
    }

/** Teinte plus soutenue (clair) ou pastel lumineux (sombre), pour les traits et pastilles. */
val Allure.couleurFoncee: Color
    @Composable @ReadOnlyComposable get() = when (this) {
        Allure.MARCHE -> Washi.matchaFonce
        Allure.FOOTING -> Washi.mizuFonce
        Allure.TEMPO -> Washi.kuchinashiFonce
        Allure.VITE -> Washi.sangoFonce
        Allure.SPRINT -> Washi.nadeshikoFonce
    }

/** Couleur lisible dans la frise (pastel doux en clair, pastel lumineux en sombre). */
val Allure.couleurFrise: Color
    @Composable @ReadOnlyComposable get() = if (Washi.estSombre) couleurFoncee else couleur

/** Fond plein écran pendant la sortie (pastel en clair, velours nocturne apaisant en sombre). */
val Allure.couleurFondSortie: Color
    @Composable @ReadOnlyComposable get() = if (Washi.estSombre) {
        when (this) {
            Allure.MARCHE -> Color(0xFF1E2D20)
            Allure.FOOTING -> Color(0xFF1A2A33)
            Allure.TEMPO -> Color(0xFF2F2718)
            Allure.VITE -> Color(0xFF35201D)
            Allure.SPRINT -> Color(0xFF341C27)
        }
    } else {
        couleur
    }

/** Couleur du texte posé sur [couleur] : toujours l'encre active. */
val Allure.couleurTexte: Color
    @Composable @ReadOnlyComposable get() = Washi.sumi
