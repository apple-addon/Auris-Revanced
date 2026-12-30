package com.music.bitchord.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.app.Application
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.data.apple.AppleTvPlusItem
import com.music.bitchord.data.apple.AppleTvPlusPage
import com.music.bitchord.data.apple.AppleTvPlusShelf
import com.music.bitchord.data.apple.TvArt
import com.music.bitchord.data.apple.WatchedTitle
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.UiState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Apple TV+ and the Library's own places: what they show, and where their buttons lead. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w384dp-h1600dp-xhdpi")
class TvPlusPagesTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun platform() = com.music.bitchord.ui.player.PlayerPlatform.install(
        com.music.bitchord.ui.player.AndroidPlayerHost(RuntimeEnvironment.getApplication()),
    )

    @After
    fun leave() = TvPlusMemory.reset()

    private fun show(content: @Composable () -> Unit) = compose.setContent { MaterialTheme(content = content) }

    private val room = PaddingValues(top = 80.dp, bottom = 120.dp)

    @Test
    fun `back goes through the open pages one by one, then leaves`() {
        TvPlusMemory.open(TvPlusRoute.Room("r", "Drama"))
        TvPlusMemory.open(TvPlusRoute.Shelf("s", "New Releases"))
        assertTrue(backInTvPlus())
        assertEquals(TvPlusRoute.Room("r", "Drama"), TvPlusMemory.route.value)
        assertTrue(TvPlusMemory.goesBack)
        assertTrue(backInTvPlus())
        assertNull(TvPlusMemory.route.value)
        assertFalse("the first page: the app's own Back", backInTvPlus())
    }

    @Test
    fun `nothing shades a name that stands at the top`() {
        listOf("apple:tvplus", "apple:library:radio", "apple:library:extras", com.music.bitchord.ui.SAVED_VIDEOS_HOME_ID)
            .forEach { assertTrue(it, scrollsItsName(it)) }
        assertFalse("its name stands still over the list", scrollsItsName("apple:library:playlists"))
        TvPlusMemory.open(TvPlusRoute.All)
        assertFalse(scrollsItsName("apple:tvplus"))
        assertTrue(appleLibrarySortOptions("tv_and_movies").isEmpty())
    }

    @Test
    fun `the picture on top plays and saves, and is not a row again`() {
        val item = AppleTvPlusItem(
            id = "umc.1", kind = "show", type = "TV Show", title = "Slow Horses", subtitle = "Drama", genre = "Drama", rating = "A",
        )
        val stage = AppleTvPlusShelf(id = "s", title = "Featured", items = listOf(item), display = "epicStage")
        val played = mutableListOf<String>()
        val gone = mutableListOf<String>()
        show {
            AppleTvPlusScreen(
                home = UiState.Success(AppleTvPlusPage(shelves = listOf(stage))), results = UiState.Loading, query = "", onQueryChange = {},
                onRetry = {}, onItemClick = {}, listState = rememberLazyListState(), contentPadding = room,
                stage = TvStageDoings(onPlay = { played += it.id }),
                watching = TvWatching(
                    listOf(WatchedTitle("episode", "e2", "Hello", "umc.2", "Silo", 1, 2, null, 0L, 1_800_000L)), onGoOn = { gone += it.id },
                ),
            )
        }
        compose.onNodeWithText("Featured").assertDoesNotExist()
        compose.onNodeWithText("TV Show · Drama · A").assertExists()
        compose.onNodeWithText("Play").performClick()
        assertEquals(listOf("umc.1"), played)
        compose.onNodeWithText("Continue Watching").assertExists()
        compose.onNodeWithText("S1 E2").performClick()
        assertEquals(listOf("e2"), gone)
    }

    @Test
    fun `pulled down, the picture grows and its edge and the name stay`() {
        val item = AppleTvPlusItem(id = "umc.1", kind = "show", type = "TV Show", title = "Slow Horses")
        show {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.foundation.LocalOverscrollFactory provides com.music.bitchord.ui.utils.rememberIosOverscrollFactory(),
            ) {
                AppleTvPlusScreen(
                    home = UiState.Success(
                        AppleTvPlusPage(
                            stage = AppleTvPlusShelf(id = "s", title = "Featured", items = listOf(item)),
                            // Higher than the window: a page that cannot scroll is not pulled either.
                            shelves = List(9) { AppleTvPlusShelf(id = "r$it", title = "Row $it", items = listOf(item.copy(id = "umc.r$it", title = "Title $it"))) },
                        ),
                    ),
                    results = UiState.Loading, query = "", onQueryChange = {}, onRetry = {}, onItemClick = {},
                    listState = rememberLazyListState(), contentPadding = room,
                )
            }
        }
        fun bounds(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot
        fun stage() = compose.onNodeWithTag("tv:stage").fetchSemanticsNode().let { it.positionInRoot.y to it.size.height }
        val name = bounds("Apple TV+").top
        val play = bounds("Play").top
        val (edge, high) = stage()
        compose.onNodeWithTag("tv:stage").performTouchInput { down(center); repeat(6) { moveBy(androidx.compose.ui.geometry.Offset(0f, 90f)) } }
        compose.waitForIdle()
        val down = bounds("Play").top - play
        assertTrue("the page follows the finger: $down", down > 60f)
        assertEquals("the name stays beside its buttons", name, bounds("Apple TV+").top, 1f)
        val (nowEdge, nowHigh) = stage()
        assertEquals("no gap over the picture", edge, nowEdge, 1.5f)
        assertEquals(down, (nowHigh - high).toFloat(), 1.5f)
        compose.onNodeWithTag("tv:stage").performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(high, stage().second)
        assertEquals(play, bounds("Play").top, 1f)
    }

    private fun station(id: String, live: Boolean) = ShelfItem("Name $id", "", null, null, null, stationId = id, isLive = live)

    private fun radio(vararg rows: HomeShelf) = DetailPage(
        "apple:library:radio", "Radio", "", null, UiState.Success(emptyList()), BrowseType.OTHER, sections = rows.toList(),
    )

    @Test
    fun `radio shows the saved shows beside the stations`() {
        show {
            RadioPlacePage(
                radio(HomeShelf("Live Stations", listOf(station("a", true))), HomeShelf("Shows and Interviews", listOf(station("b", false)))),
                listOf(station("c", true)), {}, null, rememberLazyListState(), room, Modifier,
            )
        }
        compose.onNodeWithText("Name a").assertExists()
        compose.onNodeWithText("Shows and Interviews").assertExists()
        compose.onNodeWithText("Name b").assertExists()
        compose.onNodeWithText("Name c").assertDoesNotExist()
    }

    @Test
    fun `an empty radio offers the live stations`() {
        val opened = mutableListOf<String?>()
        show { RadioPlacePage(radio(), listOf(station("c", true)), { opened += it.stationId }, null, rememberLazyListState(), room, Modifier) }
        compose.onNodeWithText("Name c").performClick()
        assertEquals(listOf<String?>("c"), opened)
    }

    @Test
    fun `saved videos have a row for each kind that has one`() {
        val film = ShelfItem("A film", "", null, null, AppleSources.TV_MOVIE_PREFIX + "umc.7")
        show { SavedVideosPage("Saved Videos", listOf(film), {}, {}, {}, {}, rememberLazyListState(), room) }
        compose.onNodeWithText("A film").assertExists()
        compose.onNodeWithText("Music Videos").assertDoesNotExist()
        compose.onNodeWithText("Explore").assertDoesNotExist()
    }

    @Test
    fun `without saved videos the page leads to Extras`() {
        var explored = 0
        show { SavedVideosPage("Saved Videos", emptyList(), {}, {}, {}, { explored++ }, rememberLazyListState(), room) }
        compose.onNodeWithText("Explore").performClick()
        assertEquals(1, explored)
    }

    @Test
    fun `a series can be closed however far it was read`() {
        val series = com.music.bitchord.data.apple.AppleTvShow(
            id = "umc.9", title = "Silo", description = "Under the ground.",
            episodes = List(3) { com.music.bitchord.data.apple.AppleTvEpisode(id = "e$it", title = "Part $it", seasonNumber = 1, episodeNumber = it + 1) },
        )
        var closed = 0
        show {
            com.music.bitchord.ui.components.TvShowPage(
                show = series, about = null, artworkUrl = null, onDismiss = { closed++ }, onPlayEpisode = {}, isSaved = false,
                onToggleSaved = {}, onOpenRelated = {}, onPlayExtra = {}, onOpenList = {}, listState = rememberLazyListState(2),
            )
        }
        compose.onNodeWithContentDescription("Close").performClick()
        assertEquals(1, closed)
    }

    @Test
    fun `a series stands and plays before its episodes are here`() {
        val card = com.music.bitchord.data.apple.AppleTvShow(id = "umc.8", title = "Silo", description = "Under the ground.")
        val part = com.music.bitchord.data.apple.AppleTvEpisode(id = "e1", title = "Part 1", seasonNumber = 1, episodeNumber = 1)
        var known by androidx.compose.runtime.mutableStateOf(card)
        var reading by androidx.compose.runtime.mutableStateOf(true)
        val played = mutableListOf<String>()
        show {
            com.music.bitchord.ui.components.TvShowPage(
                show = known, about = null, artworkUrl = null, onDismiss = {}, onPlayEpisode = { played += it.id }, isSaved = false,
                onToggleSaved = {}, onOpenRelated = {}, onPlayExtra = {}, onOpenList = {}, reading = reading, onPlayNow = { played += "now" },
            )
        }
        compose.onNodeWithText("No episodes are available for this account.").assertDoesNotExist()
        compose.onNodeWithText("Play").performClick()
        known = card.copy(episodes = listOf(part)); reading = false
        compose.waitForIdle()
        compose.onNodeWithText("Play").performClick()
        assertEquals(listOf("now", "e1"), played)
        known = card
        compose.waitForIdle()
        // The page's own facts never came: after a moment it stands without them.
        compose.mainClock.advanceTimeBy(1_500L)
        compose.waitForIdle()
        compose.onNodeWithText("No episodes are available for this account.").assertExists()
    }

    @Test
    fun `a page opens with the pictures its row had`() {
        val app = RuntimeEnvironment.getApplication()
        TvArt.learn(app, listOf(AppleTvPlusItem(id = "umc.art", kind = "show", title = "A", posterURL = "p", heroURL = "h", logoURL = "l", logoWidth = 9, logoHeight = 3)))
        // A second row knows only its poster.
        TvArt.learn(app, listOf(AppleTvPlusItem(id = "umc.art", kind = "show", title = "A", posterURL = "p2")))
        val known = TvArt.of("umc.art")!!
        assertEquals(listOf("p2", "h", "l"), listOf(known.posterURL, known.heroURL, known.logoURL))
        assertEquals(9, known.logoWidth)
        assertTrue(TvArt.hasPosters(app))
    }
}
