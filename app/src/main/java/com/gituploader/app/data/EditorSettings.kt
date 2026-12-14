package com.gituploader.app.data

import android.content.Context

data class EditorSettings(
    val theme: String = "auto",
    val fontSize: Int = 13,
    val wrap: Boolean = false,
    val tabSize: Int = 4,
    val lineNumbers: Boolean = true,
    val autoPair: Boolean = true,
    val symbolBar: Boolean = true,
    val minimap: Boolean = false,
    val indentGuides: Boolean = true,
    val bracketColors: Boolean = true,
    val showProblems: Boolean = true
)

/** App-wide preferences (not editor related). */
data class AppSettings(
    val appTheme: String = "system",
    val repoSort: String = "commit",
    val repoFilter: String = "all",
    val favorites: Set<Long> = emptySet(),
    val updateRepo: String = "",
    val fileSort: String = "name",
    val notifications: Boolean = false,
    val language: String = "system",
    val appLock: Boolean = false
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("editor_settings", Context.MODE_PRIVATE)

    fun load(): EditorSettings = EditorSettings(
        theme = prefs.getString("theme", "auto") ?: "auto",
        fontSize = prefs.getInt("fontSize", 13).coerceIn(8, 28),
        wrap = prefs.getBoolean("wrap", false),
        tabSize = prefs.getInt("tabSize", 4).coerceIn(1, 8),
        lineNumbers = prefs.getBoolean("lineNumbers", true),
        autoPair = prefs.getBoolean("autoPair", true),
        symbolBar = prefs.getBoolean("symbolBar", true),
        minimap = prefs.getBoolean("minimap", false),
        indentGuides = prefs.getBoolean("indentGuides", true),
        bracketColors = prefs.getBoolean("bracketColors", true),
        showProblems = prefs.getBoolean("showProblems", true)
    )

    fun save(s: EditorSettings) {
        prefs.edit()
            .putString("theme", s.theme).putInt("fontSize", s.fontSize).putBoolean("wrap", s.wrap)
            .putInt("tabSize", s.tabSize).putBoolean("lineNumbers", s.lineNumbers)
            .putBoolean("autoPair", s.autoPair).putBoolean("symbolBar", s.symbolBar)
            .putBoolean("minimap", s.minimap).putBoolean("indentGuides", s.indentGuides).putBoolean("bracketColors", s.bracketColors).putBoolean("showProblems", s.showProblems).apply()
    }

    fun loadApp(): AppSettings = AppSettings(
        appTheme = prefs.getString("appTheme", "system") ?: "system",
        repoSort = prefs.getString("repoSort", "commit") ?: "commit",
        repoFilter = prefs.getString("repoFilter", "all") ?: "all",
        favorites = (prefs.getStringSet("favorites", emptySet()) ?: emptySet()).mapNotNull { it.toLongOrNull() }.toSet(),
        updateRepo = prefs.getString("updateRepo", "") ?: "",
        fileSort = prefs.getString("fileSort", "name") ?: "name",
        notifications = prefs.getBoolean("notifications", false),
        language = prefs.getString("language", "system") ?: "system",
        appLock = prefs.getBoolean("appLock", false)
    )

    fun saveApp(a: AppSettings) {
        prefs.edit()
            .putString("appTheme", a.appTheme).putString("repoSort", a.repoSort).putString("repoFilter", a.repoFilter)
            .putStringSet("favorites", a.favorites.map { it.toString() }.toSet())
            .putString("updateRepo", a.updateRepo).putString("fileSort", a.fileSort)
            .putBoolean("notifications", a.notifications).putString("language", a.language).putBoolean("appLock", a.appLock).apply()
    }
}
