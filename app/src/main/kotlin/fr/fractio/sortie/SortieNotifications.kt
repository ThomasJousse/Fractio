package fr.fractio.sortie

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import fr.fractio.MainActivity
import fr.fractio.R
import fr.fractio.core.Programme

/** Gère le canal et les notifications en cours de sortie pour [SortieService]. */
internal class NotificationsSortie(private val context: Context) {

    private val gestionnaire: NotificationManager = context.getSystemService(NotificationManager::class.java)
    private var derniereCle: Any? = null

    init {
        gestionnaire.createNotificationChannel(
            NotificationChannel(CANAL, "Sortie en cours", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Affichée pendant une sortie"
                setShowBadge(false)
            },
        )
    }

    fun reinitialiser() {
        derniereCle = null
    }

    fun creer(titre: String, texte: String?, finEtapeEpochMs: Long?): Notification {
        val ouvrir = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, CANAL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(titre)
            .setContentText(texte)
            .setContentIntent(ouvrir)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .apply {
                if (finEtapeEpochMs != null) {
                    setWhen(finEtapeEpochMs)
                    setShowWhen(true)
                    setUsesChronometer(true)
                    setChronometerCountDown(true)
                } else {
                    setShowWhen(false)
                }
            }
            .build()
    }

    fun mettreAJour(a: SortieActive, etat: Programme.Etat) {
        val cle: Any = when (etat) {
            is Programme.Etat.CompteARebours -> "depart"
            is Programme.Etat.EnCours -> etat.etape.index
            is Programme.Etat.Terminee -> "fin"
        }
        if (cle == derniereCle) return
        derniereCle = cle
        val n = when (etat) {
            is Programme.Etat.CompteARebours ->
                creer("Départ imminent", a.seance.nom, System.currentTimeMillis() + etat.restantMs)
            is Programme.Etat.EnCours -> {
                val e = etat.etape
                val texte = buildString {
                    append(e.allure.libelle)
                    e.position?.let { append(" · $it") }
                    append(" · ${e.partie.libelle}")
                }
                creer(texte, a.seance.nom, System.currentTimeMillis() + etat.restantEtapeMs)
            }
            is Programme.Etat.Terminee -> creer("Séance terminée", a.seance.nom, null)
        }
        gestionnaire.notify(ID_NOTIF, n)
    }

    companion object {
        private const val CANAL = "sortie"
        const val ID_NOTIF = 1
    }
}
