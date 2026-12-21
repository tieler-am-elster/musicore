@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.vldrzh.musicore.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vldrzh.musicore.AppSettingsViewModel
import com.vldrzh.musicore.DescriptionViewModel
import com.vldrzh.musicore.LibraryViewModel
import com.vldrzh.musicore.Player
import com.vldrzh.musicore.R
import com.vldrzh.musicore.SortViewModel
import com.vldrzh.musicore.StorageViewModel
import com.vldrzh.musicore.StructureViewModel
import kotlinx.coroutines.launch

/** The height of [ShortNavigationBar] without the system's own bar. */
private val TAB_BAR_HEIGHT = 64.dp

/** What every screen can ask of the app around it. */
class AppActions(
    val navigator: Navigator,
    /** Opens a link in the given player, or in the preferred one. */
    val play: (Uri, Player?) -> Unit,
    /** Shows a short message, with an undo button when there is something to undo. */
    val notify: (message: String, undo: (() -> Unit)?) -> Unit,
    val notBuiltYet: () -> Unit,
)

@Composable
fun MusicoreApp(
    library: LibraryViewModel,
    sort: SortViewModel,
    descriptions: DescriptionViewModel,
    assistant: AssistantViewModel,
    add: AddMusicViewModel,
    storage: StorageViewModel,
    settings: AppSettingsViewModel,
    structure: StructureViewModel,
) {
    val navigator = rememberSaveable(saver = Navigator.Saver) { Navigator() }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val undoLabel = stringResource(R.string.undo)
    val noPlayer = stringResource(R.string.no_player)
    val notBuilt = stringResource(R.string.not_built)

    // The link waiting for the user to pick a player, when Settings say to ask every time.
    var choosing by remember { mutableStateOf<Uri?>(null) }

    fun notify(message: String, undo: (() -> Unit)?) {
        snackbar.currentSnackbarData?.dismiss()
        scope.launch {
            val result = snackbar.showSnackbar(
                message,
                undoLabel.takeIf { undo != null },
                duration = if (undo == null) SnackbarDuration.Short else SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) undo?.invoke()
        }
    }
    fun openIn(link: Uri, player: Player) {
        val fallback = settings.searchFallback.value
        if (!player.open(context, link, fallback)) notify(if (fallback) noPlayer else context.getString(R.string.player_missing, player.label), null)
    }
    val actions = AppActions(
        navigator = navigator,
        // A player chosen on the spot, such as from a card's arrow menu, is never asked about again.
        play = { link, player -> if (player == null && settings.askEveryTime.value) choosing = link else openIn(link, player ?: library.player) },
        notify = ::notify,
        notBuiltYet = { notify(notBuilt, null) },
    )

    BackHandler(navigator.canGoBack) { navigator.back() }

    val route = navigator.route
    val fullScreen = route.place in setOf(Place.IMPORT, Place.SORT, Place.SETTINGS, Place.CHATS, Place.ADD, Place.ADD_DETAILS, Place.TAGS)
    Scaffold(
        bottomBar = { if (!fullScreen) NavigationBar(navigator) },
        snackbarHost = {
            // The scaffold already keeps messages above the tabs; the keyboard may reach higher.
            val covered = if (fullScreen) WindowInsets(0) else WindowInsets.navigationBars.add(WindowInsets(bottom = TAB_BAR_HEIGHT))
            SnackbarHost(snackbar, Modifier.windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars).exclude(covered)))
        },
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        // Keeps each screen's scroll position and filters while another one is in front, until the user goes back from it.
        val states = rememberSaveableStateHolder()
        val fadeInSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        val fadeOutSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
        AnimatedContent(
            navigator.tab to route,
            Modifier.padding(padding).consumeWindowInsets(padding),
            transitionSpec = { fadeIn(fadeInSpec) togetherWith fadeOut(fadeOutSpec) },
            label = "screen",
        ) { (tab, shown) ->
            states.SaveableStateProvider("$tab/$shown") {
                DisposableEffect(Unit) {
                    onDispose { if (!navigator.isOpen(tab, shown)) states.removeState("$tab/$shown") }
                }
                Box(Modifier.fillMaxSize()) {
                    when (shown.place) {
                        Place.HOME -> when (tab) {
                            Tab.ASSISTANT -> AssistantScreen(assistant, add, library.player, actions)
                            Tab.LIBRARY -> LibraryScreen(library, assistant, add, actions)
                            Tab.SAVED -> SavedScreen(library, actions)
                        }
                        Place.PLAYLIST, Place.ALBUM, Place.ARTIST, Place.MOOD, Place.GENRE -> CollectionScreen(library, assistant, descriptions, shown, actions)
                        Place.IMPORT -> ImportScreen(library, actions)
                        Place.SORT -> SortScreen(library, sort, descriptions, structure, actions)
                        Place.CHATS -> ChatsScreen(assistant, shown.id, actions)
                        Place.ADD -> AddMusicScreen(add, actions)
                        Place.ADD_DETAILS -> AddDetailsScreen(add, actions)
                        Place.TAGS -> EditTagsScreen(library, add, shown.id, actions)
                        Place.SETTINGS -> SettingsScreen(shown.id, library, sort, storage, assistant, settings, actions)
                    }
                }
            }
        }
    }

    choosing?.let { link ->
        AlertDialog(
            onDismissRequest = { choosing = null },
            title = { Text(stringResource(R.string.open_with)) },
            text = {
                Column {
                    for (player in listOf(library.player, library.player.other)) {
                        TextButton({ choosing = null; openIn(link, player) }, Modifier.fillMaxWidth()) { Text(player.label) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton({ choosing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun NavigationBar(navigator: Navigator) {
    ShortNavigationBar {
        for (tab in Tab.entries) {
            val (icon, label) = when (tab) {
                Tab.ASSISTANT -> Icons.Assistant to R.string.assistant
                Tab.LIBRARY -> Icons.Library to R.string.library
                Tab.SAVED -> Icons.Heart to R.string.saved
            }
            ShortNavigationBarItem(
                selected = navigator.tab == tab,
                onClick = { navigator.select(tab) },
                icon = { Icon(icon, null) },
                label = { Text(stringResource(label)) },
            )
        }
    }
}
