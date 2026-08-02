package com.ymp3.downloader.util

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class SavedFolder(val uri: String, val name: String)

class FolderStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun list(): List<SavedFolder> {
        val raw = prefs.getString(KEY_FOLDERS, null) ?: return emptyList()
        val array = JSONArray(raw)
        return (0 until array.length()).map { i ->
            val obj = array.getJSONObject(i)
            SavedFolder(obj.getString("uri"), obj.getString("name"))
        }
    }

    fun add(folder: SavedFolder) {
        val updated = listOf(folder) + list().filterNot { it.uri == folder.uri }
        save(updated)
    }

    private fun save(folders: List<SavedFolder>) {
        val array = JSONArray()
        folders.forEach { folder ->
            array.put(
                JSONObject().apply {
                    put("uri", folder.uri)
                    put("name", folder.name)
                }
            )
        }
        prefs.edit().putString(KEY_FOLDERS, array.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "ymp3_folders"
        private const val KEY_FOLDERS = "saved_folders"
    }
}
