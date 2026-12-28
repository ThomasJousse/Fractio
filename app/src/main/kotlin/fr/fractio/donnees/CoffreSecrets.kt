package fr.fractio.donnees

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Abstraction de chiffrement pour stocker localement des clés sensibles. */
internal interface ChiffreurSecrets {
    fun estChiffre(valeur: String): Boolean
    fun chiffrer(clair: String): String
    fun dechiffrer(chiffre: String): String?
}

/**
 * Chiffre et déchiffre des chaînes en AES-256-GCM au format `enc:v1:<iv_b64>:<donnees_b64>`.
 * La source de clé est injectable afin de tester le chiffrement réel en JVM sans AndroidKeyStore.
 */
internal open class ChiffreurAesGcm(
    private val obtenirCle: () -> SecretKey,
) : ChiffreurSecrets {

    override fun estChiffre(valeur: String): Boolean = valeur.startsWith(PREFIXE_V1)

    override fun chiffrer(clair: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, obtenirCle())
        val donnees = cipher.doFinal(clair.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        require(iv != null && iv.isNotEmpty()) { "Vecteur d'initialisation GCM absent." }
        val encodeur = Base64.getEncoder()
        return "$PREFIXE_V1${encodeur.encodeToString(iv)}:${encodeur.encodeToString(donnees)}"
    }

    override fun dechiffrer(chiffre: String): String? {
        if (!estChiffre(chiffre)) return null
        val morceaux = chiffre.removePrefix(PREFIXE_V1).split(':')
        if (morceaux.size != 2) {
            Log.w(TAG, "Format de secret chiffré invalide.")
            return null
        }
        return try {
            val decodeur = Base64.getDecoder()
            val iv = decodeur.decode(morceaux[0])
            val donnees = decodeur.decode(morceaux[1])
            if (iv.isEmpty() || donnees.isEmpty()) {
                Log.w(TAG, "Données de secret chiffré vides.")
                return null
            }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, obtenirCle(), GCMParameterSpec(LONGUEUR_TAG_BITS, iv))
            cipher.doFinal(donnees).toString(Charsets.UTF_8)
        } catch (e: Exception) {
            Log.w(TAG, "Impossible de déchiffrer un secret local.", e)
            null
        }
    }

    companion object {
        private const val TAG = "FractioSecrets"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val LONGUEUR_TAG_BITS = 128
        const val PREFIXE_V1 = "enc:v1:"
    }
}

/** Implémentation Android utilisant une clé AES-256 stockée dans AndroidKeyStore. */
internal class ChiffreurKeystore(
    private val alias: String = ALIAS_DEFAUT,
) : ChiffreurAesGcm(obtenirCle = { cleKeystore(alias) }) {

    companion object {
        private const val PROVIDER_KEYSTORE = "AndroidKeyStore"
        private const val ALIAS_DEFAUT = "fractio_cles_locales_v1"
        private const val TAILLE_CLE_BITS = 256
        private val verrou = Any()

        private fun cleKeystore(alias: String): SecretKey = synchronized(verrou) {
            val keyStore = KeyStore.getInstance(PROVIDER_KEYSTORE).apply { load(null) }
            val existante = keyStore.getKey(alias, null) as? SecretKey
            if (existante != null) return@synchronized existante

            val generateur = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(TAILLE_CLE_BITS)
                .build()
            generateur.init(spec)
            generateur.generateKey()
        }
    }
}
