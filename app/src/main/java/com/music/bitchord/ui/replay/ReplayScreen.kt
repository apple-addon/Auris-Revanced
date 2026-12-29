package com.music.bitchord.ui.replay

import com.music.bitchord.ui.components.upBesideTheButtons
import androidx.compose.runtime.remember
import com.music.bitchord.ui.components.slidingPill
import com.music.bitchord.ui.components.pillPlace
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import com.music.bitchord.ui.inOrder
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import com.music.bitchord.words.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.stats.ReplayPeriod
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.player.MeshGradientBackground
import com.music.bitchord.ui.player.rememberArtworkColors
import com.music.bitchord.ui.theme.AccentRed

/** Whether the Replay page is being shown in dark mode (vs light). */
@Composable
private fun isDarkMode(): Boolean =
    MaterialTheme.colorScheme.background.luminance() < 0.5f

/**
 * The Replay page: four headline cards, four charts and a way to play or share
 * the lot.
 *
 * ## Two ways in to the same numbers
 *
 * The headline cards also live on the Library page, where each one opens this
 * page at its matching chart. They remain here as Replay's own visual summary;
 * the ranked lists below answer the follow-up questions those cards provoke.
 *
 * ## Why the page is washed in the top song's colours
 *
 * The mesh backdrop is the player's, and that is the point: this page is about
 * one particular year of listening, and running it in the colours of the record
 * that defined that year ties the two together without a line of copy saying so.
 * It also means two people's Replays do not look alike, which a fixed brand
 * gradient could never manage.
 */
