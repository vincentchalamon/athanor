package fr.vincent.monpoele

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import fr.vincent.monpoele.core.StoveState
import fr.vincent.monpoele.core.alarmHelp

object Notifications {
    private const val ALARM = 1
    private const val PLAN = 2
    private const val NOTIFIED = "alarmNotified"

    fun createChannels(context: Context) = context.manager.createNotificationChannels(
        listOf(
            NotificationChannel("alarm", "Alarmes du poêle", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel("plan", "Température non réglée", NotificationManager.IMPORTANCE_DEFAULT),
        ),
    )

    /** Prévient une fois par alarme, et retire la notification quand elle est levée. */
    fun showAlarm(context: Context, state: StoveState) {
        val memory = context.getSharedPreferences("notifications", Context.MODE_PRIVATE)
        val codes = if (state.alarmed) state.alarms.ifEmpty { listOf("") } else null
        val id = codes?.joinToString()
        if (id == memory.getString(NOTIFIED, null)) return
        memory.edit().putString(NOTIFIED, id).apply()
        if (codes == null) return context.manager.cancel(ALARM)
        val helps = codes.map(::alarmHelp)
        val text = helps.joinToString("\n") { it.cause } + "\nTouche pour voir quoi faire."
        val label = codes.filter { it.isNotEmpty() }.joinToString().let { if (it.isEmpty()) "" else " ($it)" }
        context.manager.notify(ALARM, context.build("alarm", helps.joinToString(" + ") { it.title } + label, text, Notification.CATEGORY_ERROR))
    }

    fun showPlanFailure(context: Context, message: String) =
        context.manager.notify(PLAN, context.build("plan", "Température prévue non réglée", "$message Nouvel essai dans quelques minutes.", Notification.CATEGORY_STATUS))

    fun hidePlanFailure(context: Context) = context.manager.cancel(PLAN)

    private val Context.manager get() = getSystemService(NotificationManager::class.java)

    private fun Context.build(channel: String, title: String, text: String, category: String) =
        Notification.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_flame)
            .setColor(getColor(R.color.enamel))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setCategory(category)
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .build()
}
