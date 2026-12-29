package fr.fractio.gps

import android.util.Log
import fr.fractio.core.FiltreDeplacementGps
import fr.fractio.core.GeometrieGps
import fr.fractio.core.PointGps
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/** Lieu ou adresse renvoyé par le géocodeur OpenStreetMap. */
data class LieuOsm(
    val libelle: String,
    val detail: String,
    val point: PointGps,
)

/**
 * Recherche gratuite d'adresses et de lieux sur OpenStreetMap (zéro clé API) :
 * 1. Photon OpenStreetMap (`photon.komoot.io`, rapide et pensé pour l'autocomplétion).
 * 2. Repli automatique sur Nominatim OpenStreetMap (`nominatim.openstreetmap.org`).
 */
object GeocodeurOsm {

    private const val TAG = "FractioGeocodeur"
    private const val USER_AGENT = "Fractio-Android"
    private const val TIMEOUT_CONNEXION_MS = 8_000
    private const val TIMEOUT_LECTURE_MS = 10_000
    private const val DEMI_CADRE_PROXIMITE_DEGRES = 0.25
    private const val SEUIL_DOUBLON_METRES = 10.0

    const val LIMITE_RESULTATS_DEFAUT = 5
    const val LIMITE_RESULTATS_MAX = 10
    const val LONGUEUR_MIN_REQUETE = 2
    const val LONGUEUR_MAX_REQUETE = 120
    internal const val TAILLE_MAX_REPONSE_OCTETS = 512 * 1024

    private val json = Json { ignoreUnknownKeys = true }
    private val espacesMultiples = Regex("\\s+")

    class Erreur(message: String, cause: Throwable? = null) : Exception(message, cause)

    /**
     * Recherche des lieux correspondant à [requete].
     * Retourne une liste vide sans appel réseau si la requête nettoyée compte moins de [LONGUEUR_MIN_REQUETE] caractères.
     * Si [proximite] est valide, biaise les résultats autour de cette position.
     */
    suspend fun rechercher(
        requete: String,
        proximite: PointGps? = null,
        limite: Int = LIMITE_RESULTATS_DEFAUT,
    ): List<LieuOsm> = withContext(Dispatchers.IO) {
        rechercherAvecFournisseurs(
            requete = requete,
            proximite = proximite,
            limite = limite,
            appelerPhoton = { url -> requeteGet(url) },
            appelerNominatim = { url -> requeteGet(url) },
        )
    }

    internal suspend fun rechercherAvecFournisseurs(
        requete: String,
        proximite: PointGps? = null,
        limite: Int = LIMITE_RESULTATS_DEFAUT,
        appelerPhoton: suspend (String) -> String,
        appelerNominatim: suspend (String) -> String,
    ): List<LieuOsm> {
        val requetePropre = nettoyerRequete(requete)
        if (requetePropre.length < LONGUEUR_MIN_REQUETE) return emptyList()
        val limiteBornee = limite.coerceIn(1, LIMITE_RESULTATS_MAX)
        val proxValide = proximite?.takeIf(FiltreDeplacementGps::estPointValide)

        // 1. Photon OpenStreetMap
        currentCoroutineContext().ensureActive()
        try {
            val url = construireUrlPhoton(requetePropre, proxValide, limiteBornee)
            return parserPhoton(appelerPhoton(url), limiteBornee)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            journaliserRepli("Photon", "Nominatim", e)
        }

        // 2. Repli Nominatim OpenStreetMap
        currentCoroutineContext().ensureActive()
        try {
            val url = construireUrlNominatim(requetePropre, proxValide, limiteBornee)
            return parserNominatim(appelerNominatim(url), limiteBornee)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Erreur) {
            journaliserRepli("Nominatim", null, e)
            throw Erreur("Impossible de rechercher cette adresse (vérifie ta connexion internet).", e)
        } catch (e: Exception) {
            journaliserRepli("Nominatim", null, e)
            throw Erreur("Impossible de rechercher cette adresse (vérifie ta connexion internet).", e)
        }
    }

    internal fun nettoyerRequete(requete: String): String {
        val sansControle = buildString(requete.length) {
            for (c in requete) {
                if (!c.isISOControl()) append(c)
            }
        }
        return sansControle
            .trim()
            .replace(espacesMultiples, " ")
            .take(LONGUEUR_MAX_REQUETE)
            .trim()
    }

    internal fun construireUrlPhoton(requetePropre: String, proximite: PointGps?, limite: Int): String {
        val q = URLEncoder.encode(requetePropre, Charsets.UTF_8.name())
        val base = "https://photon.komoot.io/api/?q=$q&limit=$limite&lang=fr"
        if (proximite == null || !FiltreDeplacementGps.estPointValide(proximite)) return base
        val lat = String.format(Locale.US, "%.6f", proximite.lat)
        val lon = String.format(Locale.US, "%.6f", proximite.lon)
        return "$base&lat=$lat&lon=$lon"
    }

