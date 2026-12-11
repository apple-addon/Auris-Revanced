package com.music.bitchord.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.ic_dolby_mark
import com.music.bitchord.sharedui.resources.ic_lossless
import org.jetbrains.compose.resources.painterResource

/** The audio formats Apple Music marks with a logo and a label. */
enum class AppleAudioBadgeKind { DOLBY_ATMOS, LOSSLESS, HI_RES_LOSSLESS }

/** Apple's own label (the addon's `audioBadges`) as a badge, or null for any other text. */
fun appleAudioBadgeKind(label: String): AppleAudioBadgeKind? = when (label.trim().lowercase()) {
    "dolby atmos", "atmos" -> AppleAudioBadgeKind.DOLBY_ATMOS
    "hi-res lossless", "hi-res", "hires lossless" -> AppleAudioBadgeKind.HI_RES_LOSSLESS
    "lossless", "alac" -> AppleAudioBadgeKind.LOSSLESS
    else -> null
}

/**
 * Apple Music's audio-format badge: the logo, then the label.
 *
 * Dolby Atmos is drawn the way Apple draws it: the solid double-D, "Dolby" in
 * bold and "Atmos" in the regular weight, with no box. Lossless and Hi-Res
 * Lossless carry Apple's waveform glyph. The logo is sized from [style]'s
 * font size, so one badge reads right in a 11 sp page caption and in the
 * player's 14 sp one.
 */
@Composable
fun AppleAudioBadge(
    kind: AppleAudioBadgeKind,
    color: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
    hiResLabel: String = "Hi-Res Lossless",
    losslessLabel: String = "Lossless",
) {
    val fontSize = if (style.fontSize.isSp) style.fontSize.value else 12f
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        when (kind) {
            AppleAudioBadgeKind.DOLBY_ATMOS -> {
                // The mark's cap height matches the text's: about 0.74 em.
                val height = (fontSize * 0.74f).dp
                Icon(
                    painter = painterResource(Res.drawable.ic_dolby_mark),
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(width = height * 1.47f, height = height),
                )
                Spacer(Modifier.width((fontSize * 0.18f).dp))
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Dolby") }
                        withStyle(SpanStyle(fontWeight = FontWeight.Normal)) { append(" Atmos") }
                    },
                    style = style,
                    color = color,
                    maxLines = 1,
                )
            }
            AppleAudioBadgeKind.LOSSLESS, AppleAudioBadgeKind.HI_RES_LOSSLESS -> {
                val height = (fontSize * 0.62f).dp
                Icon(
                    painter = painterResource(Res.drawable.ic_lossless),
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(width = height * 1.874f, height = height),
                )
                Spacer(Modifier.width((fontSize * 0.25f).dp))
                Text(
                    text = if (kind == AppleAudioBadgeKind.HI_RES_LOSSLESS) hiResLabel else losslessLabel,
                    style = style,
                    color = color,
                    maxLines = 1,
                )
            }
        }
    }
}

