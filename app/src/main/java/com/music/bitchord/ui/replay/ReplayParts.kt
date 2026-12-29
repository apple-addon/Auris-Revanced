package com.music.bitchord.ui.replay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import com.music.bitchord.words.pluralStringResource
import com.music.bitchord.words.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.music.bitchord.R
import com.music.bitchord.data.stats.ReplayPeriod
import com.music.bitchord.data.stats.ReplaySummary
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.theme.AccentRed
import com.music.bitchord.words.words

private fun ink(dark: Boolean) = if (dark) Color.White else Color.Black

@Composable
internal fun ReplaySection(text: String, dark: Boolean) = Text(
    text = text,
    style = MaterialTheme.typography.headlineMedium,
    fontWeight = FontWeight.W800,
    color = ink(dark),
    modifier = Modifier.padding(top = 8.dp, bottom = 10.dp),
)

/** The opening card: how long, day by day or month by month, and the two things to do with a Replay. */
@Composable
internal fun ReplayHero(summary: ReplaySummary, dark: Boolean, wide: Boolean, onPlay: () -> Unit, onShare: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val ink = ink(dark)
    val numbers: @Composable (Modifier) -> Unit = { at ->
        Column(at) {
            Text(
                text = formatMinutes(summary.totalMs),
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.W800,
                color = ink,
                maxLines = 1,
            )
            Text(
                text = stringResource(R.string.minutes_listened),
                style = MaterialTheme.typography.titleMedium,
                color = ink.copy(alpha = 0.7f),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = listOfNotNull(
                    context.replayCount(summary.totalPlays, R.plurals.replay_play_count),
                    summary.daysListened.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.replay_days_with_music, it, it) },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = ink.copy(alpha = 0.55f),
            )
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier
                        .weight(1f, fill = false)
                        .clip(CircleShape)
                        .background(ink)
                        .clickable(onClick = onPlay)
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val on = if (dark) Color.Black else Color.White
                    Icon(BitChordIcons.Play, contentDescription = null, tint = on, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(9.dp))
                    Text(stringResource(R.string.play_your_replay), style = MaterialTheme.typography.titleMedium, color = on, textAlign = TextAlign.Center)
                }
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(ink.copy(alpha = 0.14f)).clickable(onClick = onShare),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.IosShare, contentDescription = stringResource(R.string.share_my_replay), tint = ink, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
    val card = modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(ink.copy(alpha = 0.10f)).padding(20.dp)
    if (wide) {
        Row(card, horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.Bottom) {
            numbers(Modifier.weight(0.8f))
            ListeningBars(summary, dark, Modifier.weight(1.2f))
        }
    } else {
        Column(card) {
            numbers(Modifier)
            Spacer(Modifier.height(22.dp))
            ListeningBars(summary, dark)
        }
    }
}

/** A bar for each day or month. The best one is in colour; a tap says what any of them stands for. */
@Composable
private fun ListeningBars(summary: ReplaySummary, dark: Boolean, modifier: Modifier = Modifier) {
    val bars = summary.bars
    if (bars.none { it.ms > 0 }) return
    val context = LocalContext.current
    val best = remember(bars) { bars.indices.maxBy { bars[it].ms } }
    var chosen by remember(bars) { mutableStateOf(best) }
    val line = "${formatBar(context, bars[chosen].key)} · ${formatListening(context, bars[chosen].ms)}"
    Column(modifier) {
        Text(line, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.W600, color = ink(dark).copy(alpha = 0.8f))
        Spacer(Modifier.height(10.dp))
        Bars(bars.map { it.ms }, chosen, dark, 92, line) { chosen = it }
        Spacer(Modifier.height(6.dp))
        val month = bars.first().key.length > 7
        val ends = if (month) listOf("1", ((bars.size + 1) / 2).toString(), bars.size.toString())
        else listOf(bars.first().key, bars.last().key).map { formatBar(context, it).let { name -> if (summary.period == ReplayPeriod.THIS_YEAR) name.substringBefore(' ') else name } }
        Under(ends, dark)
    }
}

/** The 24 hours of a day, and when the most was heard. */
@Composable
internal fun ListeningHours(summary: ReplaySummary, dark: Boolean) {
    val peak = summary.peakHour ?: return
    val context = LocalContext.current
    var chosen by remember(summary) { mutableStateOf(peak) }
    Column(Modifier.padding(bottom = 20.dp)) {
        ReplaySection(stringResource(R.string.replay_when), dark)
        val line = if (chosen == peak) stringResource(R.string.listen_most_around, formatHour(context, peak))
        else "${formatHour(context, chosen)} · ${formatListening(context, summary.hourOfDay[chosen])}"
        Text(line, style = MaterialTheme.typography.bodyMedium, color = ink(dark).copy(alpha = 0.6f))
        Spacer(Modifier.height(14.dp))
        Bars(summary.hourOfDay, chosen, dark, 76, line) { chosen = it }
        Spacer(Modifier.height(6.dp))
        Under(listOf(0, 6, 12, 18, 23).map { formatHour(context, it) }, dark)
        summary.busiestDay?.let {
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.biggest_day_note, formatDay(context, it), formatListening(context, summary.busiestDayMs)),
                style = MaterialTheme.typography.bodyMedium,
                color = ink(dark).copy(alpha = 0.6f),
            )
        }
    }
}

