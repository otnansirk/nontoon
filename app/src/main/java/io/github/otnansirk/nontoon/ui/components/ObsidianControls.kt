package io.github.otnansirk.nontoon.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.otnansirk.nontoon.ui.theme.Obsidian

/** Borderless panel (12 dp corners) used for grouped content. */
@Composable
fun ObsidianCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Obsidian.Panel)
            .padding(horizontal = 14.dp, vertical = 4.dp),
        content = content
    )
}

/** 1 dp divider between rows. */
@Composable
fun ObsidianHairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Obsidian.Hairline))
}

/** Single-select segmented control: selected = soft silver with dark text, others = dark track. */
@Composable
fun ObsidianSegmentedRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Obsidian.Track)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        content = content
    )
}

@Composable
fun RowScope.ObsidianSegment(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .weight(1f)
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Obsidian.Selected else Obsidian.Track)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) Obsidian.Background else Obsidian.TextMuted
        )
    }
}

/** Text-only action with a 44 dp touch target. */
@Composable
fun ObsidianTextAction(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Obsidian.Selected)
    }
}

/** On/off switch: silver track when on, dark track when off; 48 dp touch target. */
@Composable
fun ObsidianToggle(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(width = 56.dp, height = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onChange(!checked) },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(width = 44.dp, height = 24.dp).clip(RoundedCornerShape(12.dp))
                .background(if (checked) Obsidian.Selected else Obsidian.Track)
                .padding(3.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(Modifier.size(18.dp).clip(RoundedCornerShape(9.dp)).background(if (checked) Obsidian.Background else Obsidian.TextDim))
        }
    }
}
