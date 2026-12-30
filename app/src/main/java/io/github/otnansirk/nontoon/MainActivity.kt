package io.github.otnansirk.nontoon

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import io.github.otnansirk.nontoon.ui.Navigator
import io.github.otnansirk.nontoon.ui.Screen
import io.github.otnansirk.nontoon.ui.screens.HomeScreen
import io.github.otnansirk.nontoon.ui.screens.SearchScreen
import io.github.otnansirk.nontoon.ui.screens.VideoScreen
import io.github.otnansirk.nontoon.ui.theme.NontoonTheme
import io.github.otnansirk.nontoon.ui.theme.Obsidian
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as NontoonApp
        setContent { NontoonTheme { NontoonRoot(app) } }
    }
}

@Composable
private fun NontoonRoot(app: NontoonApp) {
    val nav = remember { Navigator() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    BackHandler(enabled = nav.canGoBack) { nav.back() }

    Box(Modifier.fillMaxSize().background(Obsidian.Background).safeDrawingPadding()) {
        when (val s = nav.current) {
            Screen.Home -> HomeScreen(
                history = app.history,
                feed = app.feed,
                onSearch = { nav.open(Screen.Search()) },
                onOpen = { nav.open(Screen.Video(it)) },
            )
            is Screen.Search -> SearchScreen(
                initialQuery = s.query,
                history = app.history,
                onBack = nav::back,
                onOpen = { nav.open(Screen.Video(it)) },
                // keep the query in the back stack so returning from a video shows the same results
                onQueryChanged = { q -> nav.stack[nav.stack.lastIndex] = Screen.Search(q) },
            )
            is Screen.Video -> VideoScreen(
                item = s.item,
                onBack = nav::back,
                onOpen = { nav.open(Screen.Video(it)) },
                onPlay = { detail, _ ->
                    scope.launch { app.history.addWatched(detail.item) }
                    Toast.makeText(context, "Player comes in the next update", Toast.LENGTH_SHORT).show()
                },
            )
        }
    }
}
