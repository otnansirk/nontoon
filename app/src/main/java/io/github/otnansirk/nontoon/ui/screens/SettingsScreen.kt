package io.github.otnansirk.nontoon.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.otnansirk.nontoon.BuildConfig
import io.github.otnansirk.nontoon.ui.AppIcon
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import io.github.otnansirk.nontoon.data.Extractor
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.ui.window.Dialog
import io.github.otnansirk.nontoon.data.HistoryStore
import io.github.otnansirk.nontoon.player.PlayerHolder
import io.github.otnansirk.nontoon.player.PlayerPrefs
import io.github.otnansirk.nontoon.ui.Icons
import io.github.otnansirk.nontoon.ui.components.IconAction
import io.github.otnansirk.nontoon.ui.components.ObsidianCard
import io.github.otnansirk.nontoon.ui.components.ObsidianHairline
import io.github.otnansirk.nontoon.ui.components.ObsidianSegment
import io.github.otnansirk.nontoon.ui.components.ObsidianSegmentedRow
import io.github.otnansirk.nontoon.ui.components.ObsidianTextAction
import io.github.otnansirk.nontoon.ui.components.ObsidianToggle
import io.github.otnansirk.nontoon.ui.theme.Obsidian
import io.github.otnansirk.nontoon.update.UpdateChecker
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import io.github.otnansirk.nontoon.download.Downloads
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(history: HistoryStore, feeds: io.github.otnansirk.nontoon.data.FeedStore, onBack: () -> Unit) {
    var licences by remember { mutableStateOf(false) }
    // Opened with a backup file from another app: straight to Personalize, which asks before importing
    val pendingBackup by io.github.otnansirk.nontoon.data.Backup.pending.collectAsState()
    var personalize by remember { mutableStateOf(pendingBackup != null) }
    LaunchedEffect(pendingBackup) { if (pendingBackup != null) personalize = true }
    if (licences) { LicencesPage(onBack = { licences = false }); return }
    if (personalize) { PersonalizePage(history, feeds, onBack = { personalize = false }); return }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cap by remember { mutableIntStateOf(PlayerPrefs.qualityCap(context)) }
    var audioFirst by remember { mutableStateOf(PlayerPrefs.audioFirst(context)) }
    var sponsorBlock by remember { mutableStateOf(PlayerPrefs.sponsorBlock(context)) }
    var region by remember { mutableStateOf(Extractor.savedRegion(context)) }
    var regionOpen by remember { mutableStateOf(false) }
    var wifiOnly by remember { mutableStateOf(Downloads.wifiOnly(context)) }
    var customFolder by remember { mutableStateOf(Downloads.folder(context) != null) }
    var location by remember { mutableStateOf(Downloads.locationPath(context)) }
    // SD card / USB drive: the system folder picker; a "Nontoon Downloads" folder is made inside the chosen one
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null && runCatching { Downloads.setFolder(context, tree) }.isSuccess) {
            customFolder = true; location = Downloads.locationPath(context)
            // videos already in that folder (e.g. filled on another device) count as downloaded
            scope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { Downloads.relink(context) } }
        }
    }
    var autoUpdate by remember { mutableStateOf(UpdateChecker.autoCheck(context)) }
    var iconChoice by remember { mutableStateOf(AppIcon.choice(context)) }
    val watched by history.watched.collectAsState()
    val searches by history.searches.collectAsState()

    if (regionOpen) RegionDialog(region, onPick = { code ->
        regionOpen = false
        if (code != region) { region = code; Extractor.setRegion(context, code) }
    }, onDismiss = { regionOpen = false })

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.Back, "Back", onBack)
            Text("Settings", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text, modifier = Modifier.padding(start = 4.dp))
        }
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Section("PLAYBACK")
                ObsidianCard(Modifier.fillMaxWidth()) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val segments = @Composable { m: Modifier ->
                            ObsidianSegmentedRow(m) {
                                PlayerPrefs.CAPS.forEach { c ->
                                    ObsidianSegment("${c}p", cap == c) {
                                        cap = c; PlayerPrefs.setQualityCap(context, c); PlayerHolder.reloadForQuality()
                                    }
                                }
                            }
                        }
                        if (maxWidth >= 480.dp) {
                            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Label("Max video quality", "Lower uses less data and memory", Modifier.weight(1f))
                                segments(Modifier.width(240.dp))
                            }
                        } else {
                            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Label("Max video quality", "Lower uses less data and memory")
                                segments(Modifier.fillMaxWidth())
                            }
                        }
                    }
                    ObsidianHairline()
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Label("Start as audio only", "Videos open as sound only (switch to video on the player)", Modifier.weight(1f))
                        ObsidianToggle(audioFirst, { audioFirst = it; PlayerPrefs.setAudioFirst(context, it) })
                    }
                    ObsidianHairline()
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Label(
                            "Skip sponsors",
                            "SponsorBlock: skips sponsors, self-promotion and reminders. Sends only a short hash of the video id to sponsor.ajay.app",
                            Modifier.weight(1f)
                        )
                        ObsidianToggle(sponsorBlock, { sponsorBlock = it; PlayerPrefs.setSponsorBlock(context, it) })
                    }
                }

                Section("APPEARANCE")
                ObsidianCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Label("App icon", "Auto: black in dark mode, red in light mode. Changes after you leave the app.")
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconChoice("Auto", iconChoice == AppIcon.AUTO, Modifier.weight(1f), { iconChoice = AppIcon.AUTO; AppIcon.setChoice(context, AppIcon.AUTO) }) {
                                Box(Modifier.size(width = 44.dp, height = 30.dp)) {
                                    Image(painterResource(AppIcon.RED.logo), null, Modifier.height(20.dp).align(Alignment.BottomEnd))
                                    Image(painterResource(AppIcon.BLACK.logo), null, Modifier.height(20.dp).align(Alignment.TopStart))
                                }
                            }
                            AppIcon.entries.forEach { icon ->
                                IconChoice(icon.label, iconChoice == icon.key, Modifier.weight(1f), { iconChoice = icon.key; AppIcon.setChoice(context, icon.key) }) {
                                    Image(painterResource(icon.logo), null, Modifier.height(26.dp))
                                }
                            }
                        }
                    }
                }

                Section("CONTENT")
                ObsidianCard(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { regionOpen = true },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Label("Region", "Search results and suggestions follow it", Modifier.weight(1f))
                        Text(
                            if (region.isEmpty()) "Auto (${Extractor.countryName(Extractor.deviceCountry(context))})"
                            else Extractor.REGIONS.firstOrNull { it.first == region }?.second ?: region,
                            fontSize = 13.sp, color = Obsidian.TextMuted
                        )
                        Icon(Icons.ChevronRight, null, tint = Obsidian.TextMuted, modifier = Modifier.padding(start = 4.dp).size(20.dp))
                    }
                    ObsidianHairline()
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { personalize = true },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Label("Personalize", "Import from Google, backup and restore", Modifier.weight(1f))
                        Icon(Icons.ChevronRight, null, tint = Obsidian.TextMuted, modifier = Modifier.padding(start = 4.dp).size(20.dp))
                    }
                }

                Section("DOWNLOADS")
                ObsidianCard(Modifier.fillMaxWidth()) {
                    Column {
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Label("Download only on Wi-Fi", "Saves mobile data, downloads wait for Wi-Fi", Modifier.weight(1f))
                            ObsidianToggle(wifiOnly, { wifiOnly = it; Downloads.setWifiOnly(context, it) })
                        }
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            val free = Downloads.freeBytes(context)
                            Label(
                                "Storage",
                                // the real folder path, so it's clear where the files are (follows "Change")
                                location + if (free > 0) "\n${io.github.otnansirk.nontoon.ui.Format.size(free)} free" else "",
                                Modifier.weight(1f)
                            )
                            if (customFolder) ObsidianTextAction("Use internal", {
                                Downloads.setFolder(context, null); customFolder = false; location = Downloads.locationPath(context)
                            })
                            ObsidianTextAction("Change", { pickFolder.launch(null) })
                        }
                    }
                }

                Section("HISTORY")
                ObsidianCard(Modifier.fillMaxWidth()) {
                    ClearRow("Watch history", "${watched.size} videos · stays on this device", enabled = watched.isNotEmpty()) {
                        scope.launch { history.clearWatched() }
                    }
                    ObsidianHairline()
                    ClearRow("Search history", "${searches.size} searches", enabled = searches.isNotEmpty()) {
                        scope.launch { history.clearSearches() }
                    }
                }

                Section("UPDATES")
                ObsidianCard(Modifier.fillMaxWidth()) {
                    Column {
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Label("Check automatically", "Once a day, with a banner on Home when a new version is out", Modifier.weight(1f))
                            ObsidianToggle(autoUpdate, { autoUpdate = it; UpdateChecker.setAutoCheck(context, it) })
                        }
                        UpdateRow()
                    }
                }

                Section("ABOUT")
                ObsidianCard(Modifier.fillMaxWidth()) {
                    InfoRow("Version", BuildConfig.VERSION_NAME)
                    ObsidianHairline()
                    LinkRow("License") { licences = true }
                }
            }
        }
    }
}

