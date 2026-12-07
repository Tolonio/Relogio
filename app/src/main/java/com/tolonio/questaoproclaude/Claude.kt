package com.tolonio.questaoproclaude

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

/** Abre o app do Claude já com os arquivos anexados e o prompt ("resolva") no campo de texto. */
object Claude {
    const val PACKAGE = "com.anthropic.claude"

    fun installed(c: Context): Boolean = try {
        c.packageManager.getPackageInfo(PACKAGE, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    fun send(a: Activity, items: List<Item>) {
        val prompt = Prefs.prompt(a)
        val uris = ArrayList<Uri>()
        for (it in items) {
            try {
                uris += FileProvider.getUriForFile(a, "${a.packageName}.files", File(it.path))
            } catch (e: Exception) {
                // arquivo apagado ou fora do armazenamento principal
            }
        }
        if (uris.isEmpty()) {
            Toast.makeText(a, "Não consegui abrir o arquivo", Toast.LENGTH_LONG).show()
            return
        }

        // Cópia de segurança: se o Claude não preencher o texto sozinho, é só colar.
        try {
            a.getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("prompt", prompt))
        } catch (e: Exception) {
        }

        val mimes = items.map { it.mime }.distinct()
        val type = when {
            mimes.size == 1 -> mimes[0]
            mimes.all { it.startsWith("image/") } -> "image/*"
            else -> "*/*"
        }
        val i = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        i.type = type
        i.putExtra(Intent.EXTRA_TEXT, prompt)
        val clip = ClipData.newRawUri("", uris[0])
        for (k in 1 until uris.size) clip.addItem(ClipData.Item(uris[k]))
        i.clipData = clip
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)

        val now = System.currentTimeMillis()
        Prefs.setPendingSend(a, now, now + 60_000L)
        try {
            a.startActivity(Intent(i).setPackage(PACKAGE))
        } catch (e: ActivityNotFoundException) {
            Prefs.setPendingSend(a, 0L, 0L)
            Toast.makeText(a, "App do Claude não encontrado. Escolha onde mandar.", Toast.LENGTH_LONG).show()
            a.startActivity(Intent.createChooser(i, "Mandar para…").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
