
package com.stadnik.energymonitor

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

object EnergyNotifications {

    private const val CHANNEL_ID = "energy_alerts"
    private const val NOTIFICATION_ID = 501

    const val ACTION_ALERT = "energy.ALERT"
    const val ACTION_CONFIRM = "energy.CONFIRM"
    const val ACTION_SNOOZE = "energy.SNOOZE"

    // Створюємо канал для сповіщень станції
    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Моніторинг електростанції",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Попередження про стан обладнання"
                enableVibration(true)
            }

            context.getSystemService(
                NotificationManager::class.java
            ).createNotificationChannel(channel)
        }
    }

    fun hasPermission(context: Context): Boolean {
        return Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
    }

    private fun actionIntent(
        context: Context,
        action: String,
        requestCode: Int,
        message: String
    ): PendingIntent {

        val intent = Intent(
            context,
            EnergyNotificationReceiver::class.java
        ).apply {
            this.action = action
            putExtra("message", message)
        }

        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )
    }

    // Показуємо попередження з кнопками дій
    fun show(
        context: Context,
        message: String
    ): Boolean {

        createChannel(context)

        if (!hasPermission(context)) return false

        val openApp = PendingIntent.getActivity(
            context,
            100,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(
            context,
            CHANNEL_ID
        )
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("EnergyMonitor — попередження")
            .setContentText(message)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(message)
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .addAction(
                android.R.drawable.ic_menu_save,
                "Підтвердити",
                actionIntent(
                    context,
                    ACTION_CONFIRM,
                    101,
                    message
                )
            )
            .addAction(
                android.R.drawable.ic_menu_recent_history,
                "Відкласти",
                actionIntent(
                    context,
                    ACTION_SNOOZE,
                    102,
                    message
                )
            )
            .build()

        context.getSystemService(
            NotificationManager::class.java
        ).notify(NOTIFICATION_ID, notification)

        return true
    }

    // Плануємо сповіщення через AlarmManager
    fun schedule(
        context: Context,
        message: String,
        delayMillis: Long = 60000L
    ) {
        val alarmManager = context.getSystemService(
            AlarmManager::class.java
        )

        val pendingIntent = actionIntent(
            context,
            ACTION_ALERT,
            103,
            message
        )

        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            System.currentTimeMillis() + delayMillis,
            pendingIntent
        )
    }

    fun cancelScheduled(context: Context) {
        val pendingIntent = actionIntent(
            context,
            ACTION_ALERT,
            103,
            ""
        )

        context.getSystemService(
            AlarmManager::class.java
        ).cancel(pendingIntent)
    }

    fun dismiss(context: Context) {
        context.getSystemService(
            NotificationManager::class.java
        ).cancel(NOTIFICATION_ID)
    }

    // Зберігаємо останню дію користувача
    fun saveAction(context: Context, action: String) {
        context.getSharedPreferences(
            "energy_notifications",
            Context.MODE_PRIVATE
        ).edit()
            .putString("last_action", action)
            .putLong("action_time", System.currentTimeMillis())
            .apply()
    }

    fun lastAction(context: Context): String {
        return context.getSharedPreferences(
            "energy_notifications",
            Context.MODE_PRIVATE
        ).getString(
            "last_action",
            "Дій зі сповіщеннями ще не було"
        ) ?: ""
    }
}

// Обробляємо натискання кнопок і заплановані події
class EnergyNotificationReceiver : BroadcastReceiver() {

    override fun onReceive(
        context: Context,
        intent: Intent
    ) {
        val message = intent.getStringExtra("message")
            ?: "Перевірте показники електростанції"

        when (intent.action) {

            EnergyNotifications.ACTION_ALERT -> {
                EnergyNotifications.show(context, message)
            }

            EnergyNotifications.ACTION_CONFIRM -> {
                EnergyNotifications.dismiss(context)
                EnergyNotifications.saveAction(
                    context,
                    "Попередження підтверджено"
                )
            }

            EnergyNotifications.ACTION_SNOOZE -> {
                EnergyNotifications.dismiss(context)

                EnergyNotifications.schedule(
                    context,
                    message,
                    60000L
                )

                EnergyNotifications.saveAction(
                    context,
                    "Попередження відкладено на 1 хвилину"
                )
            }
        }
    }
}
