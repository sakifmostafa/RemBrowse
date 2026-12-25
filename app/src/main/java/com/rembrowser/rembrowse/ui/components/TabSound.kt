package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.TabSound

private fun iconOf(sound: TabSound) = when (sound) {
    TabSound.PLAYING -> Icons.AutoMirrored.Outlined.VolumeUp
    TabSound.MUTED -> Icons.AutoMirrored.Outlined.VolumeOff
}

/** A small speaker, crossed out when muted, over the corner of a tab's site icon on the rail. */
@Composable
internal fun TabSoundBadge(sound: TabSound, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(18.dp)
            .background(MaterialTheme.colorScheme.surface, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        // The tile says it in words (its state description)
        Icon(iconOf(sound), contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(14.dp))
    }
}

/** The same beside a tab's title in the tab switcher. */
@Composable
internal fun TabSoundIcon(sound: TabSound, modifier: Modifier = Modifier) {
    Icon(
        iconOf(sound),
        contentDescription = sound.label,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.size(18.dp)
    )
}

/** "Mute tab" or "Unmute tab", in the menu of a tab with sound. */
@Composable
internal fun MuteTabMenuItem(sound: TabSound, onSetMuted: (Boolean) -> Unit, testTag: String) {
    val muted = sound == TabSound.MUTED
    RemMenuItem(
        text = { Text(if (muted) "Unmute tab" else "Mute tab") },
        onClick = { onSetMuted(!muted) },
        modifier = Modifier.testTag(testTag)
    )
}