@Composable
fun ReplayScreen(
    state: ReplayState,
    /** The signed-in account name embossed on the Replay cards. */
    holder: String,
    onPeriodChange: (ReplayPeriod) -> Unit,
    onOpenStory: (ReplayStoryPage) -> Unit,
    onPlaySong: (Song) -> Unit,
    /**
     * Opens the artist's page. The browse id is null for most rows — an artist
     * is counted by name, and the id only rides along when the track that
     * credited them carried one — so the caller has to be able to find the page
     * from the name alone. Same for the album below.
     */
    onOpenArtist: (String?, String) -> Unit,
    onOpenAlbum: (String?, String, String?, String?) -> Unit,
    onShare: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    landingPage: ReplayStoryPage = ReplayStoryPage.INTRO,
) {
    val context = LocalContext.current
    // Another period comes up in the place of the last one; newer numbers of the same one are simply there.
    val swap = com.music.bitchord.ui.motion.rememberSoftSwap(state.summary, kind = state.summary?.period)
    val summary = swap.value
    val leadArtwork = summary?.songs?.firstOrNull()?.song?.thumbnailUrl
    val palette = rememberArtworkColors(leadArtwork)
    val topSongs = stringResource(R.string.top_songs)
    val topArtists = stringResource(R.string.top_artists)
    val topAlbums = stringResource(R.string.top_albums)

    // Library cards open this same page, but category cards should land on the
    // corresponding chart rather than making the user find it again. Wait for
    // a loaded summary because the loading/empty layouts do not contain these
    // keyed sections yet.
    val across = LocalConfiguration.current.screenWidthDp
    LaunchedEffect(landingPage, state.period, summary == null) {
        val target = when {
            landingPage == ReplayStoryPage.INTRO || landingPage == ReplayStoryPage.MINUTES -> 0
            summary == null || summary.isEmpty -> 0
            else -> replayChartIndex(landingPage, wide = across >= REPLAY_WIDE_FROM.value)
        }
        listState.scrollToItem(target)
    }

    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        MeshGradientBackground(palette = palette, trackKey = leadArtwork, animated = false)
        // The mesh is built to sit behind a player, where the only thing over it
        // is a handful of large controls. A page of ranked lists needs a good
        // deal more separation than that, so most of it is put back under ink.
        val dark = isDarkMode()
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        if (dark) listOf(
                            Color.Black.copy(alpha = 0.30f),
                            Color.Black.copy(alpha = 0.72f),
                            Color.Black.copy(alpha = 0.88f),
                        ) else listOf(
                            Color.White.copy(alpha = 0.25f),
                            Color.White.copy(alpha = 0.65f),
                            Color.White.copy(alpha = 0.82f),
                        ),
                    ),
                ),
        )

        val textColor = if (dark) Color.White else Color.Black
        val textVariant = if (dark) Color.White.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.55f)

        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Room for two columns: a tablet or a window on its side.
            val wide = maxWidth >= REPLAY_WIDE_FROM
            val side = PAGE_GUTTER + 4.dp + ((maxWidth - REPLAY_WIDEST) / 2).coerceAtLeast(0.dp)
            val inPage = Modifier.padding(horizontal = side)
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
            ) {
                item("heading") { Heading(state, onPeriodChange, dark, wide, inPage) }
                fun soft(key: String, content: @Composable () -> Unit) = item(key = key) { Box(with(swap) { Modifier.swapped() }) { content() } }

                when {
                    state.loading && summary == null -> soft("loading") {
                        Box(Modifier.fillMaxWidth().padding(64.dp), Alignment.Center) {
                            CircularProgressIndicator(color = textColor.copy(alpha = 0.6f))
                        }
                    }
                    summary == null || summary.isEmpty -> soft("empty") { EmptyReplay(state.period, dark) }
                    else -> {
                        soft("hero") {
                            ReplayHero(summary, dark, wide, onPlay = { onOpenStory(ReplayStoryPage.INTRO) }, onShare = onShare, modifier = inPage)
                        }
                        soft("cards") {
                            ReplayCardRow(
                                // The minutes stand above, larger.
                                cards = summary.cards(context).filter { it.page != ReplayStoryPage.MINUTES },
                                holder = holder,
                                memberSince = state.memberSince,
                                onCardClick = onOpenStory,
                                contentPadding = PaddingValues(horizontal = side),
                                // Three fill a wide page from edge to edge.
                                cardWidth = maxOf(300.dp, (this@BoxWithConstraints.maxWidth - side * 2 - 24.dp) / 3),
                                modifier = Modifier.padding(top = 18.dp, bottom = 18.dp),
                            )
                        }
                        val songs: @Composable () -> Unit = {
                            ReplayChart(topSongs, summary.songRows(CHART_LENGTH), dark) { index ->
                                summary.songs.getOrNull(index)?.let { onPlaySong(it.song) }
                            }
                        }
                        val artists: @Composable () -> Unit = {
                            ReplayChart(topArtists, summary.artistRows(CHART_LENGTH), dark, circular = true) { index ->
                                summary.artists.getOrNull(index)?.let { onOpenArtist(it.browseId, it.title) }
                            }
                        }
                        val albums: @Composable () -> Unit = {
                            ReplayChart(topAlbums, summary.albumRows(CHART_LENGTH), dark) { index ->
                                summary.albums.getOrNull(index)?.let { onOpenAlbum(it.browseId, it.title, it.subtitle, it.artworkUrl) }
                            }
                        }
                        val hours: @Composable () -> Unit = { ListeningHours(summary, dark) }
                        val steps: @Composable () -> Unit = { Milestones(summary, dark) }
                        if (wide) {
                            soft("songs") { Beside(inPage, songs) { artists(); albums() } }
                            soft("hours") { Beside(inPage, hours, steps) }
                        } else {
                            soft("songs") { Box(inPage) { songs() } }
                            soft("artists") { Box(inPage) { artists() } }
                            soft("albums") { Box(inPage) { albums() } }
                            soft("hours") { Box(inPage) { hours() } }
                            soft("steps") { Box(inPage) { steps() } }
                        }
                        soft("numbers") { Numbers(summary, dark, inPage) }
                    }
                }
            }
        }
    }
}

