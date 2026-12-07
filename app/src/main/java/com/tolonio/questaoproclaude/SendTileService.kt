package com.tolonio.questaoproclaude

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Bloco no centro de controle: manda o lote atual (ou o último arquivo) pro Claude. */
class SendTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(Notifs.sendIntent(this, SendActivity.MODE_BATCH, 20))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(
                Intent(this, SendActivity::class.java)
                    .putExtra(SendActivity.EXTRA_MODE, SendActivity.MODE_BATCH)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
