package com.slesdrafts.slengine.engine

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

/** Explicit allowlisted preference transaction. No caller-controlled preference names or keys. */
internal class LocalBackupPreferences private constructor(private val groups: List<Group>) {
    private class Group(val prefs: SharedPreferences, val keys: Set<String>, val next: Map<String, Any>) {
        val previous = prefs.all.filterKeys { it in keys }.mapNotNull { (k, v) ->
            v?.let { k to (if (v is Set<*>) v.toSet() else v) }
        }.toMap()

        fun replace(values: Map<String, Any>): Boolean =
            runCatching {
                prefs.edit().apply {
                    keys.forEach { remove(it) }
                    values.forEach { (key, value) ->
                        check(key in keys)
                        when (value) {
                            is String -> putString(key, value)
                            is Boolean -> putBoolean(key, value)
                            is Float -> putFloat(key, value)
                            is Int -> putInt(key, value)
                            is Long -> putLong(key, value)
                            is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
                            else -> error("Unsupported preference")
                        }
                    }
                }.commit()
            }.getOrDefault(false)
    }

    fun apply(): Boolean {
        for (group in groups) if (!group.replace(group.next)) {
            rollback()
            return false
        }
        return true
    }

    fun rollback(): Boolean {
        // Attempt every group even after a write failure.
        return groups.map { it.replace(it.previous) }.all { it }
    }

    companion object {
        /** [data] is already parsed and validated; no automatic consent or secret restoration. */
        fun prepare(context: Context, data: LocalBackup.Data): LocalBackupPreferences {
            fun group(name: String, keys: Set<String>, next: Map<String, Any>) =
                Group(context.getSharedPreferences(name, Context.MODE_PRIVATE), keys, next)
            return LocalBackupPreferences(listOf(
                group("slengine_settings", setOf("json"),
                    mapOf("json" to SettingsJson.encode(data.settings).toString())),
                group("slengine_archive", setOf("drafts","comfort"),
                    mapOf("drafts" to JSONArray(data.drafts.map { it.toJson() }).toString(), "comfort" to data.comfort)),
                group("slengine_hud", LocalBackup.hudKeys, data.hud),
                group("frost_appearance", setOf("wallpaper_accent"), mapOf("wallpaper_accent" to data.wallpaper))
            ))
        }
    }
}