/** Personalize: bring the user's own history in (Google Takeout import). One tap away from Content. */
@Composable
private fun PersonalizePage(history: HistoryStore, feeds: io.github.otnansirk.nontoon.data.FeedStore, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    var importNote by remember { mutableStateOf<String?>(null) }
    // Google Takeout watch history: read on the device and merged into ours (nothing removed)
    val pickTakeout = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true; importNote = "Importing…"
        scope.launch {
            val result = runCatching {
                val name = uri.lastPathSegment?.lowercase()
                val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { io.github.otnansirk.nontoon.data.TakeoutImport.readAll(it, name) }
                } ?: throw java.io.IOException()
                val list = r.watched
                if (list.isEmpty() && r.playlists.isEmpty()) "No watch history or playlists found in that file" else {
                    val parts = ArrayList<String>()
                    if (list.isNotEmpty()) {
                        val added = history.importWatched(list)
                        parts += "${list.size} watched videos (${added} new)"
                    }
                    if (r.playlists.isNotEmpty()) {
                        val (lists, videos) = io.github.otnansirk.nontoon.data.Playlists.importAll(r.playlists)
                        parts += if (lists == 0) "playlists already up to date" else "$lists playlists ($videos videos added)"
                    }
                    "Imported " + parts.joinToString(" and ")
                }
            }
            importNote = result.getOrElse { "Couldn't read that file" }
            importing = false
        }
    }
    // Nontoon backup file: written / read through the system file picker, no server
    var busy by remember { mutableStateOf(false) }
    var backupNote by remember { mutableStateOf<String?>(null) }
    val exportTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true; backupNote = "Saving…"
        scope.launch {
            backupNote = runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { io.github.otnansirk.nontoon.data.Backup.export(context, history, feeds, it) }
                        ?: throw java.io.IOException()
                }
                "Saved. Open it on the other device with Import from file."
            }.getOrElse { "Couldn't save the backup" }
            busy = false
        }
    }
    val runImport: (android.net.Uri) -> Unit = { uri ->
        busy = true; backupNote = "Importing…"
        scope.launch {
            backupNote = runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { io.github.otnansirk.nontoon.data.Backup.import(context, history, feeds, it) }
                        ?: throw java.io.IOException()
                }.summary()
            }.getOrElse { if (it.message == "Not a Nontoon backup") "That file isn't a Nontoon backup" else "Couldn't read that file" }
            busy = false
        }
    }
    val importFrom = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) runImport(uri) }
    // A backup file opened from another app: ask first (it merges, nothing is removed)
    val pending by io.github.otnansirk.nontoon.data.Backup.pending.collectAsState()
    pending?.let { uri ->
        val name = remember(uri) {
            runCatching {
                context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull() ?: uri.lastPathSegment ?: "this file"
        }
        io.github.otnansirk.nontoon.ui.components.ConfirmDialog(
            "Import this backup?", "$name\n\nIt is merged with what's on this device. Nothing here is removed.", "Import",
            onDismiss = { io.github.otnansirk.nontoon.data.Backup.pending.value = null }, danger = false,
        ) {
            io.github.otnansirk.nontoon.data.Backup.pending.value = null
            runImport(uri)
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.Back, "Back", onBack)
            Text("Personalize", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text, modifier = Modifier.padding(start = 4.dp))
        }
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ObsidianCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Label("Import from Google", "Your watch history and playlists from Google Takeout", Modifier.weight(1f))
                            if (!importing) ObsidianTextAction("Import", { pickTakeout.launch(arrayOf("*/*")) })
                        }
                        Small("1. Open takeout.google.com and tap Deselect all")
                        Small("2. Select YouTube and YouTube Music, with history and playlists")
                        Small("3. Export and download the .zip file")
                        Small("4. Tap Import and pick the .zip (or a file inside it)")
                        Small("It is read on this device only. Videos are added to your history and playlists, nothing here is removed. Importing the same file again adds nothing twice.")
                        importNote?.let {
                            Text(it, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Obsidian.Text, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }

                Section("BACKUP")
                ObsidianCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Label("Export to file", "History, playlists, Home feeds, settings and the downloads list. Not the video files.", Modifier.weight(1f))
                            if (!busy) ObsidianTextAction("Export", { exportTo.launch(io.github.otnansirk.nontoon.data.Backup.fileName()) })
                        }
                        ObsidianHairline()
                        Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Label("Import from file", "A .nontoon file from another phone or head unit. Merged with what's here, nothing is removed.", Modifier.weight(1f))
                            if (!busy) ObsidianTextAction("Import", { importFrom.launch(arrayOf("*/*")) })
                        }
                        backupNote?.let {
                            Text(it, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Obsidian.Text, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
                        }
                        Small("Move the file with a USB drive, SD card or Share. Videos you downloaded show up in Downloads, ready to download again (or found right away on a USB drive or SD card that already has them).")
                    }
                }
            }
        }
    }
}

