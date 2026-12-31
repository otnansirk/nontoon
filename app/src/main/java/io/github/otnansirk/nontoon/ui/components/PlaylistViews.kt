package io.github.otnansirk.nontoon.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import io.github.otnansirk.nontoon.data.Playlists
import io.github.otnansirk.nontoon.data.VideoItem
import io.github.otnansirk.nontoon.ui.Icons
import io.github.otnansirk.nontoon.ui.theme.Obsidian

/** "Save" under a video: opens the playlist picker. Shows "Saved" when the video is in any playlist. */
@Composable
fun SaveAction(item: VideoItem) {
    val lists by Playlists.list.collectAsState()
    val saved = lists.any { p -> p.entries.any { it.item.url == item.url } }
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable { open = true }.padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(if (saved) Icons.Saved else Icons.SavePlaylist, null, tint = Obsidian.Selected, modifier = Modifier.size(20.dp))
        Text(if (saved) "Saved" else "Save", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Obsidian.Selected)
    }
    if (open) SaveDialog(item) { open = false }
}

/** Tick the playlists this video belongs to; "New playlist" makes one and adds the video to it. */
@Composable
fun SaveDialog(item: VideoItem, onDismiss: () -> Unit) {
    val lists by Playlists.list.collectAsState()
    var naming by remember { mutableStateOf(false) }
    if (naming) {
        NameDialog("New playlist", "", "Create", onDismiss = { naming = false }) { name ->
            naming = false
            Playlists.add(Playlists.create(name).id, item)
        }
        return
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.widthIn(max = 460.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Obsidian.Panel).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Save to playlist", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text)
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                lists.forEach { p ->
                    val inIt = p.entries.any { it.item.url == item.url }
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (inIt) Obsidian.Selected.copy(alpha = 0.18f) else Obsidian.Track)
                            .clickable { if (inIt) Playlists.remove(p.id, item.url) else Playlists.add(p.id, item) }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(p.name, fontSize = 14.sp, color = if (inIt) Obsidian.Text else Obsidian.TextMuted,
                            fontWeight = if (inIt) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (inIt) Icon(Icons.Check, null, tint = Obsidian.Text, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ObsidianTextAction("New playlist", { naming = true })
                Box(Modifier.weight(1f))
                ObsidianTextAction("Done", onDismiss)
            }
        }
    }
}

/** One text field dialog for creating / renaming a playlist. */
@Composable
fun NameDialog(title: String, initial: String, action: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.widthIn(max = 420.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Obsidian.Panel).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text)
            Box(
                Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(12.dp)).background(Obsidian.Track).padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (text.isEmpty()) Text("Playlist name", fontSize = 14.sp, color = Obsidian.TextDim)
                BasicTextField(
                    value = text, onValueChange = { text = it.take(60) }, singleLine = true,
                    textStyle = TextStyle(fontSize = 15.sp, color = Obsidian.Text),
                    cursorBrush = SolidColor(Obsidian.Selected),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) onDone(text) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus)
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                ObsidianTextAction("Cancel", onDismiss)
                ObsidianTextAction(action, { if (text.isNotBlank()) onDone(text) })
            }
        }
    }
}

/** Under the video while a playlist plays: "Road trip · 2 / 12", what comes next, previous / next / end. */
@Composable
fun QueueBar(url: String) {
    val q by io.github.otnansirk.nontoon.player.PlayQueue.state.collectAsState()
    val s = q ?: return
    if (s.current.url != url) return
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Obsidian.Panel).padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "${s.name} · ${s.index + 1} / ${s.items.size}" + if (s.shuffled) " · Shuffle" else "",
                fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Obsidian.Text, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                s.next?.let { "Next: " + it.title.ifEmpty { "next video" } } ?: "Last video in this playlist",
                fontSize = 12.sp, color = Obsidian.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        IconAction(Icons.SkipPrevious, "Previous", { io.github.otnansirk.nontoon.player.PlayQueue.previous() })
        IconAction(
            Icons.SkipNext, "Next", { io.github.otnansirk.nontoon.player.PlayQueue.next() },
            tint = if (s.hasNext) Obsidian.Text else Obsidian.TextDim
        )
        IconAction(Icons.Close, "Stop playing the playlist", { io.github.otnansirk.nontoon.player.PlayQueue.clear() }, tint = Obsidian.TextMuted)
    }
}
