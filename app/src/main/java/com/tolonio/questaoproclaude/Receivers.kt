package com.tolonio.questaoproclaude

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Religa o monitor depois de reiniciar o celular ou atualizar o app. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Prefs.enabled(context)) WatchService.start(context)
    }
}

/** Aviso dispensado: os próximos arquivos começam um lote novo. */
class DismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Batch.clear(context)
    }
}
