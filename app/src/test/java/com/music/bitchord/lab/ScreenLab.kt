package com.music.bitchord.lab

import com.music.bitchord.words.stringResource
import com.music.bitchord.ui.screens.AccountsPage
import com.music.bitchord.ui.screens.PayActions
import com.music.bitchord.ui.screens.PaymentPage
import com.music.bitchord.ui.screens.PlanList
import com.music.bitchord.data.apple.AppleAddonDashboard
import com.music.bitchord.data.apple.AddonPaypalOrder
import com.music.bitchord.data.apple.AddonUpiReservation
import com.music.bitchord.data.apple.ShownPrice
import com.music.bitchord.data.apple.PayStep
import com.music.bitchord.data.apple.PlanOrder
import com.music.bitchord.data.apple.PlanPay
import com.music.bitchord.data.apple.PlanMove
import com.music.bitchord.data.apple.PlanGate
import com.music.bitchord.data.apple.AddonPlans
import androidx.compose.ui.res.vectorResource
import androidx.compose.foundation.layout.fillMaxWidth
import com.music.bitchord.ui.bigscreen.SideMenuButton
import com.music.bitchord.ui.bigscreen.SideMenuHost
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.padding
import com.music.bitchord.ui.reference.MsebState
import com.music.bitchord.ui.reference.PowerampProcessingState
import com.music.bitchord.ui.reference.PowerampEqState
import com.music.bitchord.ui.reference.PowerampEqPage
import com.music.bitchord.ui.reference.PawsEqScreen
import com.music.bitchord.data.apple.AppleTvMovieDetail
import com.music.bitchord.ui.audiophile.AudiophileAudioPage
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.flow.MutableStateFlow
import dev.chrisbanes.haze.HazeState
import com.music.bitchord.ui.components.AnnouncementDialog
import com.music.bitchord.ui.components.TranslationLanguageDialog
import com.music.bitchord.ui.components.LyricsSourcesDialog
import com.music.bitchord.ui.components.AppLanguageDialog
import com.music.bitchord.ui.components.UpdateAvailableDialog
import com.music.bitchord.ui.components.AppleMovieSheet
import com.music.bitchord.ui.components.PlaylistPickerSheet
import com.music.bitchord.ui.components.DownloadManagerSheet
import com.music.bitchord.ui.screens.FlowScreen
import com.music.bitchord.ui.auth.AccountGate
import com.music.bitchord.data.flow.FlowTuner
import com.music.bitchord.data.flow.FlowStatus
import com.music.bitchord.data.flow.FlowMood
import com.music.bitchord.auth.AppLoginSession
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.R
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
import com.music.bitchord.data.settings.DownloadQuality
import com.music.bitchord.data.model.DetailPage
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import coil3.asImage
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

    /** Drawn when asked for by name: SCREEN_LAB_LOOKS=side,tablet. */
    private val otherLooks = listOf(
        Look("side", "en-rUS-w850dp-%s-land-night-420dpi"),
        Look("sidebig", "en-rUS-w780dp-%s-land-notnight-320dpi", font = 1.5f),
        Look("sideur", "ur-rPK-ldrtl-w780dp-%s-land-night-320dpi", font = 1.3f),
        Look("tablet", "en-rUS-w800dp-%s-night-320dpi"),
        Look("small", "en-rUS-w320dp-%s-night-320dpi", font = 1.15f),
        Look("short", "en-rUS-w360dp-%s-night-320dpi"),
        Look("desk", "en-rUS-w1280dp-%s-land-night-160dpi"),
        Look("tabhi", "hi-rIN-w753dp-%s-night-213dpi"),
        Look("tabur", "ur-rPK-ldrtl-w753dp-%s-notnight-213dpi", font = 1.15f),
        *listOf("de-rDE", "es-rES", "fr-rFR", "it-rIT", "pl-rPL", "pt-rBR", "ru-rRU", "tr-rTR", "in-rID", "vi-rVN", "ja-rJP", "zh-rCN", "th-rTH", "iw-rIL-ldrtl")
            .flatMap { listOf(Look(it.take(2), "$it-w360dp-%s-night-320dpi"), Look(it.take(2) + "big", "$it-w320dp-%s-night-320dpi", font = 1.3f), Look(it.take(2) + "tab", "$it-w753dp-%s-night-213dpi")) }.toTypedArray(),
        Look("tablarge", "en-rUS-w1204dp-%s-land-night-213dpi", font = 1.5f),
    )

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

    /** An album as Apple shows one: a dot, a video, other artists, and what stands under the songs. */
    private fun sleeve(disc: Int?): DetailPage {
        val own = songs[0].copy(artist = "The Weeknd", durationText = "3:50")
        val rows = listOf(
            own.copy(videoId = "a1", trackNumber = 1, discNumber = 1, popular = true),
            songs[1].copy(videoId = "a2", trackNumber = 2, discNumber = 1, durationText = "4:10"),
            own.copy(videoId = "a3", title = "Party Monster", trackNumber = 3, discNumber = 1, isExplicit = true),
            own.copy(videoId = "a4", title = "I Feel It Coming", trackNumber = if (disc == null) 4 else 1, discNumber = disc ?: 1, popular = true),
            own.copy(videoId = "a5", title = "The Making of Starboy", trackNumber = if (disc == null) 5 else 2, discNumber = disc ?: 1, musicVideo = true),
        )
        return DetailPage(
            AppleSources.ALBUM_PREFIX + "1", "Starboy", "The Weeknd", null, UiState.Success(rows), BrowseType.ALBUM,
            description = "A heist takes 12 months to plan, and this one was planned by somebody who had all the time in the world and every synthesiser in Paris to do it with.",
            appleCatalogue = true, genre = "R&B/Soul", releaseDate = "2016-11-25", trackCount = 5, digitalMaster = disc != null,
            copyright = "\u2117 2016 The Weeknd XO, Inc., Marketed by Republic Records, a Division of UMG Recordings, Inc.",
            qualityBadges = listOf("Dolby Atmos", "Lossless"), sections = shelves.take(1),
        )
    }

    /** The foot of a big screen, and the menu beside or over a page. */
    @Composable
    private fun BigFoot(playing: Boolean, menu: Boolean) {
        val config = androidx.compose.ui.platform.LocalConfiguration.current
        val wide = config.screenWidthDp.dp
        val big = remember {
            com.music.bitchord.ui.bigscreen.BigScreen().apply {
                active = true
                docks = wide >= com.music.bitchord.ui.bigscreen.BigScreen.DOCKS_FROM
                wanted = menu
                over = menu
                width = wide
                kotlinx.coroutines.runBlocking { place.snapTo(if (menu) 1f else 0f) }
            }
        }
        val icons = listOf(R.drawable.apple_tab_home, R.drawable.apple_tab_new, R.drawable.apple_tab_radio, R.drawable.apple_tab_library, R.drawable.apple_tab_search)
            .map { androidx.compose.ui.graphics.vector.ImageVector.Companion.vectorResource(it) }
        val names = listOf(R.string.home, R.string.apple_new_tab, R.string.radio, R.string.library, R.string.search)
        val tabs = names.mapIndexed { index, name -> com.music.bitchord.ui.components.BottomTab(com.music.bitchord.words.stringResource(name), icons[index]) }
        val plate = Modifier.background(MaterialTheme.colorScheme.surfaceVariant, androidx.compose.foundation.shape.RoundedCornerShape(percent = 50))
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.align(androidx.compose.ui.Alignment.BottomEnd).width(big.pageWidth(wide))) {
                com.music.bitchord.ui.bigscreen.BigBar(big, tabs, 1, {}, plate, glass = false, hasPlayer = playing) { roomy ->
                    com.music.bitchord.ui.components.GlassNowPlaying(
                        song = songs[1], isInline = false, isPlaying = true, isLoading = false, contentColor = MaterialTheme.colorScheme.onBackground,
                        onPlayPause = {}, onNext = {}, onPrevious = {}, onExpand = {}, controlsLocked = false, onBlockedControl = {}, dock = null, pull = null,
                        modifier = Modifier.fillMaxWidth().then(plate), onLyrics = {}.takeIf { roomy }, onQueue = {}.takeIf { roomy },
                    )
                }
            }
            with(com.music.bitchord.ui.bigscreen.SideMenuRows(
                com.music.bitchord.ui.screens.rememberLibraryCategories(setOf("playlists", "artists", "albums", "songs", "stations", "videos", "genres"), true, true),
                List(4) { com.music.bitchord.data.model.UserPlaylist("p$it", listOf("Road trip", "Late night drives through the old city", "Gym", "\u0924\u0941\u092e \u0939\u0940")[it], "", null) }, "tab:1",
            )) {
                SideMenuHost(big, { null }, this, {}, {}, covered = false) {
                    com.music.bitchord.ui.bigscreen.SideMenuAccount({ Box(Modifier.size(34.dp).background(MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.CircleShape)) }, "A Listener", "Settings") {}
                }
            }
            SideMenuButton(big, null, { false }, covered = false)
        }
    }

    /** Settings on a big screen: the list, and beside it a category or one of the other pages. */
    @Composable
    private fun BesideSettings(beside: com.music.bitchord.ui.screens.SettingsBeside? = null, category: String? = null) = androidx.compose.runtime.CompositionLocalProvider(
        com.music.bitchord.ui.components.LocalBigScreen provides true,
    ) {
        SettingsScreen(
            windowWidth = 1200.dp, onAudioEditor = {}, onLyricsSources = {}, onTranslationLanguage = {}, onSources = {},
            onAppLanguage = {}, onSupport = {}, contentPadding = PaddingValues(top = 76.dp, bottom = 90.dp), category = category, beside = beside,
        )
    }

    private fun beside(key: String, mark: String?, title: String? = null, page: @Composable (PaddingValues) -> Unit): @Composable () -> Unit =
        { BesideSettings(com.music.bitchord.ui.screens.SettingsBeside(key, mark, title, page)) }

    private val pages: Map<String, @Composable () -> Unit> = linkedMapOf(
        "bigset" to { BesideSettings() },
        "eqset_equalizer" to { Equalizer(PowerampEqPage.EQUALIZER, set = true) },
        "eqset_playback" to { Equalizer(PowerampEqPage.PLAYBACK, set = true) },
        "eqset_reverb" to { Equalizer(PowerampEqPage.REVERB, set = true) },
        "bigset_look" to { BesideSettings(category = "appearance") },
        "bigset_audio" to beside("audio", "audiophiles") { AudiophileAudioScreen(contentPadding = it, inPage = true, onExit = {}) },
        "bigset_bit" to beside("bit", "audiophiles") { AudiophileAudioScreen(contentPadding = it, inPage = true, initialPage = AudiophileAudioPage.BIT_PERFECT, onExit = {}) },
        "bigset_sources" to beside("sources", null, "Sources") { SourcesScreen(it, {}, {}, {}) },
        "bigset_support" to beside("support", "support") { SupportScreen(it, {}, {}) },
        "bigset_messages" to beside("messages", "support", "Your inbox") { com.music.bitchord.ui.screens.SupportMessageScreen(it) },
        "bigset_plans" to beside("plans", "plan", "Plans") { com.music.bitchord.ui.screens.AddonPlansScreen(it) },
        "bigbar" to { BigFoot(playing = true, menu = false) },
        "bigbar_alone" to { BigFoot(playing = false, menu = false) },
        "bigmenu" to { BigFoot(playing = true, menu = true) },
        "songmenu" to {
            Sheet {
                SongActionsSheet(
                    song = songs[1], signedIn = true, likeStatus = LikeStatus.INDIFFERENT, canFavourite = true, appleAccount = true,
                    onPlayNext = {}, onAddToQueue = {}, onDownload = {}, onToggleLike = {}, onToggleDislike = {}, onTogglePin = {},
                    onViewCredits = {}, onShare = {}, onAddToPlaylist = {}, onAddToFolder = {}, onOpenAlbum = {}, onOpenArtist = {},
                    onRemoveFromHistory = {},
                )
            }
        },
        "covers" to {
            val context = androidx.compose.ui.platform.LocalContext.current
            val shades = com.music.bitchord.ui.components.PlaylistCovers.shades(listOf(0xFF8A2B5E, 0xFFE0A030, 0xFF203060, 0xFFB04040).map { it.toInt() })
            Column {
                (0 until 8).chunked(2).forEach { row ->
                    Row {
                        row.forEach { which ->
                            androidx.compose.foundation.Image(
                                com.music.bitchord.ui.components.PlaylistCovers.draw(context, which, shades, if (which == 3) "Songs for the long drive home at night" else "Night Drive", 400).asImageBitmap(),
                                contentDescription = null, modifier = Modifier.padding(6.dp).size(180.dp),
                            )
                        }
                    }
                }
            }
        },
        "playermenu" to {
            Sheet {
                SongActionsSheet(
                    song = songs[1], signedIn = true, likeStatus = LikeStatus.INDIFFERENT, canFavourite = true, appleAccount = true,
                    onPlayNext = {}, onAddToQueue = {}, onDownload = {}, onToggleLike = {}, onToggleDislike = {}, onTogglePin = {},
                    onViewCredits = {}, onShare = {}, onAddToPlaylist = {}, onAddToFolder = {}, onOpenAlbum = {}, onOpenArtist = {},
                    onOpenListenTogether = {}, onLyricsOffset = {}, onSaveArtwork = {}, fromPlayer = true,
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
        "album" to { Album(DetailPage(AppleSources.ALBUM_PREFIX + "1", songs[1].title, songs[1].artist, null, UiState.Success(songs), BrowseType.ALBUM, description = "A heist takes 12 months to plan.", appleCatalogue = true)) },
        "album_apple" to { Album(sleeve(disc = null)) },
        "album_discs" to { Album(sleeve(disc = 2)) },
        "playlist_apple" to {
            Album(sleeve(disc = null).copy(
                browseId = AppleSources.PAGE_PREFIX + "pl.1", title = "Today\u2019s Hits", subtitle = "Apple Music Hits", type = BrowseType.PLAYLIST,
                description = "Today\u2019s Hits is home to the biggest songs in pop, hip-hop, R&B and more. These are the biggest songs in the world, and they change every week.",
                genre = null, releaseDate = null, copyright = null, qualityBadges = emptyList(), lastUpdated = java.time.Instant.now().minusSeconds(100_000).toString(),
            ))
        },
        "album_land" to { Album(DetailPage(AppleSources.ALBUM_PREFIX + "1", songs[1].title, songs[1].artist, null, UiState.Success(songs), BrowseType.ALBUM, appleCatalogue = true)) },
        "album_photo_land" to { Album(DetailPage(AppleSources.ALBUM_PREFIX + "1", "Abbey Road (Remastered)", "The Beatles", null, UiState.Success(songs), BrowseType.ALBUM, appleCatalogue = true, heroArtworkUrl = "https://example.org/{w}x{h}.jpg", heroIsEditorial = true, trackCount = 3)) },
        "album_photo" to { Album(DetailPage(AppleSources.ALBUM_PREFIX + "1", "Abbey Road (Remastered)", "The Beatles", null, UiState.Success(songs), BrowseType.ALBUM, appleCatalogue = true, heroArtworkUrl = "https://example.org/{w}x{h}.jpg", heroIsEditorial = true, trackCount = 3)) },
        "local_album_land" to { Album(DetailPage("local:1", "Starboy", "The Weeknd", null, UiState.Success(songs), BrowseType.ALBUM)) },
        "album_failed" to { Album(DetailPage(AppleSources.ALBUM_PREFIX + "1", "Starboy", "The Weeknd", null, UiState.Error("No internet connection"), BrowseType.ALBUM, appleCatalogue = true)) },
        "local_album" to { Album(DetailPage("local:1", "Starboy", "The Weeknd", null, UiState.Success(songs), BrowseType.ALBUM, description = "A heist takes 12 months to plan.")) },
        "playlist_empty" to { Album(DetailPage(AppleSources.PAGE_PREFIX + "p.1", "Road trip", "You", null, UiState.Success(emptyList()), BrowseType.PLAYLIST)) },
        "settings" to { Settings(null) },
        "settings_full" to { SignedIn("me_full"); Settings(null) },
        "settings_own" to { SignedIn("me_again"); Settings(null) },
        "settings_ended" to { SignedIn("me_ended"); Settings(null) },
        "signin" to {
            remember { AppAuth::class.java.getDeclaredField("_session").apply { isAccessible = true }.let { @Suppress("UNCHECKED_CAST") (it.get(AppAuth) as MutableStateFlow<AppLoginSession?>).value = null } }
            AccountGate { }
        },
        "dash_new" to { Dashboard(answer("me_new")) },
        "dash_ended" to { Dashboard(answer("me_ended")) },
        "dash_full" to { Dashboard(answer("me_full")) },
        "dash_renew" to { Dashboard(answer("me_renew")) },
        "dash_next" to { Dashboard(answer("me_next")) },
        "dash_trial" to { Dashboard(answer("me_trial")) },
        "dash_unlinked" to { Dashboard(answer("me_unlinked")) },
        "dash_again" to { Dashboard(answer("me_again")) },
        "dash_apple" to { Dashboard(org.json.JSONObject(answer("me_own")).put("apple_ended_at", 1_798_300_000).toString()) },
        "dash_stopped" to { Dashboard(org.json.JSONObject(answer("me_own")).put("stopped", "Your place is stopped. Write to us.").toString()) },
        "plans_in" to { Plans("in", "me_new") },
        "plans_us" to { Plans("us", "me_new") },
        "plans_pk" to { Plans("pk", "me_new") },
        "plans_offer_in" to { Plans("in", "me_new", offer = true) },
        "plans_offer_us" to { Plans("us", "me_new", offer = true) },
        "plans_closed" to { Plans("in", "me_new", closed = true) },
        "plans_own" to { Plans("in", "me_own") },
        "plans_renew" to { Plans("us", "me_renew") },
        "plans_next" to { Plans("in", "me_next", waits = true) },
        "pay_review_in" to { Pay(PayStep.Review, PlanPay.UPI) },
        "pay_review_us" to { Pay(PayStep.Review, PlanPay.PAYPAL, move = PlanMove.UP, refused = "This plan is not open yet.") },
        "pay_auto" to { Pay(PayStep.Review, PlanPay.PAYPAL, autopay = true) },
        "pay_auto_on" to { Pay(PayStep.Review, PlanPay.PAYPAL, autopay = true) },
        "dash_autopay" to { Dashboard(org.json.JSONObject(answer("me_full")).put("autopay", org.json.JSONObject("""{"on":true,"tier":"full","months":3,"total":"$26.99","way":"card","next":1804558608}""")).toString()) },
        "pay_auto_waits" to { Pay(PayStep.Paypal(AddonPaypalOrder("9", "", "$29.97", "autopay"), 0), PlanPay.PAYPAL, autopay = true) },
        "plans_autopay" to { Plans("us", "me_full", autopay = true) },
        "pay_upi" to { Pay(PayStep.Upi(AddonUpiReservation("299.07", 300, "appix@upi", "upi://pay?pa=appix@upi&pn=Appix&am=299.07&cu=INR", true, System.currentTimeMillis() / 1000 + 4 * 86400), 0), PlanPay.UPI) },
        "pay_paypal" to { Pay(PayStep.Paypal(AddonPaypalOrder("7", "", "$29.97"), 0), PlanPay.PAYPAL) },
        "pay_over" to { Pay(PayStep.TimeOver(AddonUpiReservation("299.07", 300, "", "", false, 0), 0), PlanPay.UPI) },
        "pay_checking" to { Pay(PayStep.Checking(AddonPaypalOrder("7", "", "$29.97"), 0), PlanPay.PAYPAL) },
        "pay_failed" to { Pay(PayStep.Failed, PlanPay.PAYPAL) },
        "pay_paid" to { Pay(PayStep.Paid(0, 1_806_200_000, connect = false), PlanPay.UPI) },
        "pay_connect" to { Pay(PayStep.Paid(0, 1_801_000_000, connect = true), PlanPay.UPI, tier = "own") },
        "accounts_full" to { Accounts("me_full") },
        "accounts_own" to { Accounts("me_again") },
        "accounts_new" to { Accounts("me_new") },
        "about" to { com.music.bitchord.ui.screens.AboutAppix("1.0", onVersion = {}, onAbout = {}) },
        "artist" to {
            Album(DetailPage(AppleSources.ARTIST_PREFIX + "1", "The Weeknd", "", null, UiState.Success(songs), BrowseType.ARTIST, sections = shelves.takeLast(2).map { it.copy(title = "Essential Albums") }, description = "Born in Toronto.", appleCatalogue = true))
        },
        "artist_apple" to {
            Album(DetailPage(
                AppleSources.ARTIST_PREFIX + "2", "The Weeknd", "", null,
                UiState.Success(List(6) { songs[0].copy(videoId = "t$it", title = listOf("Starboy (feat. Daft Punk)", "Blinding Lights", "One Of The Girls")[it % 3], albumName = "Starboy", releaseYear = "2016", isExplicit = it % 2 == 0) }),
                BrowseType.ARTIST, appleCatalogue = true, description = "Born in Toronto.", songsRoomId = "1",
                sections = listOf(shelves.first().copy(title = "Essential Albums", layout = "featured-albums", items = shelves.first().items.take(3).map { it.copy(description = "Clever production illuminates the singer\u2019s dark and absorbing fourth LP.") })),
            ))
        },
        "genre" to { Album(DetailPage(AppleSources.GENRE_PREFIX + "1", "Bollywood", "", null, UiState.Success(emptyList()), BrowseType.OTHER, sections = shelves, appleCatalogue = true)) },
        "flow" to { Flow(FlowStatus(true, 12, 5), UiState.Success(songs)) },
        "flow_locked" to { Flow(FlowStatus(false, 2, 1), UiState.Success(emptyList())) },
        "people_found" to {
            val friend = AppleSocialProfile(id = "2", handle = "friend", name = "A Friend", isOnboarded = true)
            ApplePeopleScreen(
                profile = UiState.Success(AppleSocialProfileEnvelope(friend)), results = UiState.Success(listOf(friend, friend.copy(id = "3", name = "Private Friend", isPrivate = true))), query = "friend",
                onQueryChange = {}, onRetry = {}, onOpenProfile = {}, listState = rememberLazyListState(), contentPadding = PaddingValues(top = 60.dp),
            )
        },
        "downloaded" to { Downloaded(songs.map { it.copy(albumName = "Starboy") }) },
        "downloaded_empty" to { Downloaded(emptyList()) },
        "account_cards" to {
            androidx.compose.foundation.layout.Column(Modifier.padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp)) {
                com.music.bitchord.ui.screens.DevicesCard(devices)
                com.music.bitchord.ui.screens.SavedThingsCard(com.music.bitchord.data.account.SavedThings.Status(lastAt = System.currentTimeMillis() - 7_500_000L))
                com.music.bitchord.ui.screens.SavedThingsCard(com.music.bitchord.data.account.SavedThings.Status(on = false))
            }
        },
        "ask_three" to { com.music.bitchord.ui.components.ThreePlayingAlert(remember { dev.chrisbanes.haze.HazeState() }, playingNow) {} },
        "ask_three_list" to { com.music.bitchord.ui.components.ThreePlayingAlert(remember { dev.chrisbanes.haze.HazeState() }, playingNow, listed = true) {} },
        "ask_three_nolist" to { com.music.bitchord.ui.components.ThreePlayingAlert(remember { dev.chrisbanes.haze.HazeState() }, emptyList()) {} },
        "ask_three_video" to {
            androidx.compose.runtime.CompositionLocalProvider(com.music.bitchord.ui.components.LocalPlainAlerts provides true) {
                com.music.bitchord.ui.components.ThreePlayingAlert(remember { dev.chrisbanes.haze.HazeState() }, playingNow, listed = true) {}
            }
        },
        "ask_over" to { com.music.bitchord.ui.components.StoppedForAlert(remember { dev.chrisbanes.haze.HazeState() }, com.music.bitchord.data.account.TurnQuestion.Over("Galaxy S24 FE")) },
        "ask_place" to { com.music.bitchord.ui.components.ElsewhereAlert(remember { dev.chrisbanes.haze.HazeState() }) {} },
        "ask_place_link" to { com.music.bitchord.ui.components.ElsewhereAlert(remember { dev.chrisbanes.haze.HazeState() }, maySwitch = false) {} },
        "ask_moved" to { com.music.bitchord.ui.components.StoppedForAlert(remember { dev.chrisbanes.haze.HazeState() }, com.music.bitchord.data.account.TurnQuestion.Moved) },
        "ask_devices" to { com.music.bitchord.ui.components.TooManyDevicesAlert(remember { dev.chrisbanes.haze.HazeState() }, devices) },
        "ask_stopped" to { com.music.bitchord.ui.components.StoppedAlert(remember { dev.chrisbanes.haze.HazeState() }) {} },
        "ask_foreign" to { com.music.bitchord.ui.components.ForeignThingsAlert(remember { dev.chrisbanes.haze.HazeState() }, 12) },
        "downloads_waiting" to {
            androidx.compose.runtime.LaunchedEffect(Unit) {
                com.music.bitchord.download.DownloadSession.queuedAll(songs, "Starboy")
                com.music.bitchord.download.DownloadSession.running(songs[0].videoId, 0.4f)
            }
            androidx.compose.runtime.DisposableEffect(Unit) { onDispose { com.music.bitchord.download.DownloadSession.clear() } }
            com.music.bitchord.ui.components.DownloadManagerSheet(onDismiss = {})
        },
        "downloads" to { Sheet { DownloadManagerSheet({}) } },
        "pick_playlist" to { Sheet { PlaylistPickerSheet(emptyList(), false, {}, { _, _ -> }, tracks = songs.take(1)) } },
        "new_playlist" to { Sheet { PlaylistPickerSheet(emptyList(), false, {}, { _, _ -> }, tracks = songs.take(1), startCreating = true) } },
        "new_playlist_apple" to { Sheet { PlaylistPickerSheet(emptyList(), false, {}, { _, _ -> }, apple = true, startCreating = true) } },
        "film_full" to {
            AppleMovieSheet(
                ShelfItem("Severance", "Thriller", null, null, "apple:movie:1"), {}, {}, isSaved = true, onToggleSaved = {},
                detail = AppleTvMovieDetail(title = "Severance", description = "Mark leads a team of office workers whose memories have been divided.", year = "2026", rating = "16+", genres = listOf("Thriller"), durationMs = 7_500_000),
            )
        },
        "film" to { AppleMovieSheet(ShelfItem("Severance", "Thriller", null, null, "apple:tvshow:1", description = "Mark leads a team of office workers whose memories have been divided."), {}, {}, onToggleSaved = {}) },
        "update" to { UpdateAvailableDialog("1.1", "## New\n- **Faster** start, and songs that go on without a gap when the line is weak\n- 17 languages, see [alac.in](https://alac.in)\n  - Hebrew too\n\n1. First\n2. Second\n\nThank you.", HazeState(), {}, {}, {}, {}, {}) },
        "ask_autopay" to { com.music.bitchord.ui.screens.StopAutopayQuestion({}) {} },
        "ask_cancel" to { com.music.bitchord.ui.screens.CancelQuestion(false, {}, {}) },
        "ask_cache" to { Ask(R.string.clear_song_cache_title, R.string.clear_song_cache_warning, R.string.clear, R.string.cancel) },
        "ask_import" to { Ask(R.string.import_backup_title, R.string.import_backup_warning, R.string.choose_file, R.string.cancel) },
        "ask_battery" to { Ask(R.string.high_performance_before_enabling, R.string.high_performance_battery_warning, R.string.open_battery_settings, R.string.cancel) },
        "ask_performance" to { Ask(R.string.enable_high_performance_title, R.string.enable_high_performance_confirmation, R.string.enable, R.string.not_yet) },
        "ask_seamless" to { Ask(R.string.enable_seamless_upgrades_title, R.string.enable_seamless_upgrades_confirmation, R.string.enable, R.string.not_yet) },
        "ask_link" to { Ask(R.string.addon_new_link_title, R.string.addon_new_link_text, R.string.addon_yes, R.string.addon_no) },
        "ask_flow" to { com.music.bitchord.ui.screens.FlowSaveDialog("Flow", {}, {}) },
        "language" to { AppLanguageDialog(HazeState(), {}) },
        "lyrics_sources" to { LyricsSourcesDialog(HazeState(), {}) },
        "translation" to { TranslationLanguageDialog(HazeState(), {}) },
        "news" to { AnnouncementDialog("A short pause tonight", "The service restarts at 3 in the morning. Downloads keep playing.", "Read more", "https://alac.in", HazeState(), {}, {}) },
        "widget_wide" to { Widget(R.layout.widget_media_wide) },
        "widget_compact" to { Widget(R.layout.widget_media_compact) },
        "widget_pill" to { Widget(R.layout.widget_media_pill) },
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
        "set_general" to { Settings(com.music.bitchord.ui.screens.SettingsPage.GENERAL.id) },
        "set_appearance" to { Settings(com.music.bitchord.ui.screens.SettingsPage.APPEARANCE.id) },
        "set_playback" to { Settings(com.music.bitchord.ui.screens.SettingsPage.PLAYBACK.id) },
        "set_advanced" to { Settings(com.music.bitchord.ui.screens.SettingsPage.ADVANCED.id) },
        "sheet_quality" to { Sheet { com.music.bitchord.ui.screens.QualitySheet(com.music.bitchord.ui.screens.QualityTarget.entries.first(), com.music.bitchord.data.settings.AudioQuality.entries.last()) {} } },
        "sheet_download_quality" to { Sheet { com.music.bitchord.ui.screens.DownloadQualitySheet(com.music.bitchord.data.settings.DownloadQuality.entries.last()) {} } },
        "sheet_crossfade" to { Sheet { com.music.bitchord.ui.screens.CrossfadeModeSheet(com.music.bitchord.data.settings.CrossfadeMode.entries.first()) {} } },
        "sheet_cover" to {
            com.music.bitchord.ui.screens.PlaylistCoverSheet(com.music.bitchord.ui.screens.CoverOf("p.1", "Night Drive", null, emptyList()), {}, {}, {}, {})
        },
        "sheet_log" to { com.music.bitchord.ui.screens.SystemLogSheet {} },
        "sheet_colours" to { Sheet { com.music.bitchord.ui.screens.PlayerColorsSheet {} } },
        "sheet_font" to { Sheet { com.music.bitchord.ui.screens.FontSheet {} } },
        "sheet_blocked" to { Sheet { com.music.bitchord.ui.screens.BlockedArtistsSheet {} } },
        "party_server" to { com.music.bitchord.ui.screens.PartyServerEditor(remember { dev.chrisbanes.haze.HazeState() }) {} },
        "discord" to { com.music.bitchord.ui.screens.DiscordScreen(songs[1], 60_000, 185_000, {}, {}, PaddingValues(top = 60.dp)) },
        "source_editor" to { com.music.bitchord.ui.screens.SourceEditorAlert(remember { dev.chrisbanes.haze.HazeState() }, com.music.bitchord.data.sources.SourceConfig(kind = com.music.bitchord.data.sources.SourceKind.ADDON, baseUrl = ""), {}, {}, {}, androidx.compose.runtime.rememberCoroutineScope()) },
        "webdav_conflict" to { com.music.bitchord.ui.components.WebDavConflictAlert(remember { dev.chrisbanes.haze.HazeState() }, "Starboy (feat. Daft Punk).flac", true, false, {}, {}, {}, {}, {}) },
        "collab_friends" to { Collaboration(com.music.bitchord.ui.AppleCollaborationUi("p.1", com.music.bitchord.data.apple.ApplePlaylistCollaboration(needsAppleFriends = true))) },
        "collab_enable" to { Collaboration(com.music.bitchord.ui.AppleCollaborationUi("p.1", com.music.bitchord.data.apple.ApplePlaylistCollaboration(canCollaborate = true))) },
        "collab_error" to { Collaboration(com.music.bitchord.ui.AppleCollaborationUi("p.1", error = "Apple Music did not answer")) },
        "lyrics_share" to {
            com.music.bitchord.ui.player.AndroidLyricsShareSheet(
                remember { dev.chrisbanes.haze.HazeState() },
                com.music.bitchord.ui.player.LyricsShareRequest(songs[1], null, List(6) { com.music.bitchord.ui.player.LyricsShareLine("A line of the song, number $it", null) }),
                {},
            )
        },
        "replay_share" to { com.music.bitchord.ui.replay.ReplayShareSheet(summary, "A Listener", "11/26", null) {} },
        "story_intro" to { com.music.bitchord.ui.replay.ReplayStories(summary, com.music.bitchord.ui.replay.ReplayStoryPage.INTRO, {}, {}, paused = true) },
        "story_minutes" to { com.music.bitchord.ui.replay.ReplayStories(summary, com.music.bitchord.ui.replay.ReplayStoryPage.MINUTES, {}, {}, paused = true) },
        "story_artists" to { com.music.bitchord.ui.replay.ReplayStories(summary, com.music.bitchord.ui.replay.ReplayStoryPage.ARTISTS, {}, {}, paused = true) },
        "story_songs" to { com.music.bitchord.ui.replay.ReplayStories(summary, com.music.bitchord.ui.replay.ReplayStoryPage.SONGS, {}, {}, paused = true) },
        "story_albums" to { com.music.bitchord.ui.replay.ReplayStories(summary, com.music.bitchord.ui.replay.ReplayStoryPage.ALBUMS, {}, {}, paused = true) },
        "story_habits" to { com.music.bitchord.ui.replay.ReplayStories(summary, com.music.bitchord.ui.replay.ReplayStoryPage.HABITS, {}, {}, paused = true) },
        "story_summary" to { com.music.bitchord.ui.replay.ReplayStories(summary, com.music.bitchord.ui.replay.ReplayStoryPage.SUMMARY, {}, {}, paused = true) },
        "party_create" to { Sheet { CreatePartySheet(null, "Listener", {}, 8, {}, false, true, null, {}) } },
        "party_join" to { Sheet { JoinPartySheet("ABC", {}, false, true, "Could not reach the party server.", {}) } },
        "party_invite" to { Sheet { InviteSheet("AB12CD", "https://alac.in/jam/AB12CD", {}, {}) } },
        "home" to { AppleHomeScreen(state = UiState.Success(shelves), listState = rememberLazyListState(), currentSong = songs[0], isPlaying = true, onItemClick = { _, _ -> }, onRetry = {}, contentPadding = PaddingValues(top = 60.dp)) },
        "home_poster" to { Drawn { Poster(null) } },
        "home_poster_wide" to { Drawn { Poster(POSTER_WIDE) } },
        "home_failed" to { AppleHomeScreen(state = UiState.Error("No internet connection"), listState = rememberLazyListState(), currentSong = null, isPlaying = false, onItemClick = { _, _ -> }, onRetry = {}, contentPadding = PaddingValues(top = 60.dp)) },
        "concerts" to {
            Album(DetailPage("apple:destination:concerts", "Concerts", "", null, UiState.Success(emptyList()), BrowseType.OTHER, editorialDestination = com.music.bitchord.data.model.AppleEditorialDestination(kind = "concerts", geo = "te7u"), editorialElements = emptyList(), appleCatalogue = true, concertHub = com.music.bitchord.data.model.AppleConcertHub(false, "te7u", listOf(com.music.bitchord.data.model.AppleConcertContainer("popular", "Popular Concerts", null, listOf(
                com.music.bitchord.data.model.AppleConcertEvent("1", "Aditya Gadhvi", startIso = "2026-12-28T13:30:00Z", timezone = "Asia/Kolkata", artistName = "Aditya Gadhvi", venueName = "NSCI Dome", address = "Mumbai, IN", ticketVendor = "BookMyShow", ticketUrl = "https://example.org"),
                com.music.bitchord.data.model.AppleConcertEvent("2", "Sunburn Festival with a very long name of the evening", startIso = "2026-12-30T13:30:00Z", timezone = "Asia/Kolkata", artistName = "Martin Garrix", venueName = "Jio World Garden, Bandra Kurla Complex", address = "Mumbai, IN", ticketVendor = "BookMyShow", ticketUrl = "https://example.org"),
            ))))))
        },
        "concerts_city" to {
            Album(DetailPage("apple:destination:concerts", "Concerts", "", null, UiState.Success(emptyList()), BrowseType.OTHER, editorialDestination = com.music.bitchord.data.model.AppleEditorialDestination(kind = "concerts"), editorialElements = emptyList(), appleCatalogue = true, concertHub = com.music.bitchord.data.model.AppleConcertHub(true)))
        },
        "home_loading" to { AppleHomeScreen(state = UiState.Loading, listState = rememberLazyListState(), currentSong = null, isPlaying = false, onItemClick = { _, _ -> }, onRetry = {}, contentPadding = PaddingValues(top = 60.dp)) },
        "charts_loading" to { AppleChartsScreen(state = UiState.Loading, sections = emptyList(), listState = rememberLazyListState(), contentPadding = PaddingValues(top = 60.dp), currentSong = null, isPlaying = false, onSongClick = { _, _ -> }, onItemClick = {}, onRetry = {}) },
        "search_loading" to { Search("starboy", UiState.Loading) },
        "album_loading" to { Album(DetailPage(AppleSources.ALBUM_PREFIX + "1", "Starboy", "The Weeknd", null, UiState.Loading, BrowseType.ALBUM, appleCatalogue = true)) },
        "playlist_loading" to { Album(DetailPage(AppleSources.PAGE_PREFIX + "p.1", "Road trip", "You", null, UiState.Loading, BrowseType.PLAYLIST)) },
        "genre_loading" to { Album(DetailPage(AppleSources.GENRE_PREFIX + "1", "Bollywood", "", null, UiState.Loading, BrowseType.OTHER, appleCatalogue = true)) },
        "history_loading" to { HistoryScreen(UiState.Loading, emptyMap(), rememberLazyListState(), { _, _ -> }, {}, {}, {}, PaddingValues(top = 90.dp)) },
        "people_loading" to { ApplePeopleScreen(profile = UiState.Loading, results = UiState.Loading, query = "friend", onQueryChange = {}, onRetry = {}, onOpenProfile = {}, listState = rememberLazyListState(), contentPadding = PaddingValues(top = 60.dp)) },
        "radio_loading" to { Radio(UiState.Loading) },
        "radio_failed" to { Radio(UiState.Error("No internet connection")) },
        "library_loading" to { Library(UiState.Loading) },
        "library_failed" to { Library(UiState.Error("No internet connection")) },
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
        "tvplus_home" to { Pictured { TvPlus(tvPage()) } },
        "tvplus_rows" to { Pictured { TvPlus(tvPage(), from = 2) } },
        "tvplus_rows2" to { Pictured { TvPlus(tvPage(), from = 6) } },
        "tvplus_watching" to { Pictured { TvPlus(tvPage(), from = 1, begun = true) } },
        "tvplus_old" to { Pictured { TvPlus(tvPage().plain()) } },
        "tv_show" to { Pictured { TvShow(0) } },
        "tv_show_more" to { Pictured { TvShow(1) } },
        "tv_show_end" to { Pictured { TvShow(6) } },
        "tv_film" to { Pictured { Film() } },
        "place_extras" to { Pictured { Extras(tvPage()) } },
        "place_extras_first" to { Pictured { Extras(null) } },
        "place_saved" to { Pictured { SavedVideos(savedTitles()) } },
        "place_saved_none" to { SavedVideos(emptyList()) },
        "place_radio" to { Pictured { RadioPlace(true) } },
        "place_radio_none" to { Pictured { RadioPlace(false) } },
        "place_local" to {
            Pictured {
                Album(
                    DetailPage(
                        "apple:library:local", "Local", "", null, UiState.Success(emptyList()), BrowseType.OTHER, appleCatalogue = true,
                        sections = listOf(
                            HomeShelf("Local", listOf("All Songs" to "local:all", "Downloaded" to "local:downloads", "Quick Share" to "local:folder:1", "Recordings" to "local:folder:2")
                                .map { (name, id) -> ShelfItem(name, "17 tracks", tvPage().shelves.first().items.first().posterURL, null, id) }),
                        ),
                    ),
                )
            }
        },
        "quality" to { Sheet { QualitySheet(QualityTarget.WIFI, AudioQuality.LOSSLESS) {} } },
    )

    // Apple TV's pages. With SCREEN_LAB_TV=FOLDER they are drawn from Apple's own answer and pictures (browse.json, show.json,
    // about.json, pics/<md5 of the address>); without it from a few made-up titles.
    private val tvDir = System.getenv("SCREEN_LAB_TV")?.let(::File)?.takeIf { File(it, "browse.json").exists() }
    private val tvJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; coerceInputValues = true }

    private fun tvPage(): AppleTvPlusPage = tvDir?.let { tvJson.decodeFromString(AppleTvPlusPage.serializer(), File(it, "browse.json").readText()) } ?: run {
        val items = listOf("Severance", "Slow Horses", "Silo", "Shrinking", "The Morning Show").mapIndexed { i, name ->
            AppleTvPlusItem(
                id = "umc.$i", kind = if (i == 2) "movie" else "show", type = "TV Show", title = name, subtitle = "Drama", genre = "Drama", rating = "A",
                artworkURL = "wide$i", wideArtworkURL = "wide$i", posterURL = "tall$i", heroURL = "tall$i", heroWideURL = "wide$i",
            )
        }
        AppleTvPlusPage(
            stage = AppleTvPlusShelf(id = "s", title = "Featured", items = items, display = "epicStage"),
            shelves = listOf(
                AppleTvPlusShelf(id = "a", title = "Top 10 TV Shows", items = items, display = "chart", nextToken = "x"),
                AppleTvPlusShelf(id = "b", title = "For You", subtitle = "We think you will love our editors’ favourites.", items = items, display = "lockup"),
                AppleTvPlusShelf(id = "c", title = "Make It a Movie Night", items = items, display = "epicShowcase"),
            ),
        )
    }

    private fun AppleTvPlusItem.bare() = copy(posterURL = null, heroURL = null, heroWideURL = null, logoURL = null, artworkURL = wideArtworkURL)
    private fun AppleTvPlusPage.plain() = copy(stage = null, shelves = shelves.map { s -> s.copy(display = "", items = s.items.map { it.bare() }, rooms = s.rooms.map { it.copy(posterURL = null) }) })

    @Composable
    private fun Pictured(content: @Composable () -> Unit) {
        val dir = tvDir ?: return Drawn(content)
        val preview = coil3.compose.AsyncImagePreviewHandler { request ->
            val name = java.security.MessageDigest.getInstance("MD5").digest(request.data.toString().toByteArray()).joinToString("") { "%02x".format(it) }
            val file = File(dir, "pics/$name").takeIf { it.exists() }
            val picture = file?.let { android.graphics.BitmapFactory.decodeFile(it.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }) }
            (picture ?: android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF35506B.toInt()) }).asImage()
        }
        androidx.compose.runtime.CompositionLocalProvider(coil3.compose.LocalAsyncImagePreviewHandler provides preview, androidx.compose.ui.platform.LocalInspectionMode provides true, content = content)
    }

    @Composable
    private fun TvPlus(page: AppleTvPlusPage, from: Int = 0, begun: Boolean = false) = AppleTvPlusScreen(
        home = UiState.Success(page), results = UiState.Loading, query = "", onQueryChange = {}, onRetry = {}, onItemClick = {},
        listState = rememberLazyListState(from), contentPadding = PaddingValues(top = 100.dp, bottom = 150.dp),
        watching = com.music.bitchord.ui.screens.TvWatching(
            if (!begun) emptyList() else listOf(
                com.music.bitchord.data.apple.WatchedTitle("episode", "e", "Pilot", "s", "Ted Lasso", 1, 3, tvShow().episodes.firstOrNull()?.artworkURL, 900_000, 1_800_000),
                com.music.bitchord.data.apple.WatchedTitle("episode", "f", "Next", "t", "Slow Horses", 2, 4, page.shelves.first().items.first().wideArtworkURL, 0, 1_800_000),
            ),
        ),
    )

    private fun tvShow() = tvDir?.let { tvJson.decodeFromString(com.music.bitchord.data.apple.AppleTvShow.serializer(), File(it, "show.json").readText()) }
        ?: com.music.bitchord.data.apple.AppleTvShow(
            id = "umc.1", title = "Slow Horses", description = "Agents nobody wants.", artworkURL = "wide1",
            episodes = List(6) { com.music.bitchord.data.apple.AppleTvEpisode(id = "e$it", title = "Episode name", seasonNumber = 1 + it / 3, episodeNumber = 1 + it % 3, durationMs = 1_860_000, description = "A long line about what happens in it, longer than two lines are.", artworkURL = "wide$it") },
        )

    @Composable
    private fun TvShow(from: Int) {
        val about = tvDir?.let { tvJson.decodeFromString(com.music.bitchord.data.apple.AppleTvMovieDetail.serializer(), File(it, "about.json").readText()) }
            ?: com.music.bitchord.data.apple.AppleTvMovieDetail(id = "umc.1", title = "Slow Horses", genres = listOf("Drama", "Thriller"), year = "2022", rating = "A", heroURL = "tall1", posterURL = "tall1", badges = listOf("4K", "Dolby Vision", "CC"))
        val show = tvShow()
        com.music.bitchord.ui.components.TitleBackdrop(artworkUrl = show.artworkURL, key = show.id) {
            com.music.bitchord.ui.components.TvShowPage(
                show = show, about = about, artworkUrl = show.artworkURL, onDismiss = {}, onPlayEpisode = {}, isSaved = false, onToggleSaved = {},
                onOpenRelated = {}, onPlayExtra = {}, onOpenList = {}, listState = rememberLazyListState(from),
            )
        }
    }

    @Composable
    private fun Film() = com.music.bitchord.ui.components.TitleBackdrop(artworkUrl = "https://poster/600x600bb.jpg", key = "film") {
        com.music.bitchord.ui.components.TitleFrame({ 0 }, {}) {
            androidx.compose.foundation.layout.Column {
                com.music.bitchord.ui.components.TitleTop(
                    id = "1472427154", title = "5 Seconds of Summer on “Easier”", artworkUrl = "https://poster/600x600bb.jpg", detail = null,
                    info = "5 Seconds of Summer", length = "", onPlay = {}, playText = com.music.bitchord.ui.uiText("Play"), isSaved = false,
                    onToggleSaved = {}, about = "5 Seconds of Summer explains the story behind “Easier”.",
                )
            }
        }
    }

    private fun savedTitles(): List<ShelfItem> = tvPage().shelves.flatMap { it.items }.distinctBy { it.id }.take(4).map {
        ShelfItem(it.title, it.subtitle, it.wideArtworkURL, null, (if (it.kind == "show") AppleSources.TV_SHOW_PREFIX else AppleSources.TV_MOVIE_PREFIX) + it.id)
    } + tvPage().shelves.last { it.items.isNotEmpty() }.items.take(4).mapIndexed { i, it -> ShelfItem(it.title, "Apple Music", it.posterURL, null, AppleSources.TV_MOVIE_PREFIX + "10$i") } +
        ShelfItem("Starboy (feat. Daft Punk)", "The Weeknd", tvPage().shelves.first().items.last().wideArtworkURL, null, AppleSources.MUSIC_VIDEO_PREFIX + "5")

    @Composable
    private fun SavedVideos(saved: List<ShelfItem>) = com.music.bitchord.ui.screens.SavedVideosPage(
        com.music.bitchord.ui.uiText("Saved Videos"), saved, {}, {}, {}, {}, rememberLazyListState(), PaddingValues(top = 100.dp, bottom = 150.dp),
    )

    @Composable
    private fun RadioPlace(starred: Boolean) {
        val art = tvPage().shelves.first().items.mapNotNull { it.posterURL }
        val live = listOf("Apple Music 1", "Apple Music Hits", "Apple Music Chill").mapIndexed { i, name -> ShelfItem(name, "Apple Music", art.getOrNull(i), null, null, stationId = "ra.$i", isLive = true) }
        com.music.bitchord.ui.screens.RadioPlacePage(
            DetailPage(
                "apple:library:radio", com.music.bitchord.ui.uiText("Radio"), "", null, UiState.Success(emptyList()), BrowseType.OTHER,
                sections = if (!starred) emptyList() else listOf(
                    HomeShelf(com.music.bitchord.ui.appText("Live Stations"), live),
                    HomeShelf(com.music.bitchord.ui.appText("Shows and Interviews"), live.map { it.copy(title = "The Zane Lowe Show", stationId = it.stationId + "x", isLive = false) }),
                ),
            ),
            live, {}, {}, rememberLazyListState(), PaddingValues(top = 100.dp, bottom = 150.dp), androidx.compose.ui.Modifier,
        )
    }

    @Composable
    private fun Extras(page: AppleTvPlusPage?) {
        val films = tvPage().shelves.last { it.items.isNotEmpty() }.items.take(5).mapIndexed { i, it -> ShelfItem(it.title, "Apple Music", it.posterURL, null, "m$i") }
        com.music.bitchord.ui.screens.ExtrasPage(
            com.music.bitchord.ui.uiText("Extras"), page,
            listOf(
                com.music.bitchord.ui.screens.ExtrasRow("movies", com.music.bitchord.ui.uiText("Movies"), films.takeIf { page != null }),
                com.music.bitchord.ui.screens.ExtrasRow("documentaries", com.music.bitchord.ui.uiText("Documentaries"), films.takeIf { page != null }),
            ),
            {}, {}, rememberLazyListState(), PaddingValues(top = 100.dp, bottom = 150.dp),
            searchBar = { com.music.bitchord.ui.screens.TvCatalogueSearchField("", {}) }, results = null,
        )
    }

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
        bars = List(31) { com.music.bitchord.data.stats.ReplayBar("2026-12-%02d".format(it + 1), if (it > 27 || it % 6 == 2) 0L else 300_000L * (1 + it * 7 % 12)) },
        daysListened = 23, longestRun = 5,
    )

    /** Pictures for a page that is about its pictures: a face in a ring, so that a cut shows. */
    @Composable
    private fun Drawn(content: @Composable () -> Unit) {
        val preview = coil3.compose.AsyncImagePreviewHandler { request ->
            val wide = request.data.toString().contains("wide")
            val w = if (wide) 976 else 600
            val h = if (wide) 400 else 800
            val map = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            val at = android.graphics.Canvas(map)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            paint.shader = android.graphics.LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), 0xFF1D8A73.toInt(), 0xFFE06B8B.toInt(), android.graphics.Shader.TileMode.CLAMP)
            at.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            paint.shader = null; paint.color = 0xFFF2D2B0.toInt(); at.drawCircle(w / 2f, h * 0.55f, h * 0.22f, paint)
            paint.color = 0xFF2A1A12.toInt(); at.drawCircle(w / 2f - h * 0.08f, h * 0.52f, h * 0.02f, paint); at.drawCircle(w / 2f + h * 0.08f, h * 0.52f, h * 0.02f, paint)
            paint.color = 0xFFF4F0E4.toInt(); paint.textSize = h * 0.1f; paint.textAlign = android.graphics.Paint.Align.CENTER
            at.drawText("BOLLYWOOD", w / 2f, h * 0.14f, paint)
            map.asImage()
        }
        androidx.compose.runtime.CompositionLocalProvider(coil3.compose.LocalAsyncImagePreviewHandler provides preview, androidx.compose.ui.platform.LocalInspectionMode provides true, content = content)
    }

    /** Home led by Apple's super hero card, with and without its wide picture. The pictures are drawn here: no line, no covers. */
    @Composable
    private fun Poster(wide: String?) = AppleHomeScreen(
        state = UiState.Success(
            listOf(
                HomeShelf(
                    "Bollywood Hits",
                    listOf(
                        ShelfItem(
                            title = "Bollywood Hits", subtitle = "Apple Music Hindi", thumbnailUrl = POSTER, videoId = null, browseId = "apple:playlist:pl.x",
                            heroArtworkUrl = POSTER, heroWideArtworkUrl = wide,
                            description = "The songs everybody hums this week, from the films of the season to the voices behind them.",
                        ),
                    ),
                    layout = "superhero",
                ),
            ) + shelves,
        ),
        listState = rememberLazyListState(), currentSong = songs[0], isPlaying = true, onItemClick = { _, _ -> }, onRetry = {}, contentPadding = PaddingValues(top = 60.dp, bottom = 90.dp),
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

    /** One of the website's own answers, for members made up there. */
    private fun answer(name: String): String = javaClass.getResource("/plans/$name.json")!!.readText()

    @Composable
    private fun Plans(country: String, member: String, closed: Boolean = false, waits: Boolean = false, offer: Boolean = false, autopay: Boolean = false) = PlanList(
        catalogue = AddonPlans.parse(answer("offer_$country")).let { if (closed) it.copy(openPlans = emptySet()) else it }.let { list ->
            val usual = if (country == "in") listOf("₹49", "₹139", "₹119") else listOf("$5.99", "$11.99", "$9.99")
            if (!offer) list else list.copy(
                offerEnds = 1_799_000_999,
                plans = list.plans.map { plan ->
                    plan.copy(prices = plan.prices.mapValues { (months, price) -> price.copy(usual = usual[if (plan.tier == "own") 0 else if (months == 1) 1 else 2]) })
                },
            )
        },
        access = PlanGate.read(org.json.JSONObject(answer(member))).let { if (closed) it.copy(wish = "own:1") else it }
            .let { if (autopay) it.copy(autopay = com.music.bitchord.data.apple.RunningAutopay("full", 3, "$26.99", 1_804_558_608)) else it },
        contentPadding = PaddingValues(top = 60.dp), busy = false, waits = waits, onWaiting = {}, onChoose = { _, _ -> }, onTell = { _, _, _ -> },
    )

    @Composable
    private fun Pay(step: PayStep, pay: PlanPay, tier: String = "full", move: PlanMove = PlanMove.NEW, refused: String? = null, autopay: Boolean = false) = PaymentPage(
        order = PlanOrder(
            tier, if (tier == "full") "Everything included" else "Your Apple Music", if (tier == "full") 3 else 1,
            when {
                tier == "own" -> ShownPrice("₹39", "₹39")
                pay == PlanPay.UPI -> ShownPrice("₹99", "₹299", 16)
                else -> ShownPrice("$9.99", "$29.97", 16)
            },
            pay, move,
            if (autopay) com.music.bitchord.data.apple.PlanAutopay("Autopay", "It renews by itself every 3 months. The price you start with stays, also after the offer.", listOf("paypal", "card")) else null,
        ),
        step = step, contentPadding = PaddingValues(top = 60.dp), actions = PayActions(), left = 287, refused = refused,
    )

    @Composable
    private fun Accounts(member: String) = AccountsPage(
        name = "A Listener", about = "@listener", discordSignIn = false, email = "listener@example.org",
        plan = AppleAddonDashboard.parseState(org.json.JSONObject(answer(member))), youtube = {}, spotifyConnected = member == "me_full", onSpotifySignOut = {},
        onSpotifyToken = null, discord = stringResource(R.string.not_connected), contentPadding = PaddingValues(top = 60.dp),
        onOpenPlan = {}, onSignOut = {}, onConnectSpotify = {}, onOpenDiscord = {},
    )

    /** The app's own question windows are all this one; only their words differ. */
    @Composable
    private fun Ask(title: Int, text: Int, yes: Int, no: Int) = androidx.compose.material3.AlertDialog(
        onDismissRequest = {},
        title = { androidx.compose.material3.Text(stringResource(title)) },
        text = { androidx.compose.material3.Text(stringResource(text)) },
        confirmButton = { androidx.compose.material3.TextButton(onClick = {}) { androidx.compose.material3.Text(stringResource(yes)) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = {}) { androidx.compose.material3.Text(stringResource(no)) } },
    )

    /** The account page as somebody signed in finds it. */
    @Composable
    private fun Dashboard(answer: String) {
        remember { signIn(answer) }
        AppleAddonDashboardScreen(PaddingValues(top = 60.dp), {}, {}, {})
    }

    /** Whoever looks at the page has the plan of the answer [name]. */
    @Composable
    private fun SignedIn(name: String) = remember(name) { signIn(answer(name)) }

    private fun signIn(answer: String) {
        val session = AppAuth::class.java.getDeclaredField("_session").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (session.get(AppAuth) as MutableStateFlow<AppLoginSession?>).value = AppLoginSession("google", "1", "A Listener", "listener@example.org", sessionToken = "lab")
        AppAuth.keepDashboard("lab", answer)
    }

    @Composable
    private fun Flow(status: FlowStatus, state: UiState<List<Song>>) = FlowScreen(
        tracksState = state, mood = FlowMood.FLOW, tuner = FlowTuner(), status = status, bannedIds = emptySet(), isSaved = false, isGrowing = false, rebuilding = false,
        listState = rememberLazyListState(), onPlay = {}, onShuffle = {}, onSave = {}, onNewMix = {}, onToggleLike = {}, currentLiked = false, onApply = { _, _, _, _, _ -> }, onUnban = {},
        onBan = {}, onSongClick = { _, _ -> }, onSongLongPress = {}, onRetry = {}, contentPadding = PaddingValues(top = 60.dp),
    )

    @Composable
    private fun Widget(layout: Int) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { context ->
                android.view.LayoutInflater.from(context).inflate(layout, null).apply {
                    findViewById<android.widget.TextView>(R.id.widget_title)?.text = songs[1].title
                    findViewById<android.widget.TextView>(R.id.widget_artist)?.text = songs[1].artist
                }
            },
            modifier = Modifier.width(320.dp).height(if (layout == R.layout.widget_media_compact) 160.dp else 90.dp),
        )
    }

    @Composable
    private fun Equalizer(page: PowerampEqPage, set: Boolean = false) = PawsEqScreen(
        state = if (!set) PowerampEqState() else PowerampEqState(
            bands = PowerampEqState().bands.mapIndexed { index, band -> band.copy(gainDb = listOf(7f, 6f, 3.5f, 0f, -2f, -3f, 0f, 2.5f, 4f, 5f)[index % 10]) },
            preampDb = -4f, bassGain = 0.45f, trebleGain = 0.2f, balance = 0.2f, stereoWidth = 0.4f, tempo = 1.25f, volume = 0.6f,
            reverb = com.music.bitchord.ui.reference.PowerampReverbState(true, 0.4f, 0.6f, 0.3f, 0.2f, 0.5f, 0.7f, 0.35f),
        ), mseb = MsebState(), initialPage = page, presetName = "Bass Extreme", presets = emptyList(), selectedPresetId = null, processing = PowerampProcessingState.LIVE,
        openPresets = false, onStateChange = {}, onMsebChange = {}, onRestore = {}, onPresetSelected = {}, onPresetAction = { _, _ -> }, onMenu = {}, onMsebAction = {}, onClose = {},
    )

    @Composable
    private fun Search(query: String, results: UiState<List<SearchResult>>?) = SearchScreen(
            noResultsText = com.music.bitchord.words.stringResource(com.music.bitchord.R.string.no_results),
        query = query, onQueryChange = {}, filter = SearchFilter.ALL, currentSong = songs[0], isPlaying = true, onFilterChange = {}, results = results,
        loadingMore = false, onLoadMore = {}, listState = rememberLazyListState(), scrollResetTrigger = 0, focusRequested = false, onFocusHandled = {},
        onSongClick = { _, _ -> }, onSongLongPress = {}, onSongSwipe = {}, onTopResultPlay = {}, onTopResultPlaylist = {}, onBrowseClick = {}, history = emptyList(),
        suggestions = emptyList(), typeaheadResults = emptyList(), onSubmit = {}, onSuggestionClick = {}, onHistoryClick = {}, onHistoryRemove = {}, onHistoryClear = {},
        contentPadding = PaddingValues(top = 60.dp), topPadding = 60.dp,
    )

    private val playingNow = listOf(
        com.music.bitchord.data.account.PlayingDevice("1", "Galaxy S24 FE", "Appix"),
        com.music.bitchord.data.account.PlayingDevice("2", "POCO X6 Pro 5G", "Appix"),
        com.music.bitchord.data.account.PlayingDevice("3", "BitChord", "BitChord"),
    )

    private val devices = System.currentTimeMillis().let { now ->
        com.music.bitchord.data.account.Devices.State(
            limit = 3,
            list = listOf(
                com.music.bitchord.data.account.AccountDevice("1", "Galaxy S24 FE", now, now, here = true),
                com.music.bitchord.data.account.AccountDevice("2", "POCO X6 Pro 5G", now, now - 90_000_000L, here = false),
                com.music.bitchord.data.account.AccountDevice("3", "", now, now - 1_900_000_000L, here = false),
            ),
        )
    }

    @Composable
    private fun Downloaded(here: List<Song>) = com.music.bitchord.ui.screens.LocalMusicScreen(
        title = com.music.bitchord.words.stringResource(com.music.bitchord.R.string.downloaded), songs = here, isDownloads = true,
        emptyMessage = "No downloaded songs".takeIf { here.isEmpty() }, currentSong = here.firstOrNull(), isPlaying = true,
        onSongClick = { _, _ -> }, onSongLongPress = {}, onSongSwipe = {}, onShuffle = {}, contentPadding = PaddingValues(top = 90.dp, bottom = 100.dp),
    )

    /** The first-run pages are dark in either theme. */
    private fun Dark(page: @Composable () -> Unit): @Composable () -> Unit = {
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) { page() }
    }

    @Composable
    private fun Radio(state: UiState<List<com.music.bitchord.data.model.AppleEditorialElement>>) = com.music.bitchord.ui.screens.AppleRadioScreen(
        state = state, listState = rememberLazyListState(), onItemClick = { _, _ -> }, onRetry = {}, refreshing = false, onRefresh = {}, pullState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState(), contentPadding = PaddingValues(top = 60.dp),
    )

    @Composable
    private fun Library(state: UiState<com.music.bitchord.data.model.AppleLibraryContent>) = com.music.bitchord.ui.screens.AppleLibraryScreen(
        state = state, listState = rememberLazyListState(), onItemClick = {}, onRetry = {}, refreshing = false, onRefresh = {}, pullState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState(), contentPadding = PaddingValues(top = 60.dp),
    )

    @Composable
    private fun Collaboration(state: com.music.bitchord.ui.AppleCollaborationUi) = com.music.bitchord.ui.components.AppleCollaborationSheet(state, {}, {}, {})

    @Composable
    private fun Settings(category: String?) = SettingsScreen(
        windowWidth = 411.dp, onAudioEditor = {}, onLyricsSources = {}, onTranslationLanguage = {}, onSources = {},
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
        val authStore = AuthStore(RuntimeEnvironment.getApplication())
        AppSettings.init(RuntimeEnvironment.getApplication(), authStore)
        AppAuth.init(RuntimeEnvironment.getApplication(), authStore)
        val failed = mutableListOf<String>()
        val rest = mutableListOf<String>()
        val english = sortedSetOf<String>()
        val cut = sortedSetOf<String>()
        val hard = sortedSetOf<String>()
        val hidden = sortedSetOf<String>()
        // The clock moves only when told to; otherwise an endless animation never lets a page finish.
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val sound = AudiophileAudioPage.entries.associate { "snd_" + it.name.lowercase() to @Composable { AudiophileAudioScreen(contentPadding = PaddingValues(top = 60.dp), initialPage = it, onExit = {}) } }
        val eq = PowerampEqPage.entries.associate { "eq_" + it.name.lowercase() to @Composable { Equalizer(it) } }
        val all = pages + sound + eq + SettingsCategory.entries.associate { "set_" + it.id to @Composable { Settings(it.id) } }
        val wanted = System.getenv("SCREEN_LAB_LOOKS")?.split(',')?.filter { it.isNotBlank() }.orEmpty()
        for (look in if (wanted.isEmpty()) looks else (looks + otherLooks).filter { it.name in wanted }) for ((name, page) in all) {
            if (only.isNotEmpty() && only.none { name == it || (it.endsWith("*") && name.startsWith(it.dropLast(1))) }) continue
            if (look.name == "side" && name.endsWith("_land")) continue // that is this look already
            runCatching {
                val upright = look.qualifiers.format(if (name in LONG || name.startsWith("set_") || name.startsWith("snd_")) "h1900dp" else if (look.name == "side") "h400dp" else if (look.name.startsWith("side")) "h360dp" else if (look.name == "desk") "h720dp" else if (look.name == "tablet") "h1280dp" else if (look.name == "small") "h568dp" else if (look.name == "short") "h640dp" else "h850dp")
                RuntimeEnvironment.setQualifiers(
                    if (name.endsWith("_land")) upright.replace(Regex("w\\d+dp-h\\d+dp"), "w850dp-h400dp-land").replace("-land-land", "-land") else upright,
                )
                RuntimeEnvironment.setFontScale(look.font)
                // The shared part asks Java for the language, not Android.
                java.util.Locale.setDefault(java.util.Locale.forLanguageTag(look.qualifiers.take(2)))
                val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
                val activity = controller.get()
                activity.setContent {
                    BitChordTheme {
                        // As the app's window says it to every page.
                        val config = androidx.compose.ui.platform.LocalConfiguration.current
                        val big = com.music.bitchord.ui.components.isBigScreen(config.screenWidthDp.dp, config.screenHeightDp.dp)
                        androidx.compose.runtime.CompositionLocalProvider(com.music.bitchord.ui.components.LocalBigScreen provides big) {
                            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { page() }
                        }
                    }
                }
                repeat(if (name in SLOW) 40 else 8) {
                    // A page's own waiting runs on the clock on the wall.
                    if (name in SLOW) Thread.sleep(60)
                    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(120))
                }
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
                if (look.name in OWN_LETTERS) texts(view).filter(ENGLISH::containsMatchIn).forEach { english += "$name | ${look.name} | $it" }
                if (look.name == "en" || look.name == "large") buttons(view, view.resources.displayMetrics.density).forEach { hard += "$name | ${look.name} | $it" }
                cutOff(view).forEach { cut += "$name | ${look.name} | $it" }
                // Only the words are wanted: SCREEN_LAB_WORDS=1.
                if (System.getenv("SCREEN_LAB_WORDS") != null) return@runCatching controller.pause().stop().destroy()
                val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(picture))
                // A window of its own (a dialog, a sheet) lies over the page.
                org.robolectric.shadows.ShadowDialog.getShownDialogs().filter { it.isShowing }.forEach { dialog ->
                    dialog.window?.decorView?.let { over ->
                        if (over.width == 0) {
                            over.measure(View.MeasureSpec.makeMeasureSpec(picture.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(picture.height, View.MeasureSpec.EXACTLY))
                            over.layout(0, 0, picture.width, picture.height)
                        }
                        over.draw(Canvas(picture))
                        cutOff(over).forEach { cut += "$name | ${look.name} | $it" }
                        if (look.name in OWN_LETTERS) texts(over).filter(ENGLISH::containsMatchIn).forEach { english += "$name | ${look.name} | $it" }
                    }
                }
                org.robolectric.shadows.ShadowDialog.reset()
                unseen(view, picture).forEach { hidden += "$name | ${look.name} | $it" }
                File(out, "$name.${look.name}.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
                controller.pause().stop().destroy()
            }.onFailure { failed += "$name ${look.name}: $it" }
        }
        File(out, "english.txt").writeText(english.joinToString("\n"))
        File(out, "cut.txt").writeText(cut.distinct().joinToString("\n"))
        File(out, "buttons.txt").writeText(hard.joinToString("\n"))
        File(out, "hidden.txt").writeText(hidden.joinToString("\n"))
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

    /** Texts that do not fit: the end is missing, or a word is broken in two without a hyphen. */
    private fun cutOff(view: View): List<String> {
        val own = (view as? RootForTest)?.semanticsOwner?.unmergedRootSemanticsNode?.let { root ->
            generateSequence(listOf(root)) { level -> level.flatMap { it.children }.takeIf { it.isNotEmpty() } }.flatten().mapNotNull { node ->
                val found = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                if (SemanticsActions.GetTextLayoutResult !in node.config || node.size.width == 0) return@mapNotNull null
                node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(found)
                val layout = found.firstOrNull() ?: return@mapNotNull null
                val text = layout.layoutInput.text.text
                val broken = (0 until layout.lineCount - 1).map { layout.getLineEnd(it) }.any { it in 1 until text.length && text[it - 1].isLetter() && text[it].isLetter() && text[it].code < 0x590 }
                when {
                    layout.didOverflowHeight || (0 until layout.lineCount).any { layout.isLineEllipsized(it) || layout.getLineRight(it) - layout.getLineLeft(it) > layout.size.width + 1 } -> "end missing: $text"
                    broken -> "word broken: $text"
                    else -> null
                }
            }.toList()
        }.orEmpty()
        return own + ((view as? ViewGroup)?.children?.flatMap { cutOff(it).asSequence() }?.toList().orEmpty())
    }

    /** Texts that stand on the page and cannot be seen in the picture: the ground's own colour, or nearly. */
    private fun unseen(view: View, picture: Bitmap): List<String> {
        val own = (view as? RootForTest)?.semanticsOwner?.unmergedRootSemanticsNode?.let { root ->
            generateSequence(listOf(root)) { level -> level.flatMap { it.children }.takeIf { it.isNotEmpty() } }.flatten().mapNotNull { node ->
                val text = node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.joinToString("") { it.text }.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val at = node.boundsInWindow
                val left = at.left.toInt().coerceIn(0, picture.width); val right = at.right.toInt().coerceIn(0, picture.width)
                val top = at.top.toInt().coerceIn(0, picture.height); val bottom = at.bottom.toInt().coerceIn(0, picture.height)
                if (right - left < 8 || bottom - top < 8) return@mapNotNull null
                var low = 255f; var high = 0f
                for (y in top until bottom step 2) for (x in left until right step 1) {
                    val c = picture.getPixel(x, y)
                    val light = 0.3f * (c shr 16 and 255) + 0.59f * (c shr 8 and 255) + 0.11f * (c and 255)
                    if (light < low) low = light
                    if (light > high) high = light
                }
                if (high - low < 24f) "%.0f of 255: %s".format(high - low, text.take(50)) else null
            }.toList()
        }.orEmpty()
        return own + ((view as? ViewGroup)?.children?.flatMap { unseen(it, picture).asSequence() }?.toList().orEmpty())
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
        /** One of the player's texts in every language. */
        private fun everywhere(name: String) = (File("src/main/words/shared").listFiles().orEmpty().toList() + File("../sharedUi/src/commonMain/composeResources/values/strings.xml")).mapNotNull { file ->
            Regex("<string name=\"$name\">(.*?)</string>").find(file.readText())?.groupValues?.get(1)
        }

        /** What is pressed on a page before it is drawn. */
        val TAPS = mapOf(
            "pay_auto_on" to listOf("Autopay", "\u2066Autopay\u2069"),
            "player_lyrics" to everywhere("open_lyrics"),
            "player_lyrics_land" to everywhere("open_lyrics"),
            "player_queue" to everywhere("up_next"),
            "player_queue_land" to everywhere("up_next"),
        )

        /** Languages with letters of their own: a Latin word there is a name, or a text left in English. */
        val OWN_LETTERS = setOf("hi", "ur", "ru", "iw", "ja", "zh", "th")

        /** Two Latin words in a row, or one long one: a name such as "Apple Music" still has to be told apart by eye. */
        val ENGLISH = Regex("[A-Za-z]{3,}")

        /** Pages that come up with a movement of their own. */
        val SLOW = setOf("signin", "pay_upi", "pay_paid", "pay_connect")
        val LONG = setOf("help", "sound", "sources", "plans", "replay", "dash_autopay", "dash_full", "dash_renew", "dash_next", "dash_trial", "dash_unlinked", "dash_again", "dash_apple", "dash_stopped", "dash_new", "dash_ended", "plans_in", "plans_us", "plans_pk", "plans_closed", "plans_own", "plans_renew", "plans_next", "pay_review_in", "pay_review_us", "pay_upi", "pay_paypal", "accounts_full", "accounts_own", "accounts_new", "artist", "genre", "discord",
            "set_general", "set_provider", "set_appearance", "set_playback", "set_now_playing", "set_advanced")
    }
}

private const val POSTER = "https://lab.example/poster"
private const val POSTER_WIDE = "https://lab.example/wide"
