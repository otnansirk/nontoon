package io.github.otnansirk.nontoon.ui.components

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import io.github.otnansirk.nontoon.data.VideoDetail
import io.github.otnansirk.nontoon.data.Tracks
import io.github.otnansirk.nontoon.player.PlayerHolder
import io.github.otnansirk.nontoon.download.DlRequest
import io.github.otnansirk.nontoon.download.DlState
import io.github.otnansirk.nontoon.download.Download
import io.github.otnansirk.nontoon.download.Downloads
import io.github.otnansirk.nontoon.ui.Format
import io.github.otnansirk.nontoon.ui.Icons
import io.github.otnansirk.nontoon.ui.theme.Obsidian

/** Download state of a video as one short line ("Downloading 45%", "Waiting for Wi-Fi", "Downloaded · 720p"). */
fun Download.statusText(): String = when (state) {
    DlState.QUEUED -> "Queued"
    DlState.WAITING_WIFI -> "Waiting for Wi-Fi"
    DlState.RUNNING -> if (totalBytes > 0) "Downloading ${(progress * 100).toInt()}% · ${Format.size(totalBytes)}" else "Downloading…"
    DlState.SAVING -> "Saving…"
    DlState.PAUSED -> "Paused" + (if (totalBytes > 0) " · ${(progress * 100).toInt()}%" else "")
    DlState.FAILED -> error ?: "Download failed"
    DlState.DONE -> "Downloaded · $label" + (if (totalBytes > 0) " · ${Format.size(totalBytes)}" else "")
    DlState.BACKUP -> "Not on this device · $label" + (if (totalBytes > 0) " · ±${Format.size(totalBytes)}" else "")
}

/**
 * The download action under a video's title: "Download" (opens the quality dialog), the progress while it runs
 * (tap = pause), or "Downloaded". Asks once for the notification permission (Android 13+) on the first tap.
 */
@Composable
fun DownloadAction(detail: VideoDetail?, url: String) {
    val context = LocalContext.current
    val all by Downloads.list.collectAsState()
    val dl = all.firstOrNull { it.item.url == url }
    var picking by remember { mutableStateOf(false) }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { picking = true }

    val canDownload = detail != null && !detail.item.isLive && detail.audio.isNotEmpty()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (dl != null) Text(
            dl.statusText(), fontSize = 12.sp,
            color = if (dl.state == DlState.FAILED) Obsidian.Error else Obsidian.TextMuted, modifier = Modifier.weight(1f)
        ) else Box(Modifier.weight(1f))
        when {
            dl == null -> if (canDownload) IconTextAction(Icons.Download, "Download") {
                if (needsNotifyPermission(context)) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS) else picking = true
            }
            dl.state == DlState.RUNNING || dl.state == DlState.QUEUED || dl.state == DlState.WAITING_WIFI ->
                ObsidianTextAction("Pause", { Downloads.pause(dl.id) })
            dl.state == DlState.PAUSED || dl.state == DlState.FAILED -> ObsidianTextAction("Resume", { Downloads.resume(context, dl.id) })
            dl.state == DlState.BACKUP -> IconTextAction(Icons.Download, "Download") { Downloads.resume(context, dl.id) }
            else -> Unit
        }
    }
    if (picking && detail != null) DownloadDialog(detail, onDismiss = { picking = false }) { req, label ->
        picking = false
        Downloads.enqueue(context, detail.item, req, label)
        context.getSharedPreferences("downloads", Context.MODE_PRIVATE).edit()
            .putBoolean("last_audio_only", req.audioOnly).putInt("last_height", req.height).putInt("last_kbps", req.audioKbps).apply()
    }
}

private fun needsNotifyPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < 33) return false
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return false
    val prefs = context.getSharedPreferences("downloads", Context.MODE_PRIVATE)
    if (prefs.getBoolean("asked_notify", false)) return false // asked once; downloads work without it
    prefs.edit().putBoolean("asked_notify", true).apply()
    return true
}

@Composable
private fun IconTextAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, null, tint = Obsidian.Selected, modifier = Modifier.size(20.dp))
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Obsidian.Selected)
    }
}

