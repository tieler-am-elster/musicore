package com.vldrzh.musicore.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue

enum class Tab { ASSISTANT, LIBRARY, SAVED }

enum class Place { HOME, PLAYLIST, ALBUM, ARTIST, MOOD, GENRE, IMPORT, SORT, SETTINGS, CHATS, ADD, ADD_DETAILS, TAGS, STATS }

data class Route(val place: Place, val id: Long = 0)

/** Each tab keeps its own back stack, always starting at its home screen. */
class Navigator(tab: Tab = Tab.ASSISTANT, saved: Map<Tab, List<Route>> = emptyMap()) {
    var tab by mutableStateOf(tab)
        private set
    private var stacks by mutableStateOf(Tab.entries.associateWith { saved[it] ?: listOf(Route(Place.HOME)) })

    val route: Route get() = stacks.getValue(tab).last()
    val canGoBack: Boolean get() = stacks.getValue(tab).size > 1 || tab != Tab.ASSISTANT

    /** False once the user has left the screen for good. */
    fun isOpen(tab: Tab, route: Route): Boolean = route in stacks.getValue(tab)

    /** Switches tab; choosing the tab that is already open returns to its home screen. */
    fun select(target: Tab) = if (target == tab) home(target) else tab = target

    /** Opens [target] at its home screen. */
    fun home(target: Tab) {
        stacks = stacks + (target to stacks.getValue(target).take(1))
        tab = target
    }

    fun open(route: Route) {
        if (route != this.route) stacks = stacks + (tab to stacks.getValue(tab) + route)
    }

    fun back() {
        val stack = stacks.getValue(tab)
        if (stack.size > 1) stacks = stacks + (tab to stack.dropLast(1)) else tab = Tab.ASSISTANT
    }

    companion object {
        /** Stored as the open tab, then one "place:id,place:id" stack for each tab. */
        val Saver: Saver<Navigator, String> = Saver(
            save = { navigator ->
                val stacks = Tab.entries.map { tab -> navigator.stacks.getValue(tab).joinToString(",") { "${it.place}:${it.id}" } }
                (listOf(navigator.tab.name) + stacks).joinToString(";")
            },
            restore = { text ->
                val parts = text.split(";")
                val stacks = Tab.entries.zip(parts.drop(1)).associate { (tab, stack) ->
                    tab to stack.split(",").map { Route(Place.valueOf(it.substringBefore(":")), it.substringAfter(":").toLong()) }
                }
                Navigator(Tab.valueOf(parts[0]), stacks)
            },
        )
    }
}
