package com.qishui.watch.state

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

object SearchHistoryStore {
    private const val PREF_NAME = "qishui_search_history"
    private const val KEY_HISTORY = "keywords"
    private const val MAX_ITEMS = 10

    private val _history = MutableStateFlow<List<String>>(emptyList())
    val history: StateFlow<List<String>> = _history.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        val ctx = context.applicationContext
        if (appContext != null) return
        appContext = ctx
        val raw = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getString(KEY_HISTORY, null)
        if (!raw.isNullOrBlank()) {
            val arr = runCatching { JSONArray(raw) }.getOrNull()
            if (arr != null) {
                val items = ArrayList<String>(arr.length())
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i, "").trim()
                    if (v.isNotEmpty()) items.add(v)
                }
                _history.value = items
            }
        }
    }

    fun record(keyword: String) {
        val clean = keyword.trim()
        if (clean.isEmpty()) return
        val updated = (listOf(clean) + _history.value.filterNot { it.equals(clean, ignoreCase = true) }).take(MAX_ITEMS)
        _history.value = updated
        persist(updated)
    }

    fun clear() {
        _history.value = emptyList()
        persist(emptyList())
    }

    private fun persist(items: List<String>) {
        val ctx = appContext ?: return
        val arr = JSONArray()
        for (item in items) arr.put(item)
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_HISTORY, arr.toString())
            .apply()
    }
}
