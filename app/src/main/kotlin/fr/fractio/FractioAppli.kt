package fr.fractio

import android.app.Application
import fr.fractio.donnees.Depot
import fr.fractio.donnees.Reglages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

class FractioAppli : Application() {
    lateinit var depot: Depot
        private set
    lateinit var reglages: Reglages
        private set

    /** Pour les enregistrements qui doivent aller au bout même si l'écran se ferme. */
    val scopeAppli = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        reglages = Reglages(this)
        depot = Depot(this, scopeAppli)
    }

    override fun onTerminate() {
        super.onTerminate()
        val job = scopeAppli.coroutineContext[Job]
        job?.cancel()
        if (job != null) {
            runBlocking { withTimeoutOrNull(2_000) { job.join() } }
        }
        depot.fermer()
    }
}

val android.content.Context.appli: FractioAppli get() = applicationContext as FractioAppli
