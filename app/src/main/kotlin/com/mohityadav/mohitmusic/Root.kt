package com.mohityadav.mohitmusic

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mohityadav.mohitmusic.core.Track
import com.mohityadav.mohitmusic.ui.MiniPlayer

object Routes {
    const val HOME = "home"
    const val SEARCH = "search"
    const val LIBRARY = "library"
    const val SETTINGS = "settings"
    const val PLAYER = "player"
    const val ABOUT = "about"
    const val PLAYLIST = "playlist/{id}"
    const val REMOTE = "remote/{channel}?url={url}"

    fun playlist(id: Long) = "playlist/$id"
    fun remote(url: String, channel: Boolean) = "remote/$channel?url=${Uri.encode(url)}"
}

/** Lets any screen open the "add to playlist" dialog. */
val LocalAddToPlaylist = staticCompositionLocalOf<(List<Track>) -> Unit> { {} }

@Composable
fun MohitRoot(viewModel: MainViewModel, sharedText: String?, onShareHandled: () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val snackbar = remember { SnackbarHostState() }
    val player by viewModel.engine.state.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf<List<Track>?>(null) }
    val openCollection = { url: String, channel: Boolean -> nav.navigate(Routes.remote(url, channel)) }

    LaunchedEffect(sharedText) {
        if (sharedText != null) {
            viewModel.openLink(sharedText, openCollection)
            onShareHandled()
        }
    }
    LaunchedEffect(viewModel.notice) {
        val message = viewModel.notice ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        viewModel.notice = null
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (route != Routes.PLAYER) Column {
                player.current?.let { track ->
                    MiniPlayer(
                        track = track,
                        playing = player.playWhenReady,
                        progress = if (player.durationMs > 0) {
                            (player.positionMs.toFloat() / player.durationMs).coerceIn(0f, 1f)
                        } else 0f,
                        onToggle = { viewModel.engine.togglePlayPause() },
                        onNext = { viewModel.engine.next() },
                        onOpen = { nav.navigate(Routes.PLAYER) },
                    )
                }
                NavigationBar {
                    listOf(
                        Triple(Routes.HOME, "Home", Icons.Filled.Home),
                        Triple(Routes.SEARCH, "Search", Icons.Filled.Search),
                        Triple(Routes.LIBRARY, "Library", Icons.Filled.LibraryMusic),
                        Triple(Routes.SETTINGS, "Settings", Icons.Filled.Settings),
                    ).forEach { (target, label, icon) ->
                        NavigationBarItem(
                            selected = route == target,
                            onClick = {
                                nav.navigate(target) {
                                    popUpTo(Routes.HOME)
                                    launchSingleTop = true
                                }
                            },
                            icon = { Icon(icon, null) },
                            label = { Text(label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        CompositionLocalProvider(LocalAddToPlaylist provides { adding = it }) {
            NavHost(nav, startDestination = Routes.HOME, modifier = Modifier.padding(padding)) {
                composable(Routes.HOME) {
                    HomeScreen(
                        viewModel,
                        onSearch = { nav.navigate(Routes.SEARCH) },
                        onPlaylist = { nav.navigate(Routes.playlist(it)) },
                        onRecentSearch = { viewModel.search(it); nav.navigate(Routes.SEARCH) },
                    )
                }
                composable(Routes.SEARCH) { SearchScreen(viewModel, openCollection) }
                composable(Routes.LIBRARY) {
                    LibraryScreen(viewModel, onPlaylist = { nav.navigate(Routes.playlist(it)) }, openCollection)
                }
                composable(Routes.SETTINGS) { SettingsScreen(viewModel) { nav.navigate(Routes.ABOUT) } }
                composable(Routes.ABOUT) { AboutScreen() }
                composable(Routes.PLAYER) { PlayerScreen(viewModel) { nav.popBackStack() } }
                composable(Routes.PLAYLIST, listOf(navArgument("id") { type = NavType.LongType })) {
                    PlaylistScreen(viewModel, it.arguments!!.getLong("id")) { nav.popBackStack() }
                }
                composable(
                    Routes.REMOTE,
                    listOf(
                        navArgument("channel") { type = NavType.BoolType },
                        navArgument("url") { type = NavType.StringType },
                    ),
                ) {
                    RemoteScreen(viewModel, it.arguments!!.getString("url")!!, it.arguments!!.getBoolean("channel"))
                }
            }
        }
    }

    adding?.let { tracks -> AddToPlaylistDialog(viewModel, tracks) { adding = null } }
}
