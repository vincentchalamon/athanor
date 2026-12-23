package fr.vincent.monpoele

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import fr.vincent.monpoele.core.StoveException
import java.util.concurrent.TimeUnit

/** Surveille les alarmes et change la température aux heures prévues, application fermée. */
object Background {
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** À appeler après chaque connexion ou modification du planning. */
    fun schedule(context: Context) {
        val work = WorkManager.getInstance(context)
        val alarms = context.getSystemService(AlarmManager::class.java)
        val wakeUp = PendingIntent.getBroadcast(
            context, 0, Intent(context, WakeUpReceiver::class.java).setAction(WakeUpReceiver.WAKE_UP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        alarms.cancel(wakeUp)
        if (context.stove.account == null) {
            work.cancelAllWork()
            return
        }
        work.enqueueUniquePeriodicWork(
            "watch", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<StoveWorker>(15, TimeUnit.MINUTES).setConstraints(online).build(),
        )
        val next = context.stove.nextWakeUp() ?: return
        if (alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toEpochMilli(), wakeUp)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toEpochMilli(), wakeUp)
    }

    /** Travail prioritaire, autorisé même téléphone en veille. Sans réseau, il part dès son retour. */
    fun runNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            "now", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<StoveWorker>()
                .setConstraints(online)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
                .build(),
        )
    }
}

class StoveWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
    override fun doWork(): Result {
        val context = applicationContext
        val stove = context.stove
        if (stove.account == null) return Result.success()
        return try {
            val state = stove.refresh()
            Notifications.showAlarm(context, state)
            stove.applyPlannedTemperature(state)
            Notifications.hidePlanFailure(context)
            Result.success()
        } catch (e: StoveException) {
            if (e.retryable && runAttemptCount < 3) return Result.retry()
            if (stove.isTemperatureDue) Notifications.showPlanFailure(context, e.message.orEmpty())
            Result.success() // la surveillance régulière prend le relais
        } finally {
            Background.schedule(context)
        }
    }
}

/** Changement de température prévu, démarrage du téléphone, mise à jour de l'application ou changement d'heure. */
class WakeUpReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Background.schedule(context)
        if (context.stove.account != null) Background.runNow(context)
    }

    companion object {
        const val WAKE_UP = "fr.vincent.monpoele.WAKE_UP"
    }
}
