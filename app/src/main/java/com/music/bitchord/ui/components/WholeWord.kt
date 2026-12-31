package com.music.bitchord.ui.components

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

/**
 * [Text] for a label in a narrow place. "Songs" fits there, "Воспроизведение" does not, and
 * on a small phone with large letters it was broken in two: a single word is written smaller instead, down to little more than half.
 */
@Composable
internal fun WholeWord(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textAlign: TextAlign = TextAlign.Unspecified,
    maxLines: Int = 2,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    style: TextStyle = LocalTextStyle.current,
) {
    val own = style.merge(
        color = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } },
        fontSize = fontSize, lineHeight = lineHeight, fontWeight = fontWeight, letterSpacing = letterSpacing, textAlign = textAlign,
    )
    val full = if (own.fontSize.isSpecified) own.fontSize else 14.sp
    if (text.trim().any { it == ' ' || it == '-' }) {
        // It has a place to break, and a row as high as its content can ask how high that is.
        return Text(text, modifier, style = own, maxLines = maxLines, overflow = overflow)
    }
    BasicText(
        text = text, modifier = modifier, style = own.copy(fontSize = full), maxLines = 1, overflow = overflow,
        autoSize = TextAutoSize.StepBased(minFontSize = full * 0.55f, maxFontSize = full, stepSize = 0.5.sp),
    )
}
