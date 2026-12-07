package com.tolonio.questaoproclaude

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Serviço de acessibilidade: logo depois que o app abre o Claude com os anexos,
 * preenche o prompt (se o campo estiver vazio) e aperta "enviar".
 * Só age no app do Claude e só durante 60 s depois de um envio feito por este app.
 */
class AutoSendService : AccessibilityService() {
    companion object {
        /** Tempo mínimo depois de abrir o Claude, para os anexos carregarem. */
        private const val MIN_WAIT_MS = 3_000L
        private const val TICK_MS = 700L

        fun enabled(c: Context): Boolean {
            val me = ComponentName(c, AutoSendService::class.java).flattenToString()
            val list = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
            return list.split(':').any { it.equals(me, true) }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            if (tryAct()) handler.postDelayed(this, TICK_MS)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.packageName?.toString() != Claude.PACKAGE) return
        if (!active()) return
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    override fun onInterrupt() {}

    private fun active(): Boolean =
        Prefs.autoSend(this) && System.currentTimeMillis() < Prefs.pendingSend(this)

    /** Retorna true se ainda deve tentar de novo. */
    private fun tryAct(): Boolean {
        if (!active()) return false
        val root = rootInActiveWindow ?: return true
        if (root.packageName?.toString() != Claude.PACKAGE) return true

        // Preenche o prompt se o Claude não preencheu sozinho.
        val prompt = Prefs.prompt(this)
        val input = find(root) { it.isEditable }
        if (input != null) {
            val txt = input.text?.toString()?.trim() ?: ""
            val hint = if (android.os.Build.VERSION.SDK_INT >= 26) input.hintText?.toString()?.trim() ?: "" else ""
            if (txt.isEmpty() || txt == hint) {
                val args = Bundle()
                args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, prompt)
                input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                return true
            }
        }

        if (System.currentTimeMillis() - Prefs.pendingStart(this) < MIN_WAIT_MS) return true
        // Ainda carregando anexo?
        if (find(root) { it.className?.toString()?.contains("ProgressBar") == true && it.isVisibleToUser } != null) return true

        val send = find(root) { isSendButton(it) } ?: return true
        if (!send.isEnabled) return true
        var n: AccessibilityNodeInfo? = send
        while (n != null && !n.isClickable) n = n.parent
        if (n?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) {
            Prefs.setPendingSend(this, 0L, 0L)
            return false
        }
        return true
    }

    private fun isSendButton(n: AccessibilityNodeInfo): Boolean {
        if (n.isEditable) return false
        val desc = (n.contentDescription ?: "").toString().lowercase()
        val text = (n.text ?: "").toString().lowercase()
        val id = (n.viewIdResourceName ?: "").lowercase()
        val words = listOf("send", "enviar")
        return words.any { w -> desc == w || desc.startsWith("$w ") || text == w || id.contains(w) } ||
            desc.contains("send message") || desc.contains("enviar mensagem")
    }

    private fun find(n: AccessibilityNodeInfo?, pred: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (n == null) return null
        if (pred(n)) return n
        for (i in 0 until n.childCount) {
            val r = find(n.getChild(i), pred)
            if (r != null) return r
        }
        return null
    }
}
