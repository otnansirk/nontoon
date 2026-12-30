package io.github.otnansirk.nontoon

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.otnansirk.nontoon.ui.components.ObsidianCard
import io.github.otnansirk.nontoon.ui.components.ObsidianSegment
import io.github.otnansirk.nontoon.ui.components.ObsidianSegmentedRow
import io.github.otnansirk.nontoon.ui.theme.NontoonTheme
import io.github.otnansirk.nontoon.ui.theme.Obsidian

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { NontoonTheme { PlaceholderHome() } }
    }
}

/** Phase 0 placeholder: proves the theme and components. Replaced by the real Home in phase 2. */
@Composable
private fun PlaceholderHome() {
    var tab by remember { mutableStateOf(0) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Obsidian.Background)
            .safeDrawingPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        Text("Nontoon", style = MaterialTheme.typography.titleLarge)
        ObsidianSegmentedRow(Modifier.widthIn(max = 420.dp)) {
            ObsidianSegment("Trending", tab == 0) { tab = 0 }
            ObsidianSegment("History", tab == 1) { tab = 1 }
        }
        ObsidianCard(Modifier.widthIn(max = 420.dp)) {
            Text(
                "Skeleton ready. Search, trending and the player come next.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(vertical = 10.dp)
            )
        }
    }
}

@Preview(widthDp = 1024, heightDp = 600)
@Composable
private fun PlaceholderHomePreview() {
    NontoonTheme { PlaceholderHome() }
}
