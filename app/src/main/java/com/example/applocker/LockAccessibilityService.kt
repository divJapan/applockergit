package com.example.applocker

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent

/**
 * Servizio di Accessibilità: riceve una notifica ogni volta che cambia
 * la finestra in primo piano (apertura di un'app o cambio Activity).
 *
 * Logica:
 * - Quando l'utente ESCE da un'app protetta, lo sblocco NON viene
 *   invalidato all'istante: viene programmata un'invalidazione ritardata
 *   di 3 secondi. Se prima che scada l'utente è già tornato nella stessa
 *   app (es. un visualizzatore interno, la tastiera che si apre/chiude,
 *   un passaggio momentaneo per un componente di sistema), l'invalidazione
 *   viene annullata e non viene richiesta l'impronta.
 * - Se invece l'utente resta davvero fuori dall'app per più del breve
 *   margine di tolleranza, l'invalidazione scatta e al rientro verrà
 *   richiesta di nuovo l'autenticazione.
 */
class LockAccessibilityService : AccessibilityService() {

    // Ultimo package rilevato in primo piano.
    private var lastForegroundPackage: String? = null

    // Invalidazioni programmate ma non ancora eseguite, per package.
    private val handler = Handler(Looper.getMainLooper())
    private val pendingInvalidations = HashMap<String, Runnable>()

    // Margine di tolleranza: se l'utente torna nella stessa app entro
    // questo tempo, non conta come una vera uscita e non verrà richiesta
    // l'impronta. Se invece passano più di 3 secondi senza essere tornati,
    // l'app viene considerata "lasciata" e al rientro richiederà di nuovo
    // l'autenticazione.
    private val GRACE_PERIOD_MS = 3000L

    // Package del launcher/home del dispositivo: non va mai bloccato,
    // anche per sicurezza nel caso risultasse ancora salvato per errore
    // tra le app protette.
    private val homePackageName: String? by lazy {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val packageName = event.packageName?.toString() ?: return

        // Nessun cambio reale di app in primo piano: ignora.
        if (packageName == lastForegroundPackage) {
            return
        }

        val previousPackage = lastForegroundPackage
        lastForegroundPackage = packageName

        // Siamo tornati su un package per cui era stata programmata
        // un'invalidazione: era solo un passaggio transitorio, la annulliamo.
        pendingInvalidations.remove(packageName)?.let { runnable ->
            handler.removeCallbacks(runnable)
        }

        // L'utente ha lasciato l'app precedente: programma l'invalidazione
        // del suo sblocco, ma non subito (vedi commento della classe).
        if (previousPackage != null &&
            previousPackage != applicationContext.packageName &&
            previousPackage != packageName
        ) {
            val runnable = Runnable {
                Prefs.invalidateUnlock(previousPackage)
                pendingInvalidations.remove(previousPackage)
            }
            pendingInvalidations[previousPackage] = runnable
            handler.postDelayed(runnable, GRACE_PERIOD_MS)
        }

        // Il launcher/home non va mai bloccato.
        if (packageName == homePackageName) {
            return
        }

        // Ignora la nostra stessa app in primo piano (es. mentre mostriamo
        // il prompt biometrico, o quando l'utente apre Lanza Locker stesso).
        if (packageName == applicationContext.packageName) {
            return
        }

        if (!Prefs.isLocked(applicationContext, packageName)) {
            return
        }

        if (Prefs.isUnlocked(packageName)) {
            return
        }

        val intent = Intent(this, LockActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(LockActivity.EXTRA_TARGET_PACKAGE, packageName)
        }
        startActivity(intent)
    }

    override fun onInterrupt() {
        // Non serve gestire nulla qui per questo caso d'uso.
    }
}