/** Legal notices required by the GPL-3.0 (section 5d) and the credits, one tap away from About. */
@Composable
private fun LicencesPage(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.Back, "Back", onBack)
            Text("License", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text, modifier = Modifier.padding(start = 4.dp))
        }
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ObsidianCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Nontoon", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Obsidian.Text)
                        Small(
                            "Free software under the GNU General Public License v3.0. It comes with ABSOLUTELY NO " +
                                "WARRANTY. You may redistribute it under the terms of that licence."
                        )
                        Text("Credits", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Obsidian.Text, modifier = Modifier.padding(top = 6.dp))
                        Small("PipePipeExtractor (GPL-3.0), based on NewPipeExtractor (GPL-3.0)")
                        Small("AndroidX Media3, Jetpack Compose (Apache-2.0)")
                        Small("OkHttp (Apache-2.0) · Coil (Apache-2.0)")
                        Text("Privacy", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Obsidian.Text, modifier = Modifier.padding(top = 6.dp))
                        Small(
                            "No ads, no account, no tracking. Watch history stays on this device. Without a local " +
                                "decoder, stream signatures are resolved by the PipePipe project's public service " +
                                "(api.pipepipe.dev), which receives only those strings."
                        )
                        Small("Not affiliated with any video platform.")
                    }
                }
            }
        }
    }
}

