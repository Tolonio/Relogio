package com.tolonio.devopcoes

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Serviço de acessibilidade que:
 *  - lê tudo que está na tela do relógio;
 *  - clica, rola, digita, volta, abre telas;
 *  - expõe isso num servidor HTTP simples na Wi-Fi (porta 8765), protegido por código.
 */
class ServicoRemoto : AccessibilityService() {

    companion object {
        const val PORTA = 8765
        @Volatile var instancia: ServicoRemoto? = null
        @Volatile var ultimoLog: String = ""

        fun token(ctx: Context): String {
            val sp = ctx.getSharedPreferences("cfg", Context.MODE_PRIVATE)
            var t = sp.getString("token", null)
            if (t == null) {
                t = (100000..999999).random().toString()
                sp.edit().putString("token", t).apply()
            }
            return t
        }
    }

    private var servidor: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    private var nos: List<AccessibilityNodeInfo> = emptyList()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instancia = this
        iniciarServidor()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        instancia = null
        try { servidor?.close() } catch (_: Exception) {}
        super.onDestroy()
    }

    // ------------------------------------------------------------ servidor

    private fun iniciarServidor() {
        if (servidor != null) return
        Thread {
            try {
                val ss = ServerSocket(PORTA)
                servidor = ss
                while (!ss.isClosed) {
                    val s = ss.accept()
                    pool.execute { atender(s) }
                }
            } catch (e: Exception) {
                ultimoLog = "Servidor parou: ${e.message}"
                servidor = null
            }
        }.start()
    }

    private fun atender(s: Socket) {
        s.use { sock ->
            try {
                sock.soTimeout = 15000
                val entrada = sock.getInputStream().bufferedReader()
                val linha = entrada.readLine() ?: return
                // descarta cabeçalhos
                while (true) { val h = entrada.readLine() ?: break; if (h.isEmpty()) break }
                val alvo = linha.split(" ").getOrElse(1) { "/" }
                val caminho = alvo.substringBefore("?")
                val q = parseQuery(alvo.substringAfter("?", ""))
                val out = sock.getOutputStream()

                if (caminho == "/ping") { responder(out, 200, "relogio-remoto ok"); return }
                if (q["k"] != token(this)) { responder(out, 403, "codigo errado (use ?k=CODIGO)"); return }

                ultimoLog = "$caminho ${q.filterKeys { it != "k" }}"
                if (caminho == "/print") {
                    val png = print()
                    if (png == null) responder(out, 500, "print nao suportado (precisa Android 11+)")
                    else responder(out, 200, png, "image/png")
                    return
                }
                responder(out, 200, comando(caminho, q))
            } catch (e: Exception) {
                try { responder(sock.getOutputStream(), 500, "erro: $e") } catch (_: Exception) {}
            }
        }
    }

    private fun parseQuery(qs: String): Map<String, String> =
        qs.split("&").filter { it.contains("=") }.associate {
            URLDecoder.decode(it.substringBefore("="), "UTF-8") to URLDecoder.decode(it.substringAfter("="), "UTF-8")
        }

    private fun responder(out: OutputStream, cod: Int, txt: String) =
        responder(out, cod, txt.toByteArray(Charsets.UTF_8), "text/plain; charset=utf-8")

    private fun responder(out: OutputStream, cod: Int, corpo: ByteArray, tipo: String) {
        val cab = "HTTP/1.1 $cod OK\r\nContent-Type: $tipo\r\nContent-Length: ${corpo.size}\r\n" +
            "Access-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n"
        out.write(cab.toByteArray())
        out.write(corpo)
        out.flush()
    }

    // ------------------------------------------------------------ comandos

    private fun comando(c: String, q: Map<String, String>): String {
        val espera = q["espera"]?.toLongOrNull() ?: 800L
        fun depois(msg: String): String { Thread.sleep(espera); return msg + "\n\n" + tela() }

        return when (c) {
            "/", "/ajuda" -> ajuda()
            "/tela" -> tela()
            "/info" -> info()
            "/clicar" -> depois(clicar(q, longo = false))
            "/longo" -> depois(clicar(q, longo = true))
            "/toque7" -> {
                var r = ""
                repeat(q["vezes"]?.toIntOrNull() ?: 7) { r = clicar(q, false); Thread.sleep(250) }
                depois("toquei ${q["vezes"] ?: 7}x: $r")
            }
            "/rolar" -> depois(rolar(q["dir"] ?: "baixo"))
            "/voltar" -> depois("voltar: " + performGlobalAction(GLOBAL_ACTION_BACK))
            "/inicio" -> depois("inicio: " + performGlobalAction(GLOBAL_ACTION_HOME))
            "/recentes" -> depois("recentes: " + performGlobalAction(GLOBAL_ACTION_RECENTS))
            "/notificacoes" -> depois("notif: " + performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS))
            "/rapido" -> depois("config rapida: " + performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS))
            "/digitar" -> depois(digitar(q))
            "/abrir" -> depois(abrir(q))
            "/telas" -> telas(q["filtro"] ?: "")
            "/apps" -> apps()
            else -> "comando desconhecido: $c\n\n" + ajuda()
        }
    }

    private fun ajuda() = """
        Relógio Remoto — comandos (todos com ?k=CODIGO):
        /tela                      lê tudo da tela (lista numerada [n])
        /clicar?n=5                clica no item [5] da última /tela
        /clicar?texto=Sobre        clica no 1º item que contém o texto
        /clicar?x=120&y=200        toque na coordenada
        /longo?n=5                 toque longo
        /toque7?texto=Versão       toca 7x (liberar modo desenvolvedor)
        /rolar?dir=baixo|cima|esq|dir
        /voltar  /inicio  /recentes  /notificacoes  /rapido
        /digitar?n=3&texto=abc     escreve num campo
        /abrir?comp=pacote/classe  |  /abrir?acao=android.settings.SETTINGS  |  /abrir?pacote=com.x
        /telas?filtro=develop      procura telas internas pelo nome
        /apps                      lista apps instalados
        /info                      modelo, Android, modo dev, ADB
        /print                     captura de tela PNG (Android 11+)
        (&espera=ms ajusta a espera antes de reler a tela)
    """.trimIndent()

    // ---- leitura

    private fun tela(): String {
        val lista = ArrayList<AccessibilityNodeInfo>()
        val sb = StringBuilder()
        val janelas = try { windows } catch (e: Exception) { emptyList() }
        val raizes = if (janelas.isNotEmpty()) janelas.mapNotNull { it.root } else listOfNotNull(rootInActiveWindow)
        for (r in raizes) {
            sb.append("=== janela: ${r.packageName} ===\n")
            percorrer(r, 0, lista, sb)
        }
        nos = lista
        if (lista.isEmpty()) sb.append("(nada lido — tela apagada ou sem permissão)\n")
        return sb.toString()
    }

    private fun percorrer(n: AccessibilityNodeInfo, nivel: Int, lista: MutableList<AccessibilityNodeInfo>, sb: StringBuilder) {
        val txt = n.text?.toString()?.replace("\n", " ")
        val desc = n.contentDescription?.toString()?.replace("\n", " ")
        val id = n.viewIdResourceName?.substringAfter(":id/")
        val util = !txt.isNullOrBlank() || !desc.isNullOrBlank() || n.isClickable || n.isScrollable ||
            n.isCheckable || n.isEditable
        if (util) {
            val idx = lista.size
            lista.add(n)
            val r = Rect(); n.getBoundsInScreen(r)
            val flags = buildList {
                if (n.isClickable) add("clicável")
                if (n.isLongClickable) add("longo")
                if (n.isScrollable) add("rola")
                if (n.isCheckable) add(if (n.isChecked) "LIGADO" else "desligado")
                if (n.isEditable) add("campo")
                if (!n.isEnabled) add("inativo")
            }.joinToString(",")
            sb.append("  ".repeat(minOf(nivel, 8)))
                .append("[$idx] ")
                .append(n.className?.toString()?.substringAfterLast('.') ?: "?")
            if (!txt.isNullOrBlank()) sb.append(" \"").append(txt).append("\"")
            if (!desc.isNullOrBlank() && desc != txt) sb.append(" desc=\"").append(desc).append("\"")
            if (id != null) sb.append(" id=").append(id)
            if (flags.isNotEmpty()) sb.append(" {").append(flags).append("}")
            sb.append(" @").append(r.centerX()).append(",").append(r.centerY()).append("\n")
        }
        for (i in 0 until n.childCount) {
            val f = n.getChild(i) ?: continue
            percorrer(f, nivel + 1, lista, sb)
        }
    }

    // ---- ações

    private fun acharNo(q: Map<String, String>): AccessibilityNodeInfo? {
        q["n"]?.toIntOrNull()?.let { return nos.getOrNull(it) }
        val t = q["texto"]?.lowercase() ?: return null
        tela()
        return nos.firstOrNull { (it.text?.toString() ?: "").lowercase() == t || (it.contentDescription?.toString() ?: "").lowercase() == t }
            ?: nos.firstOrNull {
                (it.text?.toString() ?: "").lowercase().contains(t) ||
                    (it.contentDescription?.toString() ?: "").lowercase().contains(t)
            }
    }

    private fun clicar(q: Map<String, String>, longo: Boolean): String {
        val x = q["x"]?.toFloatOrNull(); val y = q["y"]?.toFloatOrNull()
        if (x != null && y != null) return "toque em $x,$y: " + gesto(x, y, x, y, if (longo) 800 else 60)

        val no = acharNo(q) ?: return "não achei o item (${q["n"] ?: q["texto"]})"
        val acao = if (longo) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK
        var alvo: AccessibilityNodeInfo? = no
        while (alvo != null) {
            if ((if (longo) alvo.isLongClickable else alvo.isClickable) && alvo.performAction(acao))
                return "cliquei em \"${no.text ?: no.contentDescription ?: no.className}\""
            alvo = alvo.parent
        }
        // nada clicável: toca no centro do item
        val r = Rect(); no.getBoundsInScreen(r)
        return "toque no centro de \"${no.text ?: no.contentDescription}\": " +
            gesto(r.exactCenterX(), r.exactCenterY(), r.exactCenterX(), r.exactCenterY(), if (longo) 800 else 60)
    }

    private fun rolar(dir: String): String {
        // tenta a ação de rolagem do próprio item
        val rolavel = nos.firstOrNull { it.isScrollable } ?: run { tela(); nos.firstOrNull { it.isScrollable } }
        val acao = when (dir) {
            "cima", "esq" -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            else -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        }
        if ((dir == "baixo" || dir == "cima") && rolavel?.performAction(acao) == true) return "rolei $dir"
        // senão, arrasta o dedo
        val m = resources.displayMetrics
        val w = m.widthPixels.toFloat(); val h = m.heightPixels.toFloat()
        val ok = when (dir) {
            "cima" -> gesto(w / 2, h * 0.3f, w / 2, h * 0.8f, 350)
            "esq" -> gesto(w * 0.2f, h / 2, w * 0.85f, h / 2, 300)
            "dir" -> gesto(w * 0.85f, h / 2, w * 0.15f, h / 2, 300)
            else -> gesto(w / 2, h * 0.8f, w / 2, h * 0.3f, 350)
        }
        return "arrastei $dir: $ok"
    }

    private fun gesto(x1: Float, y1: Float, x2: Float, y2: Float, dur: Long): Boolean {
        if (Build.VERSION.SDK_INT < 24) return false
        val p = Path(); p.moveTo(x1, y1); p.lineTo(x2, y2)
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, dur)).build()
        val trava = CountDownLatch(1)
        var ok = false
        dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { ok = true; trava.countDown() }
            override fun onCancelled(d: GestureDescription?) { trava.countDown() }
        }, null)
        trava.await(3, TimeUnit.SECONDS)
        return ok
    }

    private fun digitar(q: Map<String, String>): String {
        val no = acharNo(q) ?: nos.firstOrNull { it.isEditable } ?: return "não achei campo"
        val b = Bundle()
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, q["texto"] ?: "")
        return "digitar: " + no.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
    }

    private fun abrir(q: Map<String, String>): String {
        val i = when {
            q["comp"] != null -> Intent().setComponent(ComponentName.unflattenFromString(q["comp"]!!))
            q["acao"] != null -> Intent(q["acao"])
            q["pacote"] != null -> packageManager.getLaunchIntentForPackage(q["pacote"]!!) ?: return "pacote sem tela inicial"
            else -> return "use comp=, acao= ou pacote="
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try { startActivity(i); "abri ${q.filterKeys { it != "k" }}" } catch (e: Exception) { "não abriu: $e" }
    }

    // ---- informações

    private fun info(): String {
        fun g(n: String) = try { Settings.Global.getInt(contentResolver, n, -1) } catch (e: Exception) { -1 }
        val m = resources.displayMetrics
        return "Modelo: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})\n" +
            "Android ${Build.VERSION.RELEASE} API ${Build.VERSION.SDK_INT}\nBuild: ${Build.DISPLAY}\n" +
            "Tela: ${m.widthPixels}x${m.heightPixels}\n" +
            "Modo desenvolvedor: ${g(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)}  ADB: ${g(Settings.Global.ADB_ENABLED)}\n" +
            "Último comando: $ultimoLog"
    }

    private fun telas(filtro: String): String {
        val f = filtro.lowercase()
        val sb = StringBuilder()
        @Suppress("DEPRECATION")
        val pacotes = packageManager.getInstalledPackages(0)
        for (p in pacotes) {
            val acts = try {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(p.packageName, android.content.pm.PackageManager.GET_ACTIVITIES).activities
            } catch (e: Exception) { null } ?: continue
            for (a in acts) {
                val rot = try { a.loadLabel(packageManager).toString() } catch (e: Exception) { "" }
                if (f.isEmpty() || a.name.lowercase().contains(f) || rot.lowercase().contains(f) || p.packageName.lowercase().contains(f))
                    sb.append("${a.packageName}/${a.name}  \"$rot\"${if (a.exported) "" else " (protegida)"}\n")
            }
        }
        return if (sb.isEmpty()) "nenhuma tela com \"$filtro\"" else sb.toString()
    }

    private fun apps(): String {
        @Suppress("DEPRECATION")
        return packageManager.getInstalledApplications(0).joinToString("\n") {
            "${it.packageName}  \"${it.loadLabel(packageManager)}\""
        }
    }

    private fun print(): ByteArray? {
        if (Build.VERSION.SDK_INT < 30) return null
        val trava = CountDownLatch(1)
        var png: ByteArray? = null
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(r: ScreenshotResult) {
                try {
                    val hw = Bitmap.wrapHardwareBuffer(r.hardwareBuffer, r.colorSpace)
                    val bmp = hw?.copy(Bitmap.Config.ARGB_8888, false)
                    val bos = ByteArrayOutputStream()
                    bmp?.compress(Bitmap.CompressFormat.PNG, 100, bos)
                    png = bos.toByteArray()
                    r.hardwareBuffer.close()
                } catch (_: Exception) {}
                trava.countDown()
            }
            override fun onFailure(code: Int) { trava.countDown() }
        })
        trava.await(5, TimeUnit.SECONDS)
        return png
    }
}
