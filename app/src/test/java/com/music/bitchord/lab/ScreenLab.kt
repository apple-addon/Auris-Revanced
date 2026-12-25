package com.music.bitchord.lab

import androidx.compose.ui.semantics.AccessibilityAction
import com.music.bitchord.ui.player.PlaybackDirection
import com.music.bitchord.ui.screens.JoinPartySheet
import com.music.bitchord.ui.screens.InviteSheet
import com.music.bitchord.ui.screens.CreatePartySheet
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.remember
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.ui.player.NowPlayingScreen
import com.music.bitchord.ui.replay.ReplayState
import com.music.bitchord.ui.replay.ReplayScreen
import com.music.bitchord.data.stats.ReplaySummary
import com.music.bitchord.data.stats.ReplayPeriod
import com.music.bitchord.data.stats.RankedSong
import com.music.bitchord.data.stats.RankedEntry
import com.music.bitchord.ui.components.AppleCreditsSheet
import com.music.bitchord.data.apple.AppleCreditsResponse
import com.music.bitchord.data.apple.AppleCreditSection
import com.music.bitchord.data.apple.AppleCreditArtist
import com.music.bitchord.ui.screens.SearchScreen
import com.music.bitchord.ui.screens.AppleTvPlusScreen
import com.music.bitchord.ui.screens.ApplePeopleScreen
import com.music.bitchord.ui.screens.AppleHomeScreen
import com.music.bitchord.ui.screens.AppleChartsScreen
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.apple.AppleTvPlusShelf
import com.music.bitchord.data.apple.AppleTvPlusPage
import com.music.bitchord.data.apple.AppleTvPlusItem
import com.music.bitchord.data.apple.AppleSocialProfileEnvelope
import com.music.bitchord.data.apple.AppleSocialProfile
import androidx.core.view.children
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.node.RootForTest
import android.view.ViewGroup
import android.view.View
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.auth.AuthStore
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioQuality
import com.music.bitchord.data.model.UiState
import com.music.bitchord.ui.components.BrowseActionsSheet
import com.music.bitchord.ui.components.BrowseTarget
import com.music.bitchord.ui.components.SongActionsPresentation
import com.music.bitchord.ui.components.SongActionsSheet
import com.music.bitchord.ui.screens.HistoryScreen
import com.music.bitchord.ui.screens.PlaylistImportScreen
import com.music.bitchord.ui.screens.QualitySheet
import com.music.bitchord.ui.screens.QualityTarget
import com.music.bitchord.ui.screens.SupportScreen
import com.music.bitchord.ui.player.AndroidPlayerHost
import com.music.bitchord.ui.player.PlayerPlatform
import com.music.bitchord.ui.theme.BitChordTheme
import com.music.bitchord.ui.screens.SupportMessageScreen
import com.music.bitchord.ui.screens.SourcesScreen
import com.music.bitchord.ui.screens.SettingsScreen
import com.music.bitchord.ui.screens.SettingsCategory
import com.music.bitchord.ui.screens.PlanNeededPage
import com.music.bitchord.ui.screens.PartyLanding
import com.music.bitchord.ui.screens.OfflineModePage
import com.music.bitchord.ui.screens.HelpScreen
import com.music.bitchord.ui.screens.DetailScreen
import com.music.bitchord.ui.screens.AudiophileAudioScreen
import com.music.bitchord.ui.screens.AppleAddonDashboardScreen
import com.music.bitchord.ui.screens.AddonPlansScreen
import com.music.bitchord.ui.onboarding.SoundStep
import com.music.bitchord.ui.onboarding.SignInState
import com.music.bitchord.ui.onboarding.OnbPillButton
import com.music.bitchord.ui.onboarding.DoneStep
import com.music.bitchord.ui.onboarding.AccountStep
import com.music.bitchord.data.settings.DownloadQuality
import com.music.bitchord.data.model.DetailPage
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/**
 * Draws pages of the app to pictures on the build machine, no phone needed:
 * every language, light and dark, narrow and wide, large text.
 *
 *     SCREEN_LAB=/some/folder gbuild ./gradlew :app:testDevDebugUnitTest --tests '*ScreenLab*'
 *
 * Without SCREEN_LAB it does nothing. Covers and glass are missing in the
 * pictures; words, sizes, order and colours are the real ones.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
class ScreenLab {
    /** [size] stands for the page's own height: a list longer than the screen is drawn whole. */
    private class Look(val name: String, val qualifiers: String, val font: Float = 1f)

    private val looks = listOf(
        Look("en", "en-rUS-w411dp-%s-night-420dpi"),
        Look("hi", "hi-rIN-w360dp-%s-night-320dpi"),
        Look("ur", "ur-rPK-ldrtl-w360dp-%s-night-320dpi"),
        Look("light", "en-rUS-w411dp-%s-notnight-420dpi"),
        Look("large", "en-rUS-w360dp-%s-night-320dpi", font = 1.5f),
    )

    private fun song(id: String, title: String, artist: String) = Song(
        videoId = com.music.bitchord.data.sources.SourceRegistry.trackKey("lab", id),
        title = title,
        artist = artist,
        thumbnailUrl = null,
        albumId = AppleSources.ALBUM_PREFIX + "1440873107",
        albumName = "Starboy",
    )

    private val songs = listOf(
        song("1440873515", "Starboy (feat. Daft Punk)", "The Weeknd"),
        song("1440873516", "Maharani (From \u201cPooja Meri Jaan\u201d) [Extended Festival Version] - Remastered 2026", "Vishal Mishra, Hansika Pareek, Anantha Sriram & Raj Shekhar"),
        song("1440873517", "\u0924\u0941\u092e \u0939\u0940 \u0939\u094b", "Arijit Singh"),
    )

    private val pages: Map<String, @Composable () -> Unit> = linkedMapOf(
        "songmenu" to {
            Sheet {
                SongActionsSheet(
                    song = songs[1], signedIn = true, likeStatus = LikeStatus.INDIFFERENT, canFavourite = true, appleAccount = true,
                    onPlayNext = {}, onAddToQueue = {}, onDownload = {}, onToggleLike = {}, onToggleDislike = {}, onTogglePin = {},
                    onViewCredits = {}, onShare = {}, onAddToPlaylist = {}, onAddToFolder = {}, onOpenAlbum = {}, onOpenArtist = {},
                    showSleepTimer = true,
                )
            }
        },
        "albummenu" to {
            Sheet {
                BrowseActionsSheet(
                    target = BrowseTarget(browseId = AppleSources.ALBUM_PREFIX + "1", title = songs[1].title, subtitle = songs[1].artist, type = BrowseType.ALBUM),
                    onPlayNext = {}, onAddToQueue = {}, onPlay = {}, onShuffle = {}, onOpen = {}, onDownloadAll = {}, onAddToPlaylist = {},
                    onTogglePin = {}, onShare = {}, onToggleSavedVideo = {}, onDelete = {}, presentation = SongActionsPresentation.Sheet,
                )
            }
        },
        "history" to {
            val now = System.currentTimeMillis()
            HistoryScreen(
                state = UiState.Success(songs), heardAt = songs.mapIndexed { i, s -> s.videoId to now - i * 30 * 3_600_000L }.toMap(),
                listState = rememberLazyListState(), onSongClick = { _, _ -> }, onSongLongPress = {}, onSongSwipe = {}, onRetry = {},
                contentPadding = PaddingValues(top = 90.dp), currentSong = songs[0], isPlaying = true,
            )
        },
        "import" to {
            PlaylistImportScreen(accounts = emptyList(), listState = rememberLazyListState(), contentPadding = PaddingValues(top = 60.dp), onBrought = {})
        },
        "support" to { SupportScreen(PaddingValues(top = 60.dp), {}, {}) },
        "history_empty" to {
            HistoryScreen(UiState.Success(emptyList()), emptyMap(), rememberLazyListState(), { _, _ -> }, {}, {}, {}, PaddingValues(top = 90.dp))
        },
        "help" to { HelpScreen(PaddingValues(top = 60.dp)) },
        "message" to { SupportMessageScreen(PaddingValues(top = 60.dp)) },
        "plans" to { AddonPlansScreen(PaddingValues(top = 60.dp)) },
        "planneeded" to { PlanNeededPage("Library", PaddingValues(top = 60.dp), {}) },
        "offline" to { OfflineModePage("Radio", PaddingValues(top = 60.dp), {}) },
        "dashboard" to { AppleAddonDashboardScreen(PaddingValues(top = 60.dp), {}, {}, {}) },
        "sources" to { SourcesScreen(PaddingValues(top = 60.dp), {}, {}, {}) },
        "party" to { PartyLanding(null, true, {}, {}) },
        "sound" to { AudiophileAudioScreen(contentPadding = PaddingValues(top = 60.dp), onExit = {}) },
        "setup_sound" to Dark {
            SoundStep(AudioQuality.LOSSLESS, AudioQuality.LOW, DownloadQuality.LOSSLESS, 0, {}, {}, {}, {}) { OnbPillButton("Continue", {}) }
        },
        "setup_account" to Dark { AccountStep(SignInState(false, null, false), {}, {}) { OnbPillButton("Continue", {}) } },
        "setup_done" to Dark { DoneStep(AudioQuality.LOSSLESS, true) { OnbPillButton("Continue", {}) } },
        "album" to { Album(DetailPage(AppleSources.ALBUM_PREFIX + "1", songs[1].title, songs[1].artist, null, UiState.Success(songs), BrowseType.ALBUM, description = "A heist takes 12 months to plan.", appleCatalogue = true)) },
        "album_failed" to { Album(DetailPage(AppleSources.ALBUM_PREFIX + "1", "Starboy", "The Weeknd", null, UiState.Error("No internet connection"), BrowseType.ALBUM, appleCatalogue = true)) },
        "local_album" to { Album(DetailPage("local:1", "Starboy", "The Weeknd", null, UiState.Success(songs), BrowseType.ALBUM, description = "A heist takes 12 months to plan.")) },
        "playlist_empty" to { Album(DetailPage(AppleSources.PAGE_PREFIX + "p.1", "Road trip", "You", null, UiState.Success(emptyList()), BrowseType.PLAYLIST)) },
        "settings" to { Settings(null) },
        "player" to { Player() },
        "player_live" to { Player(songs[0].copy(title = "Apple Music Chill", artist = "Apple Music", liveStreamUrl = "https://example.org/live.m3u8", radioKind = "live")) },
        "player_urdu" to { Player(songs[1].copy(title = "\u062a\u0645 \u06c1\u06cc \u06c1\u0648 \u0627\u0628 \u062a\u0645 \u06c1\u06cc \u06c1\u0648 \u0632\u0646\u062f\u06af\u06cc \u0627\u0628 \u062a\u0645 \u06c1\u06cc \u06c1\u0648", artist = "\u0627\u0631\u06cc\u062c\u06cc\u062a \u0633\u0646\u06af\u06be")) },
        "player_lyrics" to { Player() },
        "player_queue" to { Player() },
        "player_land" to { Player() },
        "player_lyrics_land" to { Player() },
        "player_queue_land" to { Player() },
        "credits" to {
            Sheet {
                AppleCreditsSheet(
                    state = UiState.Success(
                        AppleCreditsResponse("1", listOf(
                            AppleCreditSection("performer", "Performing Artists", listOf(AppleCreditArtist("The Weeknd", listOf("Performer", "Lead Vocals")), AppleCreditArtist("Daft Punk", listOf("Performer")))),
                            AppleCreditSection("production", "Production & Engineering", listOf(AppleCreditArtist("Doc McKinney", listOf("Producer", "Programming")))),
                        )),
                    ),
                    onDismiss = {},
                )
            }
        },
        "replay" to { Replay(summary) },
        "replay_empty" to { Replay(null) },
        "party_create" to { Sheet { CreatePartySheet(null, "Listener", {}, 8, {}, false, true, null, {}) } },
        "party_join" to { Sheet { JoinPartySheet("ABC", {}, false, true, "Could not reach the party server.", {}) } },
        "party_invite" to { Sheet { InviteSheet("AB12CD", "https://alac.in/jam/AB12CD", {}, {}) } },
        "home" to { AppleHomeScreen(state = UiState.Success(shelves), listState = rememberLazyListState(), currentSong = songs[0], isPlaying = true, onItemClick = { _, _ -> }, onRetry = {}, contentPadding = PaddingValues(top = 60.dp)) },
        "home_failed" to { AppleHomeScreen(state = UiState.Error("No internet connection"), listState = rememberLazyListState(), currentSong = null, isPlaying = false, onItemClick = { _, _ -> }, onRetry = {}, contentPadding = PaddingValues(top = 60.dp)) },
        "charts" to { AppleChartsScreen(state = UiState.Success(songs), sections = shelves.takeLast(1), listState = rememberLazyListState(), contentPadding = PaddingValues(top = 60.dp), currentSong = songs[0], isPlaying = true, onSongClick = { _, _ -> }, onItemClick = {}, onRetry = {}) },
        "search_start" to { Search("", null) },
        "search_results" to { Search("starboy", UiState.Success(songs.map { SearchResult.Track(it) } + cards.map { SearchResult.Browse(it) })) },
        "search_nothing" to { Search("qwxzv", UiState.Success(emptyList())) },
        "search_failed" to { Search("starboy", UiState.Error("No internet connection")) },
        "people" to {
            ApplePeopleScreen(
                profile = UiState.Success(AppleSocialProfileEnvelope(AppleSocialProfile(id = "1", handle = "listener", name = "A Listener", isOnboarded = true))),
                results = UiState.Success(emptyList()), query = "", onQueryChange = {}, onRetry = {}, onOpenProfile = {}, listState = rememberLazyListState(), contentPadding = PaddingValues(top = 60.dp),
            )
        },
        "tv" to {
            val item = AppleTvPlusItem(id = "1", kind = "show", type = "Show", title = "Severance", subtitle = "Thriller", description = "Mark leads a team of office workers.")
            AppleTvPlusScreen(
                home = UiState.Success(AppleTvPlusPage(shelves = listOf(AppleTvPlusShelf(id = "a", title = "Top Charts", items = listOf(item, item.copy(id = "2", title = "Slow Horses")))))),
                results = UiState.Loading, query = "", onQueryChange = {}, onRetry = {}, onItemClick = {}, listState = rememberLazyListState(), contentPadding = PaddingValues(top = 60.dp),
            )
        },
        "quality" to { Sheet { QualitySheet(QualityTarget.WIFI, AudioQuality.LOSSLESS) {} } },
    )

    private val cards = listOf(
        BrowseItem(AppleSources.ALBUM_PREFIX + "1440873107", "Starboy", "The Weeknd", null, BrowseType.ALBUM),
        BrowseItem(AppleSources.ARTIST_PREFIX + "479756766", "The Weeknd", "", null, BrowseType.ARTIST),
        BrowseItem(AppleSources.CPAGE_PREFIX + "pl.1", "The Weeknd Essentials", "Apple Music", null, BrowseType.PLAYLIST),
        BrowseItem(AppleSources.MUSIC_VIDEO_PREFIX + "5", "Starboy (feat. Daft Punk)", "The Weeknd", null, BrowseType.OTHER),
    )
    private val shelves = listOf("Top Picks for You", "Recently Played", "New Releases for You", "Stations for You").map { title ->
        HomeShelf(title, cards.map { ShelfItem(title = it.title, subtitle = it.subtitle, thumbnailUrl = null, videoId = null, browseId = it.browseId) })
    }

    private val summary = ReplaySummary(
        period = ReplayPeriod.entries.first(), label = "December", totalMs = 7_260_000, totalPlays = 42,
        songs = songs.mapIndexed { i, s -> RankedSong(s, 3_600_000L / (i + 1), 12 / (i + 1)) },
        artists = listOf(RankedEntry("The Weeknd", null, null, null, 3_600_000, 12), RankedEntry("Arijit Singh", null, null, null, 1_200_000, 4)),
        albums = listOf(RankedEntry("Starboy", "The Weeknd", null, null, 3_600_000, 12)),
        hourOfDay = List(24) { if (it in 18..22) 1_200_000L else 60_000L }, busiestDay = "2026-12-24", busiestDayMs = 3_600_000,
        distinctSongs = 12, distinctArtists = 5, distinctAlbums = 4, since = "2026-12-01",
    )

    @Composable
    private fun Replay(summary: ReplaySummary?) = ReplayScreen(
        state = ReplayState(period = ReplayPeriod.entries.first(), summary = summary, loading = false, memberSince = "11/26"), holder = "A Listener",
        onPeriodChange = {}, onOpenStory = {}, onPlaySong = {}, onOpenArtist = { _, _ -> }, onOpenAlbum = { _, _, _, _ -> }, onShare = {}, contentPadding = PaddingValues(top = 60.dp),
    )

    @Composable
    private fun Player(song: Song = songs[1]) = PlaybackDirection { TestPlayer(song) }

    @Composable
    private fun TestPlayer(song: Song) = NowPlayingScreen(
        song = song, isPlaying = true, isLoading = false, position = remember { PlaybackPosition() }, durationMs = 185_000, audioVersionSwitching = false,
        qualityUpgraded = false, queue = songs, queueIndex = 1, hasPrevious = true, hasNext = true, repeatMode = 0, shuffleEnabled = false, autoplayEnabled = true,
        signedIn = true, accountName = "Listener", likeStatus = LikeStatus.INDIFFERENT, onToggleLike = {}, onPlayPause = {}, onNext = {}, onPrevious = {}, onBlockedControl = {},
        onSeek = {}, onSeekFraction = {}, onToggleShuffle = {}, onCycleRepeat = {}, onToggleAutoplay = {}, onJumpTo = {}, onRemoveFromQueue = {}, onMoveInQueue = { _, _ -> },
        onClearQueue = {}, onOpenMenu = {}, onOpenAlbum = {}, onOpenArtist = { _, _ -> }, onOpenPlaybackSource = {}, onListenTogether = {},
        lyrics = listOf(LyricLine(0, "Tum hi ho, ab tum hi ho"), LyricLine(4_000, "Zindagi ab tum hi ho"), LyricLine(8_000, "\u0924\u0941\u092e \u0939\u0940 \u0939\u094b")),
        lyricsSource = null, lyricsProviderStates = emptyMap(), onSelectLyricsProvider = {}, lyricsUnavailable = false, lyricsOffsetOpen = false, onDismissLyricsOffset = {},
        windowWidth = LocalConfiguration.current.screenWidthDp.dp, windowHeight = LocalConfiguration.current.screenHeightDp.dp,
    )

    @Composable
    private fun Search(query: String, results: UiState<List<SearchResult>>?) = SearchScreen(
        query = query, onQueryChange = {}, filter = SearchFilter.ALL, currentSong = songs[0], isPlaying = true, onFilterChange = {}, results = results,
        loadingMore = false, onLoadMore = {}, listState = rememberLazyListState(), scrollResetTrigger = 0, focusRequested = false, onFocusHandled = {},
        onSongClick = { _, _ -> }, onSongLongPress = {}, onSongSwipe = {}, onTopResultPlay = {}, onTopResultPlaylist = {}, onBrowseClick = {}, history = emptyList(),
        suggestions = emptyList(), typeaheadResults = emptyList(), onSubmit = {}, onSuggestionClick = {}, onHistoryClick = {}, onHistoryRemove = {}, onHistoryClear = {},
        contentPadding = PaddingValues(top = 60.dp), topPadding = 60.dp,
    )

    /** The first-run pages are dark in either theme. */
    private fun Dark(page: @Composable () -> Unit): @Composable () -> Unit = {
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) { page() }
    }

    @Composable
    private fun Settings(category: String?) = SettingsScreen(
        windowWidth = 411.dp, onAudioEditor = {}, onOpenReplay = {}, onLyricsSources = {}, onTranslationLanguage = {}, onSources = {},
        onAppLanguage = {}, onSupport = {}, contentPadding = PaddingValues(top = 60.dp), category = category,
    )

    @Composable
    private fun Album(page: DetailPage) = DetailScreen(
        page = page, currentSong = songs[0], isPlaying = true, onSongClick = { _, _ -> }, onSongLongPress = {}, onSongSwipe = {},
        onShuffle = {}, onSectionItemClick = {}, onArtistClick = { _, _ -> }, onAddSuggested = {}, contentPadding = PaddingValues(top = 60.dp),
    )

    @Composable
    private fun Sheet(content: @Composable () -> Unit) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) { Column { content() } }
    }

    @Test
    fun draw() {
        val out = System.getenv("SCREEN_LAB")?.takeIf { it.isNotBlank() }
        assumeTrue("SCREEN_LAB is not set", out != null)
        val only = System.getenv("SCREEN_LAB_ONLY")?.split(',')?.filter { it.isNotBlank() }.orEmpty()
        File(out!!).mkdirs()
        PlayerPlatform.install(AndroidPlayerHost(RuntimeEnvironment.getApplication()))
        com.music.bitchord.ui.AppUi.install(com.music.bitchord.ui.AndroidAppUiHost)
        AppSettings.init(RuntimeEnvironment.getApplication(), AuthStore(RuntimeEnvironment.getApplication()))
        val failed = mutableListOf<String>()
        val rest = mutableListOf<String>()
        val english = sortedSetOf<String>()
        val hard = sortedSetOf<String>()
        // The clock moves only when told to; otherwise an endless animation never lets a page finish.
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val all = pages + SettingsCategory.entries.associate { "set_" + it.id to @Composable { Settings(it.id) } }
        for (look in looks) for ((name, page) in all) {
            if (only.isNotEmpty() && only.none { name == it || (it.endsWith("*") && name.startsWith(it.dropLast(1))) }) continue
            runCatching {
                val upright = look.qualifiers.format(if (name in LONG || name.startsWith("set_")) "h1900dp" else "h850dp")
                RuntimeEnvironment.setQualifiers(
                    if (name.endsWith("_land")) upright.replace(Regex("w\\d+dp-h\\d+dp"), "w850dp-h400dp-land") else upright,
                )
                RuntimeEnvironment.setFontScale(look.font)
                // The shared part asks Java for the language, not Android.
                java.util.Locale.setDefault(java.util.Locale.forLanguageTag(look.qualifiers.take(2)))
                val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
                val activity = controller.get()
                activity.setContent {
                    BitChordTheme { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { page() } }
                }
                repeat(8) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(120)) }
                TAPS[name]?.let { labels ->
                    val hit = tap(activity.window.decorView, labels)
                    if (!hit) failed += "$name ${look.name}: nothing called ${labels.first()}"
                    repeat(6) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(120)) }
                }
                // Everything has arrived: a page that still works now does so for as long as it is open.
                val from = System.nanoTime()
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(480))
                rest += "%5d ms  %s %s".format((System.nanoTime() - from) / 1_000_000, name, look.name)
                val view = activity.window.decorView
                if (look.name == "hi" || look.name == "ur") texts(view).filter(ENGLISH::containsMatchIn).forEach { english += "$name | ${look.name} | $it" }
                if (look.name == "en" || look.name == "large") buttons(view, view.resources.displayMetrics.density).forEach { hard += "$name | ${look.name} | $it" }
                val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(picture))
                File(out, "$name.${look.name}.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
                controller.pause().stop().destroy()
            }.onFailure { failed += "$name ${look.name}: $it" }
        }
        File(out, "english.txt").writeText(english.joinToString("\n"))
        File(out, "buttons.txt").writeText(hard.joinToString("\n"))
        File(out, "rest.txt").writeText(rest.sortedDescending().joinToString("\n"))
        File(out, "failed.txt").writeText(failed.joinToString("\n"))
    }

    /** Every text and every name for a screen reader on the page. */
    private fun texts(view: View): List<String> {
        val own = (view as? RootForTest)?.semanticsOwner?.unmergedRootSemanticsNode?.let { root ->
            generateSequence(listOf(root)) { level -> level.flatMap { it.children }.takeIf { it.isNotEmpty() } }.flatten().flatMap { node ->
                node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text } +
                    node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
            }.toList()
        }.orEmpty()
        return own + ((view as? ViewGroup)?.children?.flatMap { texts(it).asSequence() }?.toList().orEmpty())
    }

    /** What a finger or a screen reader has trouble with: a button nobody named, or one smaller than 40 dp. */
    private fun buttons(view: View, density: Float): List<String> {
        val own = (view as? RootForTest)?.semanticsOwner?.rootSemanticsNode?.let { root ->
            generateSequence(listOf(root)) { level -> level.flatMap { it.children }.takeIf { it.isNotEmpty() } }.flatten()
                .filter { SemanticsActions.OnClick in it.config && SemanticsProperties.Disabled !in it.config && it.size.width > 0 && it.size.height > 0 && !it.boundsInRoot.isEmpty }.mapNotNull { node ->
                    val named = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() } + node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text } +
                        listOfNotNull(node.config.getOrElse(SemanticsActions.OnClick) { AccessibilityAction(null, null) }.label)
                    val at = node.touchBoundsInRoot
                    val size = "%.0f x %.0f dp at %.0f, %.0f".format(at.width / density, at.height / density, at.left / density, at.top / density)
                    when {
                        named.all { it.isBlank() } && SemanticsProperties.EditableText !in node.config -> "no name, $size"
                        at.width < 40 * density - 1 || at.height < 40 * density - 1 -> "small: ${named.first { it.isNotBlank() }.take(30)}, $size"
                        else -> null
                    }
                }.toList()
        }.orEmpty()
        return own + ((view as? ViewGroup)?.children?.flatMap { buttons(it, density).asSequence() }?.toList().orEmpty())
    }

    /** Presses the first thing on the page that is named one of [labels]. */
    private fun tap(view: View, labels: List<String>): Boolean {
        (view as? RootForTest)?.semanticsOwner?.unmergedRootSemanticsNode?.let { root ->
            generateSequence(listOf(root)) { level -> level.flatMap { it.children }.takeIf { it.isNotEmpty() } }.flatten().forEach { node ->
                val named = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() } + node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text }
                if (named.none { it in labels }) return@forEach
                generateSequence(node) { it.parent }.take(4).forEach { up ->
                    if (SemanticsActions.OnClick in up.config) { up.config[SemanticsActions.OnClick].action?.invoke(); return true }
                }
            }
        }
        return (view as? ViewGroup)?.children?.any { tap(it, labels) } == true
    }

    private companion object {
        /** What is pressed on a page before it is drawn, in the app's three languages. */
        val TAPS = mapOf(
            "player_lyrics" to listOf("Lyrics", "बोल", "بول"),
            "player_lyrics_land" to listOf("Lyrics", "बोल", "بول"),
            "player_queue" to listOf("Up next", "आगे बजेगा", "آگے آنے والے"),
            "player_queue_land" to listOf("Up next", "आगे बजेगा", "آگے آنے والے"),
        )

        /** Two Latin words in a row, or one long one: a name such as "Apple Music" still has to be told apart by eye. */
        val ENGLISH = Regex("[A-Za-z]{3,}")

        val LONG = setOf("help", "sound", "sources", "plans", "replay")
    }
}
