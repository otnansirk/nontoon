package io.github.otnansirk.nontoon.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.otnansirk.nontoon.data.HistoryStore
import io.github.otnansirk.nontoon.data.VideoItem
import io.github.otnansirk.nontoon.ui.Icons
import io.github.otnansirk.nontoon.ui.components.IconAction
import io.github.otnansirk.nontoon.ui.components.MessageState
import io.github.otnansirk.nontoon.ui.components.ObsidianTextAction
import io.github.otnansirk.nontoon.ui.theme.Obsidian
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun HistoryScreen(history: HistoryStore, onBack: () -> Unit, onOpen: (VideoItem) -> Unit) {
    val watched by history.watched.collectAsState()
    val scope = rememberCoroutineScope()
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(armed) { if (armed) { delay(3_000); armed = false } }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.Back, "Back", onBack)
            Text("History", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text,
                modifier = Modifier.padding(start = 4.dp).weight(1f))
            if (watched.isNotEmpty()) ObsidianTextAction(if (armed) "Tap again to clear" else "Clear all", {
                if (armed) { armed = false; scope.launch { history.clearWatched() } } else armed = true
            })
        }
        if (watched.isEmpty()) {
            Box(Modifier.weight(1f)) { MessageState("No history yet", "Videos you watch appear here. History stays on this device.") }
        } else {
            val progress = watched.associate { e ->
                e.item.url to if (e.item.durationSec > 0) e.positionMs / 1000f / e.item.durationSec else 0f
            }
            VideoGrid(watched.map { it.item }, onOpen, progress = progress)
        }
    }
}