// ── Heading ─────────────────────────────────────────────────────────────────

@Composable
private fun Heading(state: ReplayState, onPeriodChange: (ReplayPeriod) -> Unit, dark: Boolean, wide: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val textColor = if (dark) Color.White else Color.Black
    val words: @Composable () -> Unit = {
        Column {
            Text(
                text = stringResource(R.string.replay),
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.W800,
                color = textColor,
            )
            Text(
                text = state.summary?.localizedLabel(context) ?: state.period.localizedChip(context),
                style = MaterialTheme.typography.titleMedium,
                color = textColor.copy(alpha = 0.6f),
            )
        }
    }
    if (wide && com.music.bitchord.ui.components.headInOneRow()) {
        val menuButton = com.music.bitchord.ui.components.LocalMenuButtonRoom.current
        val name = stringResource(R.string.replay)
        val whose = state.summary?.localizedLabel(context) ?: state.period.localizedChip(context)
        Row(
            Modifier
                .padding(bottom = 6.dp)
                .upBesideTheButtons { com.music.bitchord.ui.components.WAY_BACK + menuButton() }
                .fillMaxWidth()
                .padding(end = PAGE_GUTTER + 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f)) {
                Text(name, Modifier.alignByBaseline(), color = textColor, fontWeight = FontWeight.W800, maxLines = 1, style = MaterialTheme.typography.displayLarge)
                Text(whose, Modifier.alignByBaseline().padding(start = 10.dp), color = textColor.copy(alpha = 0.6f), maxLines = 1, style = MaterialTheme.typography.titleMedium)
            }
            PeriodPicker(state.period, onPeriodChange, dark)
        }
    } else if (wide) {
        Row(modifier.fillMaxWidth().padding(top = 8.dp, bottom = 18.dp), verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f)) { words() }
            PeriodPicker(state.period, onPeriodChange, dark)
        }
    } else {
        Column(modifier.padding(top = 20.dp, bottom = 18.dp)) {
            words()
            Spacer(Modifier.height(14.dp))
            PeriodPicker(state.period, onPeriodChange, dark)
        }
    }
}

/**
 * The three stretches a Replay can cover.
 *
 * Months and years rather than a date range, because that is the granularity the
 * listening is actually kept at — see [com.music.bitchord.data.stats.ListeningStats].
 * A "last 30 days" chip would have to be answered from monthly totals, which
 * would make it a lie for the first thirty days of every month.
 */
