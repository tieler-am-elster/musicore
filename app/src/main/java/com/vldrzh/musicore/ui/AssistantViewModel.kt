package com.vldrzh.musicore.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel

/** The prototype's three sample conversations. They stand in until a model is connected. */
enum class Example(val chip: String, val request: String) {
    PICKS("Writing focus", "Music to concentrate on a writing task"),
    DISCOVER("Similar to Russian Circles", "Anything similar to Russian Circles?"),
    CHANGES("Rename Writing", "Rename Writing to Deep writing and move the drone albums out of it"),
}

class Pick(val artist: String, val album: String, val reason: String)

val EXAMPLE_PICKS = listOf(
    Pick("Mono", "Hymn to the Immortal Wind", "Orchestral swells that build slowly and never demand attention."),
    Pick("Explosions in the Sky", "The Earth Is Not a Cold Dead Place", "Guitar-led and wordless, with long, patient crescendos."),
    Pick("Stars of the Lid", "And Their Refinement of the Decline", "Drone and ambient washes. Almost no change from bar to bar."),
)

class AssistantViewModel : ViewModel() {
    var example: Example by mutableStateOf(Example.PICKS)
        private set

    /** What the user typed after the example. Nothing answers it yet. */
    val asked = mutableStateListOf<String>()

    fun show(example: Example) {
        this.example = example
        asked.clear()
    }

    fun ask(text: String) {
        if (text.isNotBlank()) asked += text.trim()
    }
}
