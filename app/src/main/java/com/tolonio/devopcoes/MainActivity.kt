package com.tolonio.devopcoes

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Procura dentro do relógio todas as telas (activities) que podem ser as
 * "Opções do desenvolvedor" ou a tela "Sobre" (onde se toca 7x no número da versão),
 * e mostra só as que realmente existem, como botões.
 */
class MainActivity : Activity() {

    private lateinit var lista: LinearLayout
    private lateinit var status: TextView

    // Palavras que indicam tela de desenvolvedor
    private val chavesDev = listOf(
        "develop", "devopt", "dev_opt", "devsetting", "dev_setting", "developer",
        "adb", "usbdebug", "usb_debug", "debug", "wirelessdebug", "desenvolv"
    )

    // Palavras que indicam tela "Sobre" / número da versão
    private val chavesSobre = listOf(
        "deviceinfo", "device_info", "mydeviceinfo", "aboutphone", "about_phone",
        "aboutwatch", "about_watch", "about", "buildnumber", "build_number",
        "firmware", "softwareinfo", "systeminfo", "version", "sobre"
    )

    // Nomes conhecidos (vários fabricantes / Wear OS / Android puro)
    private val conhecidas = listOf(
        "com.android.settings/.Settings\$DevelopmentSettingsDashboardActivity",
        "com.android.settings/.Settings\$DevelopmentSettingsActivity",
        "com.android.settings/.DevelopmentSettings",
        "com.android.settings/.development.DevelopmentSettingsDashboardActivity",
        "com.android.settings/.SubSettings",
        "com.google.android.apps.wearable.settings/com.google.android.clockwork.settings.DeveloperOptionsActivity",
        "com.google.android.apps.wearable.settings/.DeveloperOptionsActivity",
        "com.mobvoi.ticwear.settings/.DeveloperOptionsActivity",
        "com.android.settings/.Settings\$MyDeviceInfoActivity",
        "com.android.settings/.Settings\$DeviceInfoSettingsActivity",
        "com.android.settings/.DeviceInfoSettings",
        "com.android.settings/.Settings\$FirmwareVersionActivity"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dp = resources.displayMetrics.density
        val pad = (22 * dp).toInt()

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Color.BLACK)
        lista = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad * 2)
        }
        scroll.addView(lista)
        setContentView(scroll)

        titulo("Relógio Remoto")
        remoto = texto("", 15f, Color.parseColor("#80D8FF"))
        botao("1) Ligar acesso (Acessibilidade)", Color.parseColor("#6A1B9A")) {
            tentar(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        botao("Se bloqueado: Info do app (⋮ > Permitir config. restritas)", Color.parseColor("#4A148C"), 12f) {
            tentar(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName")))
        }
        status = texto("", 13f, Color.LTGRAY)
        atualizarStatus()
        erroView = texto("", 11f, Color.parseColor("#FF8A80"))

        botao("Atalho oficial do Android", Color.parseColor("#1565C0")) {
            tentar(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        }
        botao("Abrir 'Sobre' (tocar 7x na versão)", Color.parseColor("#2E7D32")) {
            tentar(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
        }
        botao("Procurar de novo", Color.DKGRAY) { procurar() }

        procurar()
    }

    override fun onResume() {
        super.onResume()
        if (::status.isInitialized) atualizarStatus()
    }

    private lateinit var remoto: TextView

    private fun ipWifi(): String = try {
        java.net.NetworkInterface.getNetworkInterfaces().toList()
            .flatMap { it.inetAddresses.toList() }
            .filter { !it.isLoopbackAddress && it is java.net.Inet4Address }
            .joinToString(" / ") { it.hostAddress ?: "" }.ifEmpty { "sem Wi-Fi" }
    } catch (e: Exception) { "?" }

    private fun atualizarStatus() {
        val ligado = ServicoRemoto.instancia != null
        remoto.text = (if (ligado) "✅ LIGADO" else "❌ desligado — toque no botão 1") +
            "\nIP: ${ipWifi()}  porta ${ServicoRemoto.PORTA}\nCódigo: ${ServicoRemoto.token(this)}"
        val dev = lerGlobal(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)
        val adb = lerGlobal(Settings.Global.ADB_ENABLED)
        status.text = "Modo dev: ${sn(dev)}  |  Depuração USB/ADB: ${sn(adb)}\n" +
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}"
    }

    private fun lerGlobal(nome: String): Int =
        try { Settings.Global.getInt(contentResolver, nome, -1) } catch (e: Exception) { -1 }

    private fun sn(v: Int) = when (v) { 1 -> "LIGADO"; 0 -> "desligado"; else -> "?" }

    // ------------------------------------------------------------------ busca

    private data class Achado(val comp: ComponentName, val rotulo: String, val exportada: Boolean, val tipo: Int)

    private var inicioResultados = -1

    private fun procurar() {
        if (inicioResultados >= 0) lista.removeViews(inicioResultados, lista.childCount - inicioResultados)
        inicioResultados = lista.childCount

        val pm = packageManager
        val achados = LinkedHashMap<String, Achado>()

        // 1) Quem responde aos atalhos oficiais
        for (acao in listOf(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, Settings.ACTION_DEVICE_INFO_SETTINGS,
                "com.android.settings.APPLICATION_DEVELOPMENT_SETTINGS", "android.settings.DEVELOPMENT_SETTINGS")) {
            val res = try { pm.queryIntentActivities(Intent(acao), 0) } catch (e: Exception) { emptyList() }
            for (r in res) adicionar(achados, r.activityInfo, if (acao.contains("DEVICE_INFO")) 1 else 0)
        }

        // 2) Nomes conhecidos que existem neste relógio
        for (c in conhecidas) {
            val comp = ComponentName.unflattenFromString(c) ?: continue
            try {
                val ai = pm.getActivityInfo(comp, 0)
                adicionar(achados, ai, if (c.contains("Info") || c.contains("Firmware")) 1 else 0)
            } catch (_: Exception) { }
        }

        // 3) Varredura de TODAS as activities de TODOS os apps
        var totalApps = 0
        var totalTelas = 0
        val pacotes = try {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(PackageManager.GET_ACTIVITIES or PackageManager.MATCH_DISABLED_COMPONENTS)
        } catch (e: Exception) {
            // Alguns apps têm activities demais; faz pacote por pacote
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0).mapNotNull {
                try {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(it.packageName, PackageManager.GET_ACTIVITIES or PackageManager.MATCH_DISABLED_COMPONENTS)
                } catch (_: Exception) { null }
            }
        }
        for (p in pacotes) {
            totalApps++
            val acts = p.activities ?: continue
            for (a in acts) {
                totalTelas++
                val nome = (a.name + " " + rotulo(a)).lowercase().replace(" ", "")
                val tipo = when {
                    chavesDev.any { nome.contains(it) } -> 0
                    chavesSobre.any { nome.contains(it) } && p.packageName.contains("setting", true) -> 1
                    else -> -1
                }
                if (tipo >= 0) adicionar(achados, a, tipo)
            }
        }

        val ordenados = achados.values.sortedWith(compareBy({ it.tipo }, { !it.exportada }, { it.rotulo }))
        texto("Varri $totalApps apps e $totalTelas telas.\nAchei ${ordenados.size} telas candidatas:", 13f, Color.WHITE)

        var tipoAtual = -1
        for (a in ordenados) {
            if (a.tipo != tipoAtual) {
                tipoAtual = a.tipo
                texto(if (a.tipo == 0) "— Desenvolvedor —" else "— Sobre / versão —", 15f, Color.parseColor("#FFB300"))
            }
            val cor = if (a.exportada) Color.parseColor("#37474F") else Color.parseColor("#4E342E")
            val trava = if (a.exportada) "" else " 🔒"
            botao("${a.rotulo}$trava\n${a.comp.packageName}\n${a.comp.className.substringAfterLast('.')}", cor, 12f) {
                tentar(Intent().setComponent(a.comp).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        if (ordenados.isEmpty()) texto("Nenhuma tela encontrada.", 14f, Color.RED)
        texto("🔒 = tela protegida (o sistema pode bloquear, mas vale tentar).", 11f, Color.GRAY)
    }

    private fun adicionar(mapa: MutableMap<String, Achado>, ai: ActivityInfo, tipo: Int) {
        val comp = ComponentName(ai.packageName, ai.name)
        val chave = comp.flattenToString()
        val existente = mapa[chave]
        if (existente == null || tipo < existente.tipo) {
            mapa[chave] = Achado(comp, rotulo(ai), ai.exported, tipo)
        }
    }

    private fun rotulo(ai: ActivityInfo): String =
        try { ai.loadLabel(packageManager).toString() } catch (e: Exception) { ai.name.substringAfterLast('.') }

    // --------------------------------------------------------------- abrir

    private fun tentar(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            val msg = "Não abriu: ${e.javaClass.simpleName}\n${e.message ?: ""}"
            mostrarErro(msg)
        }
    }

    private var erroView: TextView? = null
    private fun mostrarErro(msg: String) {
        erroView?.text = msg
        (lista.parent as? ScrollView)?.smoothScrollTo(0, 0)
    }

    // ----------------------------------------------------------------- UI

    private fun titulo(t: String) = texto(t, 20f, Color.WHITE).apply {
        typeface = Typeface.DEFAULT_BOLD
    }

    private fun texto(t: String, tam: Float, cor: Int): TextView {
        val tv = TextView(this)
        tv.text = t
        tv.textSize = tam
        tv.setTextColor(cor)
        tv.gravity = Gravity.CENTER
        tv.setPadding(0, 8, 0, 8)
        lista.addView(tv)
        return tv
    }

    private fun botao(t: String, cor: Int, tam: Float = 14f, acao: () -> Unit) {
        val b = Button(this)
        b.text = t
        b.isAllCaps = false
        b.textSize = tam
        b.setTextColor(Color.WHITE)
        b.setBackgroundColor(cor)
        b.setOnClickListener(View.OnClickListener { acao() })
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.setMargins(0, 6, 0, 6)
        lista.addView(b, lp)
    }
}
