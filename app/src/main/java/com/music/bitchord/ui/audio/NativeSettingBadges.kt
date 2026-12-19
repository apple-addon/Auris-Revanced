package com.music.bitchord.ui.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.music.bitchord.playback.reference.NativeSettingState
import com.music.bitchord.playback.reference.describe

/** How one native readback is presented: never a bare boolean. */
enum class NativeBadgeTone { VERIFIED, MISMATCH, ERROR }

fun NativeSettingState<*>.badgeTone(): NativeBadgeTone = when (this) {
    is NativeSettingState.Verified -> NativeBadgeTone.VERIFIED
    is NativeSettingState.ReadbackMismatch -> NativeBadgeTone.MISMATCH
    is NativeSettingState.Error -> NativeBadgeTone.ERROR
}

@Composable
private fun NativeBadgeTone.containerColor(): Color = when (this) {
    NativeBadgeTone.VERIFIED -> MaterialTheme.colorScheme.primaryContainer
    NativeBadgeTone.MISMATCH -> MaterialTheme.colorScheme.tertiaryContainer
    NativeBadgeTone.ERROR -> MaterialTheme.colorScheme.errorContainer
}

