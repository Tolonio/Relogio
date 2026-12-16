package com.tolonio.devopcoes

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tela inicial (launcher) simples: mostra só Claude, WhatsApp, Configurações
 * e o Relógio Remoto. Pode ser definida como tela inicial padrão do relógio.
 */
class LauncherActivity : Activity() {

    private lateinit var relogio: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val tique = object : Runnable {
        override fun run() {
            relogio.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            handler.postDelayed(this, 10_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dp = resources.displayMetrics.density
        val pad = (16 * dp).toInt()

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Color.BLACK)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad * 2)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        scroll.addView(col)
        setContentView(scroll)

        relogio = TextView(this).apply {
            textSize = 34f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, (6 * dp).toInt(), 0, (14 * dp).toInt())
        }
        col.addView(relogio)

        botao(col, "Claude", Color.parseColor("#C96442")) { abrirPacote("com.anthropic.claude") }
        botao(col, "WhatsApp", Color.parseColor("#1F7A3D")) { abrirPacote("com.whatsapp") }
        botao(col, "Configurações", Color.parseColor("#37474F")) {
            try { startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (e: Exception) { abrirPacote("com.android.settings") }
        }
        botao(col, "Relógio Remoto", Color.parseColor("#4A148C")) {
            try { startActivity(Intent(this, MainActivity::class.java)) } catch (_: Exception) {}
        }
    }

    override fun onResume() {
        super.onResume()
        tique.run()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tique)
    }

    // Sendo launcher, o botão "voltar"/home não deve sair da tela inicial.
    override fun onBackPressed() { /* nada: esta é a tela inicial */ }

    private fun abrirPacote(pkg: String) {
        val i = packageManager.getLaunchIntentForPackage(pkg)
        if (i != null) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        } else {
            val tv = TextView(this)
            tv.text = "Não encontrei: $pkg"
            tv.setTextColor(Color.parseColor("#FF8A80"))
        }
    }

    private fun botao(col: LinearLayout, texto: String, cor: Int, acao: () -> Unit) {
        val dp = resources.displayMetrics.density
        val b = Button(this)
        b.text = texto
        b.isAllCaps = false
        b.textSize = 19f
        b.setTextColor(Color.WHITE)
        b.setBackgroundColor(cor)
        b.setOnClickListener(View.OnClickListener { acao() })
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            (62 * dp).toInt()
        )
        lp.setMargins(0, (6 * dp).toInt(), 0, (6 * dp).toInt())
        col.addView(b, lp)
    }
}
