package fr.fractio.gps

import android.content.Context
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import fr.fractio.BuildConfig
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.ui.Washi
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import java.io.File

/** Filtre nuit doux (inversion de luminance + teinte sumi chaude) sur les tuiles OpenStreetMap officielles. */
internal val filtreCarteSombre = ColorMatrixColorFilter(
    ColorMatrix(
        floatArrayOf(
            -0.88f, 0f, 0f, 0f, 232f,
            0f, -0.88f, 0f, 0f, 228f,
            0f, 0f, -0.85f, 0f, 236f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

internal const val CACHE_TUILES_MAX_OCTETS = 50L * 1024L * 1024L
internal const val CACHE_TUILES_TRIM_OCTETS = 40L * 1024L * 1024L
internal const val TAG_CARTE = "FractioCarte"

private var osmdroidConfigure = false

internal fun configurerOsmdroid(context: Context) {
    if (osmdroidConfigure) return
    osmdroidConfigure = true
    val cfg = Configuration.getInstance()
    cfg.userAgentValue = "Fractio-Android/${BuildConfig.VERSION_NAME} (https://github.com/ThomasJousse/Fractio)"
    val base = File(context.cacheDir, "osmdroid").apply { mkdirs() }
    cfg.osmdroidBasePath = base
    cfg.osmdroidTileCache = File(base, "tiles").apply { mkdirs() }
    cfg.tileFileSystemCacheMaxBytes = CACHE_TUILES_MAX_OCTETS
    cfg.tileFileSystemCacheTrimBytes = CACHE_TUILES_TRIM_OCTETS
}

/**
 * Carte OpenStreetMap officielle gratuite (zéro clé API, adaptée au thème clair et au thème sombre)
 * affichant la boucle ou le trajet A→B tracé, les marqueurs Départ/Arrivée, la position en direct
 * du coureur et, en option, un rappel d'appui sur la carte pour poser un point.
 */
@Composable
fun CarteBoucle(
    parcours: ParcoursBoucle?,
    position: PointGps?,
    modifier: Modifier = Modifier,
    suivrePosition: Boolean = false,
    pointDepart: PointGps? = null,
    pointArrivee: PointGps? = null,
    pointsPassage: List<PointGps> = emptyList(),
    onAppuiCarte: ((PointGps) -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val sombre = Washi.estSombre
    val couleurTrace = Washi.ume.toArgb()
    val couleurHalo = Washi.papier.toArgb()
    val couleurDepart = Washi.matchaFonce.toArgb()
    val couleurArrivee = Washi.sangoFonce.toArgb()
    val couleurPassageFond = Washi.sumi.toArgb()
    val couleurPassageTexte = Washi.papierClair.toArgb()
    val couleurPosition = Washi.mizuFonce.toArgb()
    val fondAttente = Washi.papierFonce

    val mapView = remember(context) {
        try {
            configurerOsmdroid(context.applicationContext)
            MapView(context).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                minZoomLevel = 11.0
                maxZoomLevel = 19.0
                controller.setZoom(15.5)
            }
        } catch (t: Throwable) {
            Log.w(TAG_CARTE, "Initialisation de la carte OSM impossible (${t::class.simpleName})")
            null
        }
    }

    if (mapView == null) {
        Box(modifier.background(fondAttente), contentAlignment = Alignment.Center) {
            Text("Carte indisponible")
        }
        return
    }

    val controleur = remember(mapView) { ControleurCarte(mapView) }

    DisposableEffect(lifecycle, mapView) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        onDispose {
            lifecycle.removeObserver(obs)
            mapView.onPause()
            mapView.onDetach()
        }
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier.fillMaxSize(),
        update = {
            val themeModifie = controleur.appliquerTheme(sombre)
            val appuiModifie = controleur.mettreAJourAppuiCarte(onAppuiCarte)
            val traceModifiee = controleur.mettreAJourTrace(
                parcours = parcours,
                couleurTrace = couleurTrace,
                couleurHalo = couleurHalo,
                couleurDepart = couleurDepart,
                suivrePosition = suivrePosition,
                couleurArrivee = couleurArrivee,
            )
            val selectionModifiee = controleur.mettreAJourPointsSelection(
                pointDepart = pointDepart,
                pointArrivee = pointArrivee,
                aUnParcours = parcours != null && parcours.points.size >= 2,
                couleurDepart = couleurDepart,
                couleurArrivee = couleurArrivee,
                couleurHalo = couleurHalo,
            )
            val passagesModifies = controleur.mettreAJourPointsPassage(
                pointsPassage = pointsPassage,
                couleurFond = couleurPassageFond,
                couleurHalo = couleurHalo,
                couleurTexte = couleurPassageTexte,
            )
            val positionModifiee = controleur.mettreAJourPosition(
                position = position,
                aUnParcours = parcours != null,
                suivrePosition = suivrePosition,
                couleurPosition = couleurPosition,
                couleurHalo = couleurHalo,
            )
            if (themeModifie || appuiModifie || traceModifiee || selectionModifiee || passagesModifies || positionModifiee) {
                mapView.invalidate()
            }
        },
    )
}