    internal fun construireUrlNominatim(requetePropre: String, proximite: PointGps?, limite: Int): String {
        val q = URLEncoder.encode(requetePropre, Charsets.UTF_8.name())
        val base = "https://nominatim.openstreetmap.org/search?q=$q&format=jsonv2&addressdetails=1&limit=$limite&accept-language=fr"
        if (proximite == null || !FiltreDeplacementGps.estPointValide(proximite)) return base
        val ouest = (proximite.lon - DEMI_CADRE_PROXIMITE_DEGRES).coerceIn(-180.0, 180.0)
        val est = (proximite.lon + DEMI_CADRE_PROXIMITE_DEGRES).coerceIn(-180.0, 180.0)
        val nord = (proximite.lat + DEMI_CADRE_PROXIMITE_DEGRES).coerceIn(-90.0, 90.0)
        val sud = (proximite.lat - DEMI_CADRE_PROXIMITE_DEGRES).coerceIn(-90.0, 90.0)
        val viewbox = String.format(Locale.US, "%.6f,%.6f,%.6f,%.6f", ouest, nord, est, sud)
        return "$base&viewbox=$viewbox"
    }

    internal fun parserPhoton(corps: String, limite: Int = LIMITE_RESULTATS_DEFAUT): List<LieuOsm> {
        val racine = try {
            json.parseToJsonElement(corps) as? JsonObject
        } catch (e: Exception) {
            throw Erreur("Réponse Photon invalide.", e)
        } ?: throw Erreur("Réponse Photon incomplète.")

        val features = racine["features"] as? JsonArray ?: throw Erreur("Liste de lieux Photon absente.")
        val resultats = mutableListOf<LieuOsm>()
        val limiteBornee = limite.coerceIn(1, LIMITE_RESULTATS_MAX)

        for (el in features) {
            val feature = el as? JsonObject ?: continue
            val geometry = feature["geometry"] as? JsonObject ?: continue
            val coords = geometry["coordinates"] as? JsonArray ?: continue
            if (coords.size < 2) continue
            val lon = (coords[0] as? JsonPrimitive)?.doubleOrNull ?: continue
            val lat = (coords[1] as? JsonPrimitive)?.doubleOrNull ?: continue
            val point = PointGps(lat, lon)
            if (!FiltreDeplacementGps.estPointValide(point)) continue

            val props = feature["properties"] as? JsonObject ?: continue
            val lieu = construireLieuPhoton(props, point) ?: continue
            ajouterSiUnique(resultats, lieu)
            if (resultats.size >= limiteBornee) break
        }
        return resultats
    }