/** One app icon option: preview + name; the selected one gets a lighter tile. */
@Composable
private fun IconChoice(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit, preview: @Composable () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp))
            .background(if (selected) Obsidian.Selected.copy(alpha = 0.22f) else Obsidian.Track)
            .clickable(onClick = onClick)
            .heightIn(min = 88.dp)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
    ) {
        Box(Modifier.height(32.dp), contentAlignment = Alignment.Center) { preview() }
        Text(
            label, fontSize = 12.sp, lineHeight = 14.sp, maxLines = 2, textAlign = TextAlign.Center,
            color = if (selected) Obsidian.Text else Obsidian.TextMuted,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

/** Region list in a dialog (user-opened, so not an automatic popup). */
@Composable
private fun RegionDialog(current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.widthIn(max = 420.dp).fillMaxWidth().heightIn(max = 520.dp)
                .clip(RoundedCornerShape(16.dp)).background(Obsidian.Panel).padding(vertical = 12.dp)
        ) {
            Text("Region", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp))
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Extractor.REGIONS.forEach { (code, name) ->
                    val sel = code == current
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onPick(code) }.padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(name, fontSize = 14.sp, color = if (sel) Obsidian.Text else Obsidian.TextMuted,
                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.weight(1f))
                        if (sel) Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(Obsidian.Selected))
                    }
                }
            }
        }
    }
}

