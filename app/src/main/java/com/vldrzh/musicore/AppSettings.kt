package com.vldrzh.musicore

import android.app.Application
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import com.vldrzh.musicore.assistant.AssistantOptions
import com.vldrzh.musicore.ui.Tab

/** How strongly the welcome background moves and shows. */
enum class NoiseMode { OFF, SUBTLE, LIVELY }

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** One on/off choice, kept in the preferences and readable from Compose. */
class Toggle(private val prefs: SharedPreferences, private val key: String, default: Boolean) {
    var value by mutableStateOf(prefs.getBoolean(key, default))
        private set

    fun set(on: Boolean) {
        value = on
        prefs.edit { putBoolean(key, on) }
    }
}

/**
 * What the Settings pages choose, apart from the model settings, which [SortViewModel] holds.
 * The Inbox and playback choices are only kept for now: what they steer isn't built yet.
 */
class AppSettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE)

    var themeMode by mutableStateOf(ThemeMode.entries.find { it.name == prefs.getString("theme", null) } ?: ThemeMode.SYSTEM)
        private set

    /** The tab the app opens on when it starts fresh. */
    var startTab by mutableStateOf(Tab.entries.find { it.name == prefs.getString("start_tab", null) } ?: Tab.ASSISTANT)
        private set

    var noise by mutableStateOf(NoiseMode.entries.find { it.name == prefs.getString("welcome_noise", null) } ?: NoiseMode.SUBTLE)
        private set

    /** Index into the accent list. */
    var accent by mutableStateOf(prefs.getInt("accent", 0))
        private set

    /** The wallpaper's colours, on Android 12 and newer. They replace the accent. */
    val wallpaperColours = Toggle(prefs, "wallpaper_colours", true)

    // Assistant behaviour
    val lockEdits = Toggle(prefs, "lock_edits", true)
    val webSearch = Toggle(prefs, "web_search", true)
    val addMusicDirectly = Toggle(prefs, "add_music_directly", false)
    val suggestOutside = Toggle(prefs, "suggest_outside", true)
    val newFindsToInbox = Toggle(prefs, "finds_to_inbox", true)
    val showSearched = Toggle(prefs, "show_searched", true)

    // Playback
    val searchFallback = Toggle(prefs, "search_fallback", true)

    // Privacy
    val includeSaved = Toggle(prefs, "include_saved", true)
    val keepHistory = Toggle(prefs, "keep_history", true)

    /** Days after which chats are removed; 0 keeps them for good. */
    var historyDays by mutableStateOf(prefs.getInt("history_days", 30))
        private set

    fun chooseTheme(mode: ThemeMode) {
        themeMode = mode
        prefs.edit { putString("theme", mode.name) }
    }

    fun chooseStartTab(tab: Tab) {
        startTab = tab
        prefs.edit { putString("start_tab", tab.name) }
    }

    fun chooseNoise(mode: NoiseMode) {
        noise = mode
        prefs.edit { putString("welcome_noise", mode.name) }
    }

    fun chooseAccent(index: Int) {
        accent = index
        prefs.edit { putInt("accent", index) }
    }

    /** Steps through the choices in [HISTORY_CHOICES]. */
    fun nextHistoryDays() {
        historyDays = HISTORY_CHOICES[(HISTORY_CHOICES.indexOf(historyDays) + 1) % HISTORY_CHOICES.size]
        prefs.edit { putInt("history_days", historyDays) }
    }

    companion object {
        val HISTORY_CHOICES = listOf(7, 30, 90, 0)

        // The assistant reads its choices from the preferences when it answers. The defaults are the same as above.
        fun assistantOptions(prefs: SharedPreferences) = AssistantOptions(
            lockEdits = prefs.getBoolean("lock_edits", true),
            suggestOutside = prefs.getBoolean("suggest_outside", true),
            showSearched = prefs.getBoolean("show_searched", true),
            includeSaved = prefs.getBoolean("include_saved", true),
            webSearch = prefs.getBoolean("web_search", true),
        )

        /** Whether music the user asks to add goes into the library at once, without Apply. Off unless they turn it on. */
        fun addsMusicDirectly(prefs: SharedPreferences): Boolean = prefs.getBoolean("add_music_directly", false)

        fun keepsHistory(prefs: SharedPreferences): Boolean = prefs.getBoolean("keep_history", true)

        fun historyDays(prefs: SharedPreferences): Int = prefs.getInt("history_days", 30)
    }
}
