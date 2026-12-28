package com.folioedit.app.data

import android.content.Context
import com.folioedit.app.model.RecentDocument
import com.folioedit.app.model.ThemeMode
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Persists recently opened PDF metadata and user theme preferences locally with zero cloud dependencies.
 */
class RecentDocumentsRepository(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun loadRecentDocuments(): List<RecentDocument> {
        val raw = prefs.getString(KEY_RECENTS, null) ?: return emptyList()
        return try {
            json.decodeFromString<List<RecentDocument>>(raw)
                .sortedByDescending { it.lastModifiedMillis }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun upsertRecentDocument(document: RecentDocument): List<RecentDocument> {
        val existing = loadRecentDocuments().toMutableList()
        existing.removeAll { item ->
            item.id == document.id ||
                (document.uriString != null && item.uriString == document.uriString) ||
                (document.isSample && item.isSample)
        }
        existing.add(0, document)
        val trimmed = existing.take(MAX_RECENTS)
        saveList(trimmed)
        return trimmed
    }

    fun removeRecentDocument(id: String): List<RecentDocument> {
        val updated = loadRecentDocuments().filterNot { it.id == id }
        saveList(updated)
        return updated
    }

    fun loadThemeMode(): ThemeMode {
        val name = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name)
        return ThemeMode.entries.firstOrNull { it.name == name } ?: ThemeMode.SYSTEM
    }

    fun saveThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    private fun saveList(items: List<RecentDocument>) {
        prefs.edit().putString(KEY_RECENTS, json.encodeToString(items)).apply()
    }

    companion object {
        private const val PREFS_NAME = "folioedit_local_prefs"
        private const val KEY_RECENTS = "recent_documents_v1"
        private const val KEY_THEME_MODE = "theme_mode_v1"
        private const val MAX_RECENTS = 25
    }
}
