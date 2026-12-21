package com.vldrzh.musicore

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.vldrzh.musicore.ui.AddMusicViewModel
import com.vldrzh.musicore.ui.AssistantViewModel
import com.vldrzh.musicore.ui.MusicoreApp
import com.vldrzh.musicore.ui.MusicoreTheme

class MainActivity : ComponentActivity() {
    private val library: LibraryViewModel by viewModels()
    private val sort: SortViewModel by viewModels()
    private val descriptions: DescriptionViewModel by viewModels()
    private val assistant: AssistantViewModel by viewModels()
    private val add: AddMusicViewModel by viewModels()
    private val storage: StorageViewModel by viewModels()
    private val settings: AppSettingsViewModel by viewModels()
    private val structure: StructureViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A fresh start, not a rotation or a return after the system freed memory, begins with an empty chat.
        if (savedInstanceState == null) assistant.newChat()
        setContent {
            MusicoreTheme(settings) { MusicoreApp(library, sort, descriptions, assistant, add, storage, settings, structure) }
        }
    }
}
