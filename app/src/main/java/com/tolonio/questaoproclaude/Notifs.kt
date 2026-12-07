package com.tolonio.questaoproclaude

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory

object Notifs {
    const val ID_STATUS = 1
    const val ID_NEW = 2
    private const val CH_STATUS = "status"
    private const val CH_NEW = "novos"

    fun createChannels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_STATUS, "Monitor ligado", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Notificação fixa enquanto o app vigia os arquivos"
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_NEW, "Arquivos novos", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Avisa quando chega um arquivo para mandar pro Claude"
            }
        )
    }

    private fun openApp(c: Context) = PendingIntent.getActivity(
        c, 0, Intent(c, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun sendIntent(c: Context, mode: String, req: Int): PendingIntent = PendingIntent.getActivity(
        c, req,
        Intent(c, SendActivity::class.java)
            .putExtra(SendActivity.EXTRA_MODE, mode)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun status(c: Context): Notification =
        Notification.Builder(c, CH_STATUS)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle("Vigiando arquivos novos")
            .setContentText("Quando chegar algo, toque no aviso para mandar pro Claude")
            .setContentIntent(openApp(c))
            .setOngoing(true)
            .build()

    fun newFiles(c: Context, items: List<Item>) {
        if (items.isEmpty()) return
        val last = items.last()
        val title = if (items.size == 1) "Arquivo novo: toque para \"${Prefs.prompt(c)}\""
        else "${items.size} arquivos novos: toque para \"${Prefs.prompt(c)}\""
        val text = items.joinToString(", ") { it.name }
        val b = Notification.Builder(c, CH_NEW)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(sendIntent(c, SendActivity.MODE_BATCH, 10))
            .setDeleteIntent(
                PendingIntent.getBroadcast(
                    c, 11, Intent(c, DismissReceiver::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setOnlyAlertOnce(false)
        if (items.size > 1) {
            b.addAction(
                Notification.Action.Builder(null as android.graphics.drawable.Icon?, "Só o último", sendIntent(c, SendActivity.MODE_LAST, 12)).build()
            )
        }
        val thumb = if (last.mime.startsWith("image/")) thumbnail(last.path) else null
        if (thumb != null) {
            b.setLargeIcon(thumb)
            b.setStyle(Notification.BigPictureStyle().bigPicture(thumb).setSummaryText(text))
        } else {
            b.setStyle(Notification.BigTextStyle().bigText(text))
        }
        c.getSystemService(NotificationManager::class.java).notify(ID_NEW, b.build())
    }

    fun cancelNew(c: Context) = c.getSystemService(NotificationManager::class.java).cancel(ID_NEW)

    private fun thumbnail(path: String): Bitmap? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        var s = 1
        while (o.outWidth / (s * 2) >= 600 && o.outHeight / (s * 2) >= 300) s *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = s })
    } catch (e: Exception) {
        null
    }
}
