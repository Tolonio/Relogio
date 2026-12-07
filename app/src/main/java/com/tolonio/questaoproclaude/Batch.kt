package com.tolonio.questaoproclaude

import android.content.Context

/** Arquivos que chegaram em sequência e ainda não foram mandados pro Claude. */
object Batch {
    /** Depois desse tempo sem chegar nada, o próximo arquivo começa um lote novo. */
    private const val GAP_MS = 3 * 60 * 1000L

    @Synchronized
    fun get(c: Context): List<Item> =
        Prefs.batchRaw(c).split('\n').mapNotNull { if (it.isBlank()) null else Item.decode(it) }

    @Synchronized
    fun add(c: Context, item: Item): List<Item> {
        val now = System.currentTimeMillis()
        val cur = if (now - Prefs.batchTime(c) > GAP_MS) mutableListOf() else get(c).toMutableList()
        if (cur.none { it.path == item.path }) cur += item
        val kept = cur.takeLast(20)
        Prefs.setBatch(c, kept.joinToString("\n") { it.encode() }, now)
        return kept
    }

    @Synchronized
    fun clear(c: Context) = Prefs.setBatch(c, "", 0L)
}
