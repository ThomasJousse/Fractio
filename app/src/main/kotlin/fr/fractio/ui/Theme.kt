package fr.fractio.ui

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
import fr.fractio.core.Allure

/** Couleur de chaque allure, du calme (vert) au plus dur (rouge). */
val Allure.couleur: Color
    get() = when (this) {
        Allure.MARCHE -> Color(0xFF4CAF50)
        Allure.FOOTING -> Color(0xFF2196F3)
        Allure.TEMPO -> Color(0xFFFFB300)
        Allure.VITE -> Color(0xFFFF6D00)
        Allure.SPRINT -> Color(0xFFD50000)
    }

/** Couleur du texte posé sur [couleur]. */
val Allure.couleurTexte: Color
    get() = if (this == Allure.TEMPO) Color(0xFF1B1B1B) else Color.White

@Composable
fun ThemeFractio(contenu: @Composable () -> Unit) {
    val sombre = isSystemInDarkTheme()
    val couleurs = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (sombre) dynamicDarkColorScheme(LocalContext.current) else dynamicLightColorScheme(LocalContext.current)
        sombre -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = couleurs, content = contenu)
}