/**
 * Quality picker: Video (H.264 heights up to 1080p, each with its size) or Audio only, plus the audio quality.
 * Remembers the last choice.
 */
@Composable
fun DownloadDialog(detail: VideoDetail, onDismiss: () -> Unit, onStart: (DlRequest, String) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("downloads", Context.MODE_PRIVATE) }
    // The language track playing now (original + dubbed videos); null = the original
    val trackId = remember(detail) {
        PlayerHolder.now.value?.takeIf { it.detail.item.url == detail.item.url }?.audioTrackId
            ?: Tracks.defaultAudioId(detail.audio)
    }
    val videos = remember(detail) {
        detail.video.filter { it.videoOnly && it.mimeType == "video/mp4" && it.h264 && it.height in 1..1080 }
            .distinctBy { it.height }.sortedBy { it.height }
    }
    val audios = remember(detail) {
        Tracks.audioFor(detail.audio, trackId).filter { it.mimeType == "audio/mp4" }.distinctBy { it.bitrateKbps / 16 }.sortedBy { it.bitrateKbps }
    }
    var audioOnly by remember { mutableStateOf(prefs.getBoolean("last_audio_only", false) || videos.isEmpty()) }
    var height by remember {
        val want = prefs.getInt("last_height", 720)
        mutableStateOf(videos.filter { it.height <= want }.maxByOrNull { it.height }?.height ?: videos.firstOrNull()?.height ?: 0)
    }
    var kbps by remember {
        val want = prefs.getInt("last_kbps", 128)
        mutableStateOf(audios.minByOrNull { kotlin.math.abs(it.bitrateKbps - want) }?.bitrateKbps ?: 0)
    }
    val audio = audios.firstOrNull { it.bitrateKbps == kbps }
    val wifiWait = Downloads.wifiOnly(context) && !Downloads.onWifi(context)

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Obsidian.Panel)
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Download", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text)
            ObsidianSegmentedRow(Modifier.fillMaxWidth()) {
                if (videos.isNotEmpty()) ObsidianSegment("Video", !audioOnly) { audioOnly = false }
                ObsidianSegment("Audio only", audioOnly) { audioOnly = true }
            }
            if (!audioOnly) {
                Text("VIDEO QUALITY", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Obsidian.TextMuted)
                videos.forEach { v ->
                    ChoiceRow("${v.height}p", Format.size(v.sizeBytes + (audio?.sizeBytes ?: 0), v.sizeBytes > 0), v.height == height) { height = v.height }
                }
            }
            Text("AUDIO QUALITY", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Obsidian.TextMuted)
            audios.forEach { a ->
                val label = when {
                    a == audios.first() && audios.size > 1 -> "${a.bitrateKbps} kbps · smaller"
                    a == audios.last() && audios.size > 1 -> "${a.bitrateKbps} kbps · best"
                    else -> "${a.bitrateKbps} kbps"
                }
                ChoiceRow(label, if (audioOnly) Format.size(a.sizeBytes, a.sizeBytes > 0) else null, a.bitrateKbps == kbps) { kbps = a.bitrateKbps }
            }
            Text(
                Downloads.locationName(context) + if (wifiWait) " · starts when on Wi-Fi" else "",
                fontSize = 12.sp, color = Obsidian.TextDim
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                ObsidianTextAction("Cancel", onDismiss)
                ObsidianTextAction("Download", {
                    if (audio == null) return@ObsidianTextAction
                    val req = DlRequest(audioOnly, if (audioOnly) 0 else height, audio.bitrateKbps, trackId)
                    onStart(req, if (audioOnly) "Audio · ${audio.bitrateKbps} kbps" else "${height}p")
                })
            }
        }
    }
}

@Composable
private fun ChoiceRow(label: String, size: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
            .background(if (selected) Obsidian.Selected.copy(alpha = 0.18f) else Obsidian.Track)
            .clickable(onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Obsidian.Text else Obsidian.TextMuted, modifier = Modifier.weight(1f))
        if (!size.isNullOrBlank()) Text(size, fontSize = 12.sp, color = Obsidian.TextMuted)
    }
}
