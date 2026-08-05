package com.example.applocker

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * Servizio di Accessibilità: riceve una notifica ogni volta che cambia
 * la finestra in primo piano (apertura di un'app o cambio Activity).
 *
 * Logica:
 * - Quando l'utente ESCE da un'app protetta (il primo piano passa a un
 *   package diverso), il suo sblocco viene invalidato immediatamente.
 * - Quando l'utente ENTRA in un'app protetta che non risulta sbloccata,
 *   parte la LockActivity con il prompt biometrico.
 * - La deduplicazione degli eventi ripetuti per la stessa app in primo
 *   piano avviene tramite `lastForegroundPackage`, senza bisogno di
 *   variabili aggiuntive che potrebbero rimanere "bloccate" per errore.
 */
class LockAccessibilityService : AccessibilityService() {

    // Ultimo package rilevato in primo piano. Confrontandolo ad ogni
    // evento, capiamo sia quando ignorare un evento ridondante (stessa
    // app, es. navigazione interna) sia quando l'utente è davvero uscito.
    private var lastForegroundPackage: String? = null

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val packageName = event.packageName?.toString() ?: return

        // Nessun cambio reale di app in primo piano (es. navigazione interna
        // alla stessa app): ignora, non è né un'uscita né un ingresso.
        if (packageName == lastForegroundPackage) {
            return
        }

        val previousPackage = lastForegroundPackage
        lastForegroundPackage = packageName

        // L'utente ha lasciato l'app precedente per andare altrove (inclusa
        // la nostra app quando mostriamo il prompt, escludendo quel caso):
        // invalida subito il suo sblocco, così al rientro dovrà autenticarsi
        // di nuovo, sempre e comunque.
        if (previousPackage != null &&
            previousPackage != applicationContext.packageName
        ) {
            Prefs.invalidateUnlock(previousPackage)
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
