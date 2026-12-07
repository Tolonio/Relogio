package com.tolonio.questaoproclaude

import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/** Um arquivo encontrado no celular. */
data class Item(val id: Long, val path: String, val name: String, val mime: String) {
    fun encode() = "$id\t$path\t$name\t$mime"

    companion object {
        fun decode(s: String): Item? {
            val f = s.split('\t')
            if (f.size != 4) return null
            return Item(f[0].toLongOrNull() ?: return null, f[1], f[2], f[3])
        }
    }
}

/** De onde vêm os arquivos e como encontrá-los pelo MediaStore. */
object Files {
    class Source(val key: String, val label: String, val default: Boolean, val folders: List<String>)

    val SOURCES = listOf(
        Source(
            "whatsapp", "Fotos e documentos do WhatsApp", true, listOf(
                "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/",
                "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/",
                "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Images/",
                "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Documents/",
                "WhatsApp/Media/WhatsApp Images/",
                "WhatsApp/Media/WhatsApp Documents/",
            )
        ),
        // Qualquer pasta da câmera em DCIM (Camera, 100ANDRO, OpenCamera...). "%" = começa com.
        Source("camera", "Fotos tiradas com a câmera (galeria)", true, listOf("DCIM/%")),
        Source("download", "Pasta Downloads", true, listOf("Download/")),
        Source(
            "prints", "Prints de tela", false,
            listOf("Pictures/Screenshots/", "DCIM/Screenshots/")
        ),
    )

    private val EXTS = setOf(
        "jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp",
        "pdf", "txt", "md", "csv", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "py", "m", "c", "cpp", "java", "kt"
    )

    fun folders(c: Context): List<String> =
        SOURCES.filter { Prefs.source(c, it.key, it.default) }.flatMap { it.folders }

    fun accepted(name: String, mime: String): Boolean {
        if (name.startsWith(".")) return false
        if (mime.startsWith("image/") || mime == "application/pdf" || mime.startsWith("text/")) return true
        return name.substringAfterLast('.', "").lowercase() in EXTS
    }

    fun mimeOf(name: String, mime: String?): String {
        if (!mime.isNullOrBlank()) return mime
        return when (name.substringAfterLast('.', "").lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "pdf" -> "application/pdf"
            "txt", "md", "csv", "py", "m", "c", "cpp", "java", "kt" -> "text/plain"
            else -> "application/octet-stream"
        }
    }

    /**
     * Arquivos das pastas escolhidas adicionados/alterados desde [sinceSec] (segundos),
     * do mais antigo para o mais novo. Com [limit] e [newestFirst], serve para pegar o último.
     */
    fun query(c: Context, sinceSec: Long?, limit: Int = 200, newestFirst: Boolean = false): List<Item> {
        val folders = folders(c)
        if (folders.isEmpty()) return emptyList()
        val uri = MediaStore.Files.getContentUri("external")
        val proj = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DATA,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.MIME_TYPE,
        )
        // Caminho completo (coluna DATA): funciona do Android 8 ao 15.
        val root = Environment.getExternalStorageDirectory().absolutePath.trimEnd('/') + "/"
        val data = MediaStore.Files.FileColumns.DATA
        val args = ArrayList<String>()
        val sel = StringBuilder("(")
        sel.append(folders.joinToString(" OR ") { f ->
            if (f.endsWith("%")) {
                args += root + f
                "$data LIKE ?"
            } else {
                // só arquivos direto na pasta (ex.: não pega WhatsApp Images/Sent/)
                args += "$root$f%"
                args += "$root$f%/%"
                "($data LIKE ? AND $data NOT LIKE ?)"
            }
        }).append(")")
        // Prints ficam de fora da câmera, a não ser que a fonte "Prints" esteja ligada.
        if (folders.none { it.contains("Screenshots") }) sel.append(" AND $data NOT LIKE '%/Screenshots/%'")
        // Pastas ocultas (ex.: DCIM/.thumbnails) nunca entram.
        sel.append(" AND $data NOT LIKE '%/.%'")
        if (sinceSec != null) {
            sel.append(" AND (").append(MediaStore.Files.FileColumns.DATE_ADDED).append(" >= ? OR ")
                .append(MediaStore.Files.FileColumns.DATE_MODIFIED).append(" >= ?)")
            args += sinceSec.toString()
            args += sinceSec.toString()
        }
        val order = if (newestFirst) "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"
        else "${MediaStore.Files.FileColumns.DATE_ADDED} ASC"
        val out = ArrayList<Item>()
        try {
            c.contentResolver.query(uri, proj, sel.toString(), args.toTypedArray(), order)?.use { cur ->
                while (cur.moveToNext() && out.size < limit) {
                    val path = cur.getString(1) ?: continue
                    val name = cur.getString(2) ?: File(path).name
                    val mime = mimeOf(name, cur.getString(3))
                    if (!accepted(name, mime)) continue
                    if (!File(path).isFile) continue
                    out += Item(cur.getLong(0), path, name, mime)
                }
            }
        } catch (e: Exception) {
            // sem permissão ainda, ou MediaStore indisponível
        }
        return out
    }

    fun latest(c: Context): Item? = query(c, null, limit = 1, newestFirst = true).firstOrNull()
}