@Composable private fun Section(text: String) =
    Text(text, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Obsidian.TextMuted, modifier = Modifier.padding(start = 4.dp, top = 12.dp))

@Composable private fun Small(text: String) = Text(text, fontSize = 12.sp, color = Obsidian.TextMuted, lineHeight = 17.sp)

@Composable
private fun Label(title: String, sub: String?, modifier: Modifier = Modifier) {
    Column(modifier.padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Obsidian.Text)
        if (sub != null) Small(sub)
    }
}

@Composable
private fun InfoRow(title: String, value: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(title, null, Modifier.weight(1f))
        Text(value, fontSize = 13.sp, color = Obsidian.TextMuted)
    }
}

@Composable
private fun LinkRow(title: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Label(title, null, Modifier.weight(1f))
        Icon(Icons.ChevronRight, null, tint = Obsidian.TextMuted, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun UpdateRow() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val available by UpdateChecker.available.collectAsState()
    val download by UpdateChecker.download.collectAsState()
    var status by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    val release = available
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val sub = when {
            download is UpdateChecker.Download.Running ->
                "Downloading" + ((download as UpdateChecker.Download.Running).percent?.let { " $it%" } ?: "…")
            download is UpdateChecker.Download.Failed -> "Download failed. Try again."
            release != null -> "Version ${release.version} is available"
            else -> status ?: "Check for a new version now"
        }
        Label(if (release != null) "Update available" else "App updates", sub, Modifier.weight(1f))
        when {
            download is UpdateChecker.Download.Running -> Unit
            release != null -> ObsidianTextAction("Download", { UpdateChecker.download(context, release) })
            else -> ObsidianTextAction(if (checking) "Checking…" else "Check now", {
                if (checking) return@ObsidianTextAction
                checking = true
                scope.launch {
                    status = runCatching { UpdateChecker.check(context) }
                        .fold({ if (it == null) "You're on the latest version" else null }, { "Couldn't check. Try again later." })
                    checking = false
                }
            })
        }
    }
}

/** Clear with a second tap instead of a dialog: "Clear" → "Tap again" for 3 s. */
@Composable
private fun ClearRow(title: String, sub: String, enabled: Boolean, onClear: () -> Unit) {
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(armed) { if (armed) { delay(3_000); armed = false } }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(title, sub, Modifier.weight(1f))
        if (enabled) ObsidianTextAction(if (armed) "Tap again to clear" else "Clear", {
            if (armed) { armed = false; onClear() } else armed = true
        })
    }
}
