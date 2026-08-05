package com.example.applocker

import android.content.Context

/**
 * Gestisce il salvataggio persistente dei package name delle app
 * scelte dall'utente da proteggere con l'autenticazione, e tiene
 * traccia di quali sono attualmente sbloccate.
 */
object Prefs {
    private const val FILE = "app_locker_prefs"
    private const val KEY_LOCKED_APPS = "locked_apps"

    fun getLockedApps(context: Context): MutableSet<String> {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_LOCKED_APPS, emptySet())!!.toMutableSet()
    }

    fun setLockedApps(context: Context, packages: Set<String>) {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        prefs.edit().putStringSet(KEY_LOCKED_APPS, packages).apply()
    }

    fun isLocked(context: Context, packageName: String): Boolean {
        return getLockedApps(context).contains(packageName)
    }

    // Package attualmente sbloccati (autenticazione riuscita e non ancora
    // invalidata da un'uscita dall'app). Vive solo in memoria: quando il
    // servizio viene riavviato dal sistema, tutto torna bloccato — comportamento
    // corretto, meglio richiedere l'impronta in più che in meno.
    private val unlockedPackages = mutableSetOf<String>()

    fun markUnlocked(packageName: String) {
        unlockedPackages.add(packageName)
    }

    fun isUnlocked(packageName: String): Boolean {
        return unlockedPackages.contains(packageName)
    }

    // Rimuove lo stato di sblocco per un'app: usata quando l'utente esce
    // dall'app, così al rientro verrà richiesta di nuovo l'autenticazione.
    fun invalidateUnlock(packageName: String) {
        unlockedPackages.remove(packageName)
    }
}
