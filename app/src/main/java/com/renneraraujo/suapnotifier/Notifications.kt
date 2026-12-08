package com.renneraraujo.suapnotifier

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/** Mostra as notificações locais do app no próprio aparelho. */
object Notifications {

    private const val CHANNEL_ID = "suap_boletim"
    private const val CHANNEL_NAME = "Boletim do SUAP"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Avisos quando o boletim do SUAP muda"
            }
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    /** Notificação com as mudanças; ao tocar, abre o boletim no navegador. */
    fun showChanges(context: Context, title: String, lines: List<String>, boletimUrl: String?) {
        val body = lines.joinToString("\n")
        val builder = baseBuilder(context, title, body)
        if (boletimUrl != null) {
            builder.setContentIntent(openUrlIntent(context, boletimUrl))
        }
        notify(context, 1, builder)
    }

    /** Notificação simples de aviso (ex.: pedir login de novo). */
    fun showInfo(context: Context, title: String, message: String) {
        notify(context, 2, baseBuilder(context, title, message))
    }

    private fun baseBuilder(context: Context, title: String, body: String): NotificationCompat.Builder =
        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)

    private fun openUrlIntent(context: Context, url: String): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getActivity(context, 0, intent, flags)
    }

    private fun notify(context: Context, id: Int, builder: NotificationCompat.Builder) {
        ensureChannel(context)
        val manager = NotificationManagerCompat.from(context)
        if (manager.areNotificationsEnabled()) {
            try {
                manager.notify(id, builder.build())
            } catch (e: SecurityException) {
                // Permissão POST_NOTIFICATIONS ainda não concedida; ignora silenciosamente.
            }
        }
    }
}