@Composable
private fun PeriodPicker(selected: ReplayPeriod, onSelect: (ReplayPeriod) -> Unit, dark: Boolean) {
    val context = LocalContext.current
    val textColor = if (dark) Color.White else Color.Black
    val places = remember { com.music.bitchord.ui.components.PillPlaces() }
    Row(
        // Large text makes the three wider than the page; they move then.
        Modifier
            .horizontalScroll(rememberScrollState())
            .clip(RoundedCornerShape(12.dp))
            .background(textColor.copy(alpha = 0.10f))
            .slidingPill(places, selected.ordinal, textColor.copy(alpha = 0.92f), if (dark) Color.Black else Color.White, corner = 10.dp)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ReplayPeriod.entries.forEachIndexed { index, period ->
            Text(
                text = period.localizedChip(context),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.W700,
                maxLines = 1,
                softWrap = false,
                color = textColor.copy(alpha = 0.75f),
                modifier = Modifier
                    .pillPlace(places, index)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelect(period) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

// ── The cards ───────────────────────────────────────────────────────────────

/**
 * The wallet of cards, wherever it is drawn.
 *
 * It lives on the Library page rather than here — see [ReplayScreen]'s note on
 * where each half of Replay belongs — but it is defined alongside the page it
 * summarises, because the two have to keep saying the same thing.
 */
@Composable
internal fun ReplayCardRow(
    cards: List<ReplayHeroCard>,
    holder: String,
    memberSince: String?,
    onCardClick: (ReplayStoryPage) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = PAGE_GUTTER + 4.dp),
    cardWidth: Dp = 300.dp,
) {
    LazyRow(
        modifier = modifier,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(cards, key = { it.label }) { card ->
            ReplayCreditCard(
                label = card.label,
                value = card.value,
                detail = card.detail,
                artworkUrl = card.artworkUrl,
                holder = holder,
                memberSince = memberSince,
                onClick = { onCardClick(card.page) },
                modifier = Modifier.width(cardWidth),
            )
        }
    }
}

/** Which item of the page a chart is, after the heading, the opening card and the row of cards. */
private fun replayChartIndex(page: ReplayStoryPage, wide: Boolean): Int = when (page) {
    ReplayStoryPage.SONGS -> 3
    ReplayStoryPage.ARTISTS -> if (wide) 3 else 4
    ReplayStoryPage.ALBUMS -> if (wide) 3 else 5
    else -> 0
}

/** One chart: its title and its rows, or nothing at all. */
@Composable
private fun ReplayChart(title: String, rows: List<ReplayRow>, dark: Boolean, circular: Boolean = false, onClick: (Int) -> Unit) {
    if (rows.isEmpty()) return
    Column(Modifier.padding(bottom = 20.dp)) {
        ReplaySection(title, dark)
        rows.forEach { row -> ReplayChartRow(row, circular, dark) { onClick(row.rank - 1) } }
    }
}

/** Two halves of a wide page. */
@Composable
private fun Beside(modifier: Modifier, first: @Composable () -> Unit, second: @Composable () -> Unit) =
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
        Column(Modifier.weight(1f)) { first() }
        Column(Modifier.weight(1f)) { second() }
    }

@Composable
private fun ReplayChartRow(row: ReplayRow, circular: Boolean, dark: Boolean, onClick: () -> Unit) {
    val textColor = if (dark) Color.White else Color.Black
    val textVariant = if (dark) Color.White.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.55f)
    val shape = if (circular) CircleShape else RoundedCornerShape(6.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RankBadge(row.rank, AccentRed, ink = textColor)
        if (row.artworkUrl != null) {
            AsyncImage(
                model = row.artworkUrl.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(shape),
            )
        } else {
            InitialTile(row.title, 48.dp, shape)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = row.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.W600,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(row.subtitle?.inOrder(), formatListening(LocalContext.current, row.ms))
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = textVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (row.plays > 0) {
            Spacer(Modifier.width(10.dp))
            Text(
                text = row.plays.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = textColor.copy(alpha = 0.45f),
            )
        }
    }
}

// ── Tail ────────────────────────────────────────────────────────────────────

@Composable
private fun EmptyReplay(period: ReplayPeriod, dark: Boolean) {
    val emptyColor = if (dark) Color.White else Color.Black
    val emptyVariant = if (dark) Color.White.copy(alpha = 0.4f) else Color.Black.copy(alpha = 0.4f)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = BitChordIcons.Clock,
            contentDescription = null,
            tint = emptyVariant,
            modifier = Modifier.size(44.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.not_enough_listening),
            style = MaterialTheme.typography.titleLarge,
            color = emptyColor,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = when (period) {
                ReplayPeriod.THIS_MONTH -> stringResource(R.string.not_enough_this_month)
                else -> stringResource(R.string.replay_empty_description)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = emptyColor.copy(alpha = 0.6f),
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * How far down each chart the page goes.
 *
 * Five. Ten was the first guess and it made the page a scroll of forty rows
 * whose second half nobody has an opinion about — a top five is a result, and a
 * top ten is a list.
 */
private const val CHART_LENGTH = 5

/** From this width the charts stand beside each other. */
private val REPLAY_WIDE_FROM = 760.dp

/** Lines longer than this are not read across. */
private val REPLAY_WIDEST = 1160.dp
