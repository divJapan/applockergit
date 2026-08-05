package com.example.applocker

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Servizio di Accessibilità: riceve una notifica ogni volta che cambia
 * la finestra in primo piano (apertura di un'app o cambio Activity).
 *
 * Logica:
 * - Ogni evento viene prima controllato in base al TIPO di finestra a cui
 *   appartiene, non in base a un tempo trascorso. Android distingue le
 *   finestre "applicazione" (TYPE_APPLICATION, una vera app a schermo)
 *   dalle finestre di sistema come la tastiera (TYPE_INPUT_METHOD), popup
 *   e overlay (TYPE_SYSTEM, TYPE_ACCESSIBILITY_OVERLAY), divisore per lo
 *   schermo diviso, ecc. Solo le finestre di tipo applicazione vengono
 *   considerate un vero cambio di app: tastiera e overlay di sistema
 *   vengono ignorati a monte, quindi non causano mai richieste di impronta
 *   indesiderate, indipendentemente da quanto restano aperti.
 * - Quando invece rileviamo un vero cambio verso un'altra app (o la home),
 *   lo sblocco dell'app lasciata viene invalidato subito: al rientro
 *   richiederà sempre e comunque l'autenticazione, senza ritardi artificiali.
 */
class LockAccessibilityService : AccessibilityService() {

    // Ultimo package di tipo "applicazione" rilevato in primo piano.
    private var lastForegroundPackage: String? = null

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

        // Scarta a monte gli eventi che non provengono da una vera finestra
        // applicativa: tastiera, popup di sistema, overlay, divisore per lo
        // schermo diviso. Questi non rappresentano mai un'uscita dall'app.
        if (!isRealApplicationWindow(event)) {
            return
        }

        // Nessun cambio reale di app in primo piano: ignora.
        if (packageName == lastForegroundPackage) {
            return
        }

        val previousPackage = lastForegroundPackage
        lastForegroundPackage = packageName

        // L'utente ha lasciato davvero l'app precedente per un'altra app
        // vera (o la home): invalida subito il suo sblocco.
        if (previousPackage != null && previousPackage != applicationContext.packageName) {
            Prefs.invalidateUnlock(previousPackage)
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

    /**
     * Verifica se l'evento appartiene a una vera finestra applicativa
     * (TYPE_APPLICATION), distinguendola da tastiera, overlay e altre
     * finestre di sistema che non rappresentano un cambio di app reale.
     *
     * Se per qualche motivo non riusciamo a determinare il tipo di finestra
     * (es. finestra già chiusa nel frattempo), trattiamo l'evento come
     * valido per sicurezza, così da non "nascondere" mai un'uscita vera.
     */
    private fun isRealApplicationWindow(event: AccessibilityEvent): Boolean {
        val windowId = event.windowId
        val windowList = windows ?: return true
        val matchingWindow = windowList.firstOrNull { it.id == windowId } ?: return true
        return matchingWindow.type == AccessibilityWindowInfo.TYPE_APPLICATION
    }

    override fun onInterrupt() {
        // Non serve gestire nulla qui per questo caso d'uso.
    }
}
