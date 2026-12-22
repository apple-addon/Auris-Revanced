package com.music.bitchord.ui.audio

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.music.bitchord.playback.reference.NativeSettingState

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