@Composable
private fun Under(texts: List<String>, dark: Boolean) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    texts.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = ink(dark).copy(alpha = 0.45f), maxLines = 1) }
}

/** They grow from the foot when they first come into sight, and when they are the bars of another period. */
@Composable
private fun Bars(values: List<Long>, chosen: Int, dark: Boolean, tall: Int, says: String, onChoose: (Int) -> Unit) {
    val ink = ink(dark)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val grown = remember { Animatable(0f) }
    LaunchedEffect(values.size) {
        grown.snapTo(0f)
        grown.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
    }
    val most = remember(values) { values.maxOrNull()?.coerceAtLeast(1L) ?: 1L }
    fun nth(index: Int) = if (rtl) values.lastIndex - index else index
    Box(
        Modifier
            .fillMaxWidth()
            .height(tall.dp)
            .semantics { contentDescription = says }
            .pointerInput(values, rtl) {
                detectTapGestures { at -> onChoose(nth((at.x / size.width * values.size).toInt().coerceIn(0, values.lastIndex))) }
            }
            .drawBehind {
                val step = size.width / values.size
                val wide = (step * 0.62f).coerceAtMost(26.dp.toPx())
                val round = CornerRadius(minOf(wide / 2f, 5.dp.toPx()))
                values.indices.forEach { place ->
                    val index = nth(place)
                    val value = values[index]
                    // Something heard is always a bar, nothing a dot on the ground.
                    val high = if (value <= 0L) 2.dp.toPx() else maxOf(size.height * (value.toFloat() / most) * grown.value, 4.dp.toPx())
                    drawRoundRect(
                        color = if (index == chosen) AccentRed else ink.copy(alpha = if (value > 0L) 0.42f else 0.16f),
                        topLeft = Offset(place * step + (step - wide) / 2f, size.height - high),
                        size = Size(wide, high),
                        cornerRadius = round,
                    )
                }
            },
    )
}

/** What was reached, and how far it is to the next. */
@Composable
internal fun Milestones(summary: ReplaySummary, dark: Boolean) {
    val context = LocalContext.current
    val ink = ink(dark)
    @Composable
    fun of(kind: MilestoneKind, count: Long): String = context.words(
        when (kind) {
            MilestoneKind.MINUTES -> R.plurals.replay_minutes_unit
            MilestoneKind.SONGS -> R.plurals.replay_song_count
            MilestoneKind.ARTISTS -> R.plurals.replay_artist_count
        },
        count.toInt(), grouped(count),
    )
    Column(Modifier.padding(bottom = 20.dp)) {
        ReplaySection(stringResource(R.string.replay_milestones), dark)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            summary.milestones().forEach { step ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(ink.copy(alpha = 0.09f)).padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = of(step.kind, step.value),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.W700,
                            color = ink,
                            modifier = Modifier.weight(1f),
                        )
                        step.next?.let {
                            Text(
                                text = stringResource(R.string.replay_next_step, grouped(it)),
                                style = MaterialTheme.typography.bodyMedium,
                                color = ink.copy(alpha = 0.55f),
                                textAlign = TextAlign.End,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                    Box(
                        Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(ink.copy(alpha = 0.14f)).drawBehind {
                            val done = maxOf(size.width * step.progress, size.height)
                            drawRoundRect(AccentRed, Offset(if (rtl) size.width - done else 0f, 0f), Size(done, size.height), CornerRadius(size.height / 2f))
                        },
                    )
                }
            }
        }
    }
}

/** How many different ones, and the longest run of days. */
@Composable
internal fun Numbers(summary: ReplaySummary, dark: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.padding(bottom = 24.dp)) {
        ReplaySection(stringResource(R.string.listening_shape), dark)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile(stringResource(R.string.songs), summary.distinctSongs.toString(), dark, Modifier.weight(1f))
            StatTile(stringResource(R.string.artists), summary.distinctArtists.toString(), dark, Modifier.weight(1f))
            StatTile(stringResource(R.string.albums), summary.distinctAlbums.toString(), dark, Modifier.weight(1f))
        }
        if (summary.longestRun > 1) {
            Spacer(Modifier.height(12.dp))
            Text(
                pluralStringResource(R.plurals.replay_run_of_days, summary.longestRun, summary.longestRun),
                style = MaterialTheme.typography.bodyMedium,
                color = ink(dark).copy(alpha = 0.6f),
            )
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, dark: Boolean, modifier: Modifier = Modifier) {
    val ink = ink(dark)
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(ink.copy(alpha = 0.09f)).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.W800, color = ink)
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = ink.copy(alpha = 0.6f), textAlign = TextAlign.Center)
    }
}
