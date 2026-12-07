package com.tolonio.questaoproclaude

import android.app.Activity
import android.os.Bundle
import android.widget.Toast

/** Tela invisível aberta pelo aviso/bloco: manda os arquivos pro Claude e fecha. */
class SendActivity : Activity() {
    companion object {
        const val EXTRA_MODE = "mode"
        /** Todos os arquivos do lote atual (ou o último arquivo, se o lote estiver vazio). */
        const val MODE_BATCH = "batch"
        /** Só o arquivo mais recente do lote. */
        const val MODE_LAST = "last"
        /** O arquivo mais recente das pastas, mesmo que já avisado. */
        const val MODE_LATEST = "latest"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_BATCH
        val batch = Batch.get(this)
        val items = when {
            mode == MODE_LAST && batch.isNotEmpty() -> listOf(batch.last())
            mode != MODE_LATEST && batch.isNotEmpty() -> batch
            else -> listOfNotNull(Files.latest(this))
        }
        Batch.clear(this)
        Notifs.cancelNew(this)
        if (items.isEmpty()) {
            Toast.makeText(this, "Nenhum arquivo encontrado nas pastas escolhidas", Toast.LENGTH_LONG).show()
        } else {
            Claude.send(this, items)
        }
        finish()
    }
}