    internal fun parserNominatim(corps: String, limite: Int = LIMITE_RESULTATS_DEFAUT): List<LieuOsm> {
        val tableau = try {
            json.parseToJsonElement(corps) as? JsonArray
        } catch (e: Exception) {
            throw Erreur("Réponse Nominatim invalide.", e)
        } ?: throw Erreur("Réponse Nominatim incomplète.")

        val resultats = mutableListOf<LieuOsm>()
        val limiteBornee = limite.coerceIn(1, LIMITE_RESULTATS_MAX)

        for (el in tableau) {
            val item = el as? JsonObject ?: continue
            val lat = (item["lat"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() ?: continue
            val lon = (item["lon"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() ?: continue
            val point = PointGps(lat, lon)
            if (!FiltreDeplacementGps.estPointValide(point)) continue

            val lieu = construireLieuNominatim(item, point) ?: continue
            ajouterSiUnique(resultats, lieu)
            if (resultats.size >= limiteBornee) break
        }
        return resultats
    }

    private fun construireLieuPhoton(props: JsonObject, point: PointGps): LieuOsm? {
        val nom = champTexte(props, "name")
        val numero = champTexte(props, "housenumber")
        val rue = champTexte(props, "street")
        val codePostal = champTexte(props, "postcode")
        val ville = champTexte(props, "city")
            ?: champTexte(props, "locality")
            ?: champTexte(props, "district")
            ?: champTexte(props, "county")
        val region = champTexte(props, "state")
        val pays = champTexte(props, "country")

        val voie = listOfNotNull(numero, rue).joinToString(" ").takeIf { it.isNotBlank() }
        val libelle = when {
            nom != null && voie != null && nom.equals(rue, ignoreCase = true) -> voie
            nom != null -> nom
            voie != null -> voie
            ville != null -> ville
            region != null -> region
            pays != null -> pays
            else -> return null
        }

        val villeComplete = listOfNotNull(codePostal, ville).joinToString(" ").takeIf { it.isNotBlank() }
        val detail = assemblerDetail(libelle, listOfNotNull(voie, villeComplete, region.takeIf { villeComplete == null }, pays))
        return LieuOsm(libelle = libelle, detail = detail, point = point)
    }

    private fun construireLieuNominatim(item: JsonObject, point: PointGps): LieuOsm? {
        val nom = champTexte(item, "name")
        val displayName = champTexte(item, "display_name")
        val adresse = item["address"] as? JsonObject

        if (adresse != null) {
            val numero = champTexte(adresse, "house_number")
            val rue = champTexte(adresse, "road")
                ?: champTexte(adresse, "pedestrian")
                ?: champTexte(adresse, "footway")
                ?: champTexte(adresse, "path")
            val codePostal = champTexte(adresse, "postcode")
            val ville = champTexte(adresse, "city")
                ?: champTexte(adresse, "town")
                ?: champTexte(adresse, "village")
                ?: champTexte(adresse, "municipality")
                ?: champTexte(adresse, "hamlet")
            val pays = champTexte(adresse, "country")

            val voie = listOfNotNull(numero, rue).joinToString(" ").takeIf { it.isNotBlank() }
            val libelle = when {
                nom != null && voie != null && nom.equals(rue, ignoreCase = true) -> voie
                nom != null -> nom
                voie != null -> voie
                ville != null -> ville
                else -> premierSegment(displayName)
            } ?: return null

            val villeComplete = listOfNotNull(codePostal, ville).joinToString(" ").takeIf { it.isNotBlank() }
            val detail = assemblerDetail(libelle, listOfNotNull(voie, villeComplete, pays))
            return LieuOsm(libelle = libelle, detail = detail, point = point)
        }

        val segments = displayName?.split(",")?.map { nettoyerTexte(it) }?.filter { it.isNotEmpty() }.orEmpty()
        val libelle = nom ?: segments.firstOrNull() ?: return null
        val detail = assemblerDetail(libelle, segments.drop(1).take(3))
        return LieuOsm(libelle = libelle, detail = detail, point = point)
    }

    private fun champTexte(obj: JsonObject, cle: String): String? {
        val brut = (obj[cle] as? JsonPrimitive)?.contentOrNull ?: return null
        return nettoyerTexte(brut).takeIf { it.isNotEmpty() }
    }

    private fun premierSegment(displayName: String?): String? =
        displayName?.split(",")?.firstOrNull()?.let { nettoyerTexte(it) }?.takeIf { it.isNotEmpty() }

    private fun nettoyerTexte(valeur: String): String {
        val sansControle = buildString(valeur.length) {
            for (c in valeur) {
                if (!c.isISOControl()) append(c)
            }
        }
        return sansControle.trim().replace(espacesMultiples, " ")
    }

    private fun assemblerDetail(libelle: String, morceaux: List<String>): String {
        val vus = LinkedHashSet<String>()
        vus += libelle.lowercase(Locale.ROOT)
        val retenus = mutableListOf<String>()
        for (morceau in morceaux) {
            val propre = nettoyerTexte(morceau)
            if (propre.isEmpty()) continue
            val cle = propre.lowercase(Locale.ROOT)
            if (vus.add(cle)) retenus += propre
        }
        return retenus.joinToString(", ")
    }

    private fun ajouterSiUnique(dest: MutableList<LieuOsm>, candidat: LieuOsm) {
        val doublon = dest.any { existant ->
            existant.libelle.equals(candidat.libelle, ignoreCase = true) &&
                (
                    existant.detail.equals(candidat.detail, ignoreCase = true) ||
                        GeometrieGps.distanceMetres(existant.point, candidat.point) <= SEUIL_DOUBLON_METRES
                    )
        }
        if (!doublon) dest += candidat
    }

    private fun requeteGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_CONNEXION_MS
            readTimeout = TIMEOUT_LECTURE_MS
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Accept-Language", "fr")
        }
        return try {
            val code = conn.responseCode
            if (code != 200) throw Erreur("HTTP $code")
            val longueur = conn.contentLengthLong
            if (longueur > TAILLE_MAX_REPONSE_OCTETS) {
                throw Erreur("Réponse du service de recherche d'adresse trop volumineuse.")
            }
            conn.inputStream.use { flux ->
                lireFluxBorne(flux, TAILLE_MAX_REPONSE_OCTETS) {
                    Erreur("Réponse du service de recherche d'adresse trop volumineuse.")
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun journaliserRepli(fournisseur: String, repli: String?, erreur: Exception) {
        // Ne jamais journaliser la requête saisie (adresse potentiellement personnelle).
        val detail = if (erreur is Erreur) erreur.message.orEmpty() else erreur::class.simpleName.orEmpty()
        val suite = if (repli != null) ", repli vers $repli" else ""
        Log.w(TAG, "Recherche d'adresse : échec $fournisseur ($detail)$suite")
    }
}
