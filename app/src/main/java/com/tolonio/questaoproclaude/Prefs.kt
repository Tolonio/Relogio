package com.tolonio.questaoproclaude

import android.content.Context
import android.content.SharedPreferences

/** Configurações e estado guardados no celular. */
object Prefs {
    const val DEFAULT_PROMPT = "resolva"

    private fun p(c: Context): SharedPreferences =
        c.getSharedPreferences("qpc", Context.MODE_PRIVATE)

    fun enabled(c: Context) = p(c).getBoolean("enabled", false)
    fun setEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("enabled", v).apply()

    /** Abrir o Claude sozinho quando chegar arquivo (precisa de "mostrar sobre outros apps"). */
    fun autoOpen(c: Context) = p(c).getBoolean("auto_open", true)
    fun setAutoOpen(c: Context, v: Boolean) = p(c).edit().putBoolean("auto_open", v).apply()

    /** Apertar "enviar" no Claude sozinho (serviço de acessibilidade). */
    fun autoSend(c: Context) = p(c).getBoolean("auto_send", true)
    fun setAutoSend(c: Context, v: Boolean) = p(c).edit().putBoolean("auto_send", v).apply()

    /** Até quando (ms) o serviço de acessibilidade deve tentar apertar "enviar". */
    fun pendingSend(c: Context) = p(c).getLong("pending_send", 0L)
    fun pendingStart(c: Context) = p(c).getLong("pending_start", 0L)
    fun setPendingSend(c: Context, start: Long, until: Long) =
        p(c).edit().putLong("pending_start", start).putLong("pending_send", until).apply()

    fun source(c: Context, key: String, def: Boolean) = p(c).getBoolean("src_$key", def)
    fun setSource(c: Context, key: String, v: Boolean) = p(c).edit().putBoolean("src_$key", v).apply()

    fun prompt(c: Context): String =
        p(c).getString("prompt", DEFAULT_PROMPT)?.takeIf { it.isNotBlank() } ?: DEFAULT_PROMPT
    fun setPrompt(c: Context, v: String) = p(c).edit().putString("prompt", v).apply()

    /** Ids do MediaStore já avisados (para não avisar o mesmo arquivo duas vezes). */
    fun seen(c: Context): MutableList<String> =
        (p(c).getString("seen", "") ?: "").split(',').filter { it.isNotEmpty() }.toMutableList()
    fun setSeen(c: Context, ids: List<String>) =
        p(c).edit().putString("seen", ids.takeLast(400).joinToString(",")).apply()

    fun primed(c: Context) = p(c).getBoolean("primed", false)
    fun setPrimed(c: Context) = p(c).edit().putBoolean("primed", true).apply()

    // Lote: arquivos que chegaram juntos (ex.: várias fotos de uma prova) vão numa conversa só.
    fun batchRaw(c: Context): String = p(c).getString("batch", "") ?: ""
    fun batchTime(c: Context) = p(c).getLong("batch_time", 0L)
    fun setBatch(c: Context, raw: String, time: Long) =
        p(c).edit().putString("batch", raw).putLong("batch_time", time).apply()
}
