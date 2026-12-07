package com.tolonio.questaoproclaude

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Serviço em primeiro plano que vigia o MediaStore. Quando aparece um arquivo novo
 * nas pastas escolhidas (WhatsApp, Downloads, prints), mostra um aviso; ao tocar,
 * o arquivo vai pro app do Claude com o prompt "resolva".
 */
class WatchService : Service() {
    companion object {
        private const val POLL_MS = 20_000L
        private const val DEBOUNCE_MS = 1_500L
        /** Arquivos mais antigos que isso não geram aviso (evita avisar coisa velha). */
        private const val MAX_AGE_SEC = 10 * 60L
        /** Espera um pouco sem chegar nada antes de abrir sozinho (para juntar várias fotos). */
        private const val AUTO_OPEN_DELAY_MS = 5_000L

        fun start(c: Context) =
            ContextCompat.startForegroundService(c, Intent(c, WatchService::class.java))

        fun stop(c: Context) = c.stopService(Intent(c, WatchService::class.java))
    }

    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler
    private lateinit var observer: ContentObserver

    private val checkTask = Runnable { check() }

    private val openTask = Runnable {
        if (Batch.get(this).isEmpty()) return@Runnable
        try {
            startActivity(
                Intent(this, SendActivity::class.java)
                    .putExtra(SendActivity.EXTRA_MODE, SendActivity.MODE_BATCH)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            // o sistema bloqueou abrir em segundo plano: fica só o aviso
        }
    }

    private val poll = object : Runnable {
        override fun run() {
            check()
            handler.postDelayed(this, POLL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        Notifs.createChannels(this)
        val n = Notifs.status(this)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(Notifs.ID_STATUS, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(Notifs.ID_STATUS, n)
        }
        thread = HandlerThread("watch").also { it.start() }
        handler = Handler(thread.looper)
        observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                handler.removeCallbacks(checkTask)
                handler.postDelayed(checkTask, DEBOUNCE_MS)
            }
        }
        contentResolver.registerContentObserver(
            MediaStore.Files.getContentUri("external"), true, observer
        )
        handler.post(poll)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    private fun check() {
        val nowSec = System.currentTimeMillis() / 1000
        val found = Files.query(this, nowSec - MAX_AGE_SEC)
        val seen = Prefs.seen(this)
        val fresh = found.filter { it.id.toString() !in seen }
        if (fresh.isNotEmpty()) {
            seen += fresh.map { it.id.toString() }
            Prefs.setSeen(this, seen)
        }
        // Na primeira vez, só marca o que já existia, sem avisar.
        if (!Prefs.primed(this)) {
            Prefs.setPrimed(this)
            return
        }
        if (fresh.isEmpty()) return
        var batch: List<Item> = emptyList()
        for (it in fresh) batch = Batch.add(this, it)
        Notifs.newFiles(this, batch)
        if (Prefs.autoOpen(this) && (Build.VERSION.SDK_INT < 29 || Settings.canDrawOverlays(this))) {
            handler.removeCallbacks(openTask)
            handler.postDelayed(openTask, AUTO_OPEN_DELAY_MS)
        }
    }

    override fun onDestroy() {
        try {
            contentResolver.unregisterContentObserver(observer)
        } catch (e: Exception) {
        }
        handler.removeCallbacksAndMessages(null)
        thread.quitSafely()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
