package fr.vincent.monpoele

import android.app.Application
import android.content.Context
import fr.vincent.monpoele.core.StoveController

class App : Application() {
    /** Partagé par l'écran et les tâches de fond : jamais deux envois en même temps. */
    val stove by lazy { StoveController(PhoneStore(this), BuildConfig.STOVE_URL) }

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
    }
}

val Context.stove get() = (applicationContext as App).stove
