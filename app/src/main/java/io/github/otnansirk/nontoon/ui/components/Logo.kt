package io.github.otnansirk.nontoon.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.otnansirk.nontoon.ui.AppIcon
import io.github.otnansirk.nontoon.ui.theme.Obsidian

/** Nontoon wordmark: the chosen app icon's logo, then the name. */
@Composable
fun NontoonLogo(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val icon = remember { AppIcon.current(context) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Image(painterResource(icon.logo), contentDescription = null, modifier = Modifier.height(24.dp))
        Text("Nontoon", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Obsidian.Text, letterSpacing = (-0.3).sp)
    }
}
