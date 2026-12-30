package com.music.bitchord

import com.music.bitchord.data.apple.Watching
import com.music.bitchord.data.apple.WatchedTitle
import com.music.bitchord.data.stats.HiddenHistory
import android.app.Application
import com.music.bitchord.auth.AppLoginSession
import com.music.bitchord.data.account.PortableIds
import com.music.bitchord.data.account.SavedPlaylists
import com.music.bitchord.data.account.SavedState
import com.music.bitchord.data.account.SavedThings
import com.music.bitchord.data.account.placesFor
import com.music.bitchord.data.flow.FlowStore
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.spotify.LocalPlaylist
import com.music.bitchord.data.spotify.LocalPlaylistStore
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.ui.reference.PawsEqStore
import com.music.bitchord.ui.reference.PowerampEqState
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SavedThingsTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()

    /** What the server does, as SERVER wrote it down: the later change wins, thing by thing; null stays deleted. */
    private class Server {
        class Row(val value: JsonElement, val at: Long, val rev: Long, val by: Int)
        val accounts = HashMap<String, LinkedHashMap<String, Row>>()
        var rev = 0L
        var phone = 0
        var sent = 0

        fun answer(account: String, body: JsonObject): JsonObject {
            val rows = accounts.getOrPut(account.substringBefore(" by ")) { LinkedHashMap() }
            val since = body.getValue("since").jsonPrimitive.long
            for (change in body.getValue("changes").jsonArray.map { it.jsonObject }) {
                sent++
                val key = change.getValue("k").jsonPrimitive.content + "/" + change.getValue("id").jsonPrimitive.content
                val at = change.getValue("at").jsonPrimitive.long
                if ((rows[key]?.at ?: 0) <= at) rows[key] = Row(change.getValue("v"), at, ++rev, phone)
            }
            return buildJsonObject {
                put("rev", rev)
                put("account", "of " + account.substringBefore(" by "))
                put("more", false)
                put("changes", buildJsonArray {
                    rows.filterValues { it.rev > since && (it.by != phone || since == 0L) }.forEach { (key, row) ->
                        add(buildJsonObject {
                            put("k", key.substringBefore('/')); put("id", key.substringAfter('/')); put("v", row.value); put("at", row.at)
                        })
                    }
                })
            }
        }
    }

    /** One phone's stores, put away while another one is in use. */
    private inner class Phone(val number: Int, val server: Server, val account: String = "me") {
        var state = SavedState(install = "phone$number")
        private var lists: List<LocalPlaylist> = emptyList()
        private var pins: List<ShelfItem> = emptyList()
        private var blocked: Set<String> = emptySet()
        private var presets: Map<String, String> = emptyMap()
        private var theme: String? = null
        private var watched: List<WatchedTitle> = emptyList()

        private fun watching(list: List<WatchedTitle>) =
            Watching.take(app, Watching.titles(app).value.associate { it.place to null } + list.associateBy { it.place })

        fun use(block: suspend () -> Unit) = runBlocking {
            server.phone = number
            LocalPlaylistStore.change { lists }
            AppSettings.setApplePins(pins)
            AppSettings.setBlockedArtists(blocked)
            PawsEqStore.takeRaw(app, PawsEqStore.raw(app).mapValues { null } + presets)
            AppSettings.takePrefs(mapOf("accent_choice" to theme))
            watching(watched)
            block()
            watched = Watching.titles(app).value
            lists = LocalPlaylistStore.playlists.value
            pins = AppSettings.applePins.value
            blocked = AppSettings.blockedArtists.value
            presets = PawsEqStore.raw(app)
            theme = AppSettings.exportPrefs()["accent_choice"] as String?
        }

        /** [way] is how somebody signed in to the account; every sign-in has a token of its own. */
        suspend fun sync(way: String = "google", signIn: Int = 1) {
            val session = AppLoginSession(provider = way, subject = "$account by $way", sessionToken = "$account$way$signIn")
            state = SavedThings.visit(checkNotNull(SavedThings.meet(state, session)), session)
        }

        fun titles(list: String) = lists.first { it.title == list }.songs.map { it.title }
        val names get() = lists.map { it.title }
        val pinned get() = pins.map { it.title }
        val hidden get() = blocked
        val equalizers get() = presets.keys
        val accent get() = theme
        val goesOn get() = watched.map { "${it.id} at ${it.positionMs / 60_000L}" }
    }

    private fun song(id: String) = Song(videoId = id, title = "Song $id", artist = "Artist", thumbnailUrl = "https://a/$id.jpg", albumName = "Album")
    private fun pin(id: String) = ShelfItem(title = "Pin $id", subtitle = "", thumbnailUrl = null, videoId = null, browseId = "apple:album:$id")

    private fun ready(server: Server) {
        com.music.bitchord.ui.AppTexts.app = app
        AppSettings.read(app, com.music.bitchord.auth.AuthStore(app))
        LocalPlaylistStore.init(app)
        FlowStore.init(app)
        ListeningStats.init(app)
        SavedThings.attach(app) { account, body -> server.answer(account, body) }
    }

    private fun title(id: String, minutes: Int, at: Long, show: String = "") = WatchedTitle(
        kind = if (show.isEmpty()) "movie" else "episode", id = id, title = id, showId = show, positionMs = minutes * 60_000L,
        durationMs = 100 * 60_000L, at = at,
    )

    private fun saw(title: WatchedTitle) = Watching.take(app, mapOf(title.place to title))

    @Test
    fun `a film goes on where another phone left it`() {
        val server = Server()
        ready(server)
        val a = Phone(1, server)
        val b = Phone(2, server)
        a.use { saw(title("film", 30, at = 1_000L)); saw(title("e1", 10, at = 2_000L, show = "series")); a.sync() }
        b.use { b.sync() }
        assertEquals(listOf("e1 at 10", "film at 30"), b.goesOn)
        // The next episode takes the series' one place, on both.
        b.use { saw(title("e2", 5, at = 3_000L, show = "series")); b.sync() }
        a.use { a.sync() }
        assertEquals(listOf("e2 at 5", "film at 30"), a.goesOn)
        // Seen to its end: gone everywhere.
        a.use { Watching.forget(app, "film"); a.sync() }
        b.use { b.sync() }
        assertEquals(listOf("e2 at 5"), b.goesOn)
    }

    @Test
    fun `the later viewing counts, not the later talk`() {
        val server = Server()
        ready(server)
        val a = Phone(1, server)
        val b = Phone(2, server)
        b.use { b.sync() }
        // Watched on the second phone last, but the first one told the account later than the second one asked.
        b.use { saw(title("film", 50, at = 9_000L)) }
        a.use { saw(title("film", 20, at = 1_000L)); a.sync() }
        b.use { b.sync(); b.sync() }
        assertEquals(listOf("film at 50"), b.goesOn)
        a.use { a.sync() }
        assertEquals(listOf("film at 50"), a.goesOn)
    }

    @Test
    fun `a phone whose old version passed over the films gets them all`() {
        val server = Server()
        ready(server)
        val a = Phone(1, server)
        val b = Phone(2, server)
        a.use { saw(title("film", 30, at = 1_000L)); a.sync() }
        // An older app had read the account up to its end without knowing this kind.
        b.state = b.state.copy(rev = server.rev, joined = true, account = "of me", version = SavedState.VERSION)
        b.use { b.sync() }
        assertEquals(listOf("film at 30"), b.goesOn)
        b.use { val before = server.sent; b.sync(); assertEquals(before, server.sent) }
    }

    @Test
    fun `another account does not see what was watched`() {
        val server = Server()
        ready(server)
        val a = Phone(1, server)
        a.use {
            saw(title("film", 30, at = 1_000L)); a.sync()
            // Begun after the last talk, and then somebody else signs in.
            saw(title("secret", 3, at = 2_000L))
            val session = AppLoginSession(provider = "google", subject = "you by google", sessionToken = "you1")
            a.state = checkNotNull(SavedThings.meet(a.state, session))
        }
        assertEquals(emptyList<String>(), a.goesOn)
    }

    @Test
    fun `two phones have the same things, whoever changed them`() {
        val server = Server()
        ready(server)
        val a = Phone(1, server)
        val b = Phone(2, server)
        a.use {
            LocalPlaylistStore.savePlaylist("Road trip", listOf(song("1"), song("2"), song("3")))
            AppSettings.setApplePins(listOf(pin("9"), pin("8")))
            AppSettings.setBlockedArtists(setOf("someone"))
            PawsEqStore.saveUserPreset(app, "Car", PowerampEqState())
            AppSettings.takePrefs(mapOf("accent_choice" to "RED"))
            a.sync()
        }
        // The second phone has a list of its own already: joined, nothing lost.
        b.use {
            LocalPlaylistStore.savePlaylist("Mine", listOf(song("5")))
            b.sync()
        }
        assertEquals(setOf("Road trip", "Mine"), b.names.toSet())
        assertEquals(listOf("Song 1", "Song 2", "Song 3"), b.titles("Road trip"))
        assertEquals(listOf("Pin 9", "Pin 8"), b.pinned)
        assertEquals(setOf("someone"), b.hidden)
        assertEquals(setOf("preset/Car"), b.equalizers)
        assertEquals("what was set up first wins over a new phone's own", "RED", b.accent)

        // A phone that was set up already keeps its own look, until somebody changes it.
        val c = Phone(3, server)
        c.use {
            AppSettings.takePrefs(mapOf("accent_choice" to "BLUE"))
            c.sync()
        }
        assertEquals("BLUE", c.accent)
        a.use { AppSettings.takePrefs(mapOf("accent_choice" to "BLUE")); a.sync() }
        a.use { AppSettings.takePrefs(mapOf("accent_choice" to "RED")); a.sync() }
        c.use { c.sync() }
        assertEquals("RED", c.accent)
        b.use { b.sync() }

        // Both add to one list at the same time, in different places.
        a.use {
            LocalPlaylistStore.change { all -> all.map { if (it.title == "Road trip") it.copy(songs = listOf(song("0")) + it.songs) else it } }
            a.sync()
        }
        b.use {
            LocalPlaylistStore.change { all -> all.map { if (it.title == "Road trip") it.copy(songs = it.songs.take(2) + song("2b") + it.songs.drop(2)) else it } }
            b.sync()
        }
        a.use { a.sync() }
        assertEquals(listOf("Song 0", "Song 1", "Song 2", "Song 2b", "Song 3"), a.titles("Road trip"))
        assertEquals(a.titles("Road trip"), b.titles("Road trip"))

        // One deletes a song and unpins, the other renames the list.
        a.use {
            LocalPlaylistStore.change { all -> all.map { if (it.title == "Road trip") it.copy(songs = it.songs.filterNot { s -> s.videoId == "1" }) else it } }
            AppSettings.setApplePins(listOf(pin("8")))
            a.sync()
        }
        b.use {
            LocalPlaylistStore.change { all -> all.map { if (it.title == "Road trip") it.copy(title = "Long road") else it } }
            b.sync()
        }
        a.use { a.sync() }
        assertEquals(listOf("Song 0", "Song 2", "Song 2b", "Song 3"), a.titles("Long road"))
        assertEquals(a.titles("Long road"), b.titles("Long road"))
        assertEquals(listOf("Pin 8"), b.pinned)

        // Turned around: the whole order is taken over.
        a.use {
            LocalPlaylistStore.change { all -> all.map { if (it.title == "Long road") it.copy(songs = it.songs.reversed()) else it } }
            a.sync()
        }
        b.use { b.sync() }
        assertEquals(listOf("Song 3", "Song 2b", "Song 2", "Song 0"), b.titles("Long road"))

        // Deleted on one, gone on the other, and it stays gone.
        b.use {
            LocalPlaylistStore.change { all -> all.filterNot { it.title == "Long road" } }
            b.sync()
        }
        a.use { a.sync() }
        b.use { b.sync() }
        a.use { a.sync() }
        assertEquals(listOf("Mine"), a.names)
        assertEquals(listOf("Mine"), b.names)

        // Nothing changed: nothing is sent, however often they talk.
        val before = server.sent
        repeat(3) { a.use { a.sync() }; b.use { b.sync() } }
        assertEquals(before, server.sent)
    }

    /** Moving covers and the lyrics' blur travelled until 2026-12-30: a strong phone's choice made the weak one stutter. */
    @Test
    fun `how much a phone draws stays its own`() {
        val server = Server()
        ready(server)
        val strong = Phone(1, server)
        val weak = Phone(2, server)
        val travelled = "setting/animated_artwork_mode"
        strong.use {
            AppSettings.takePrefs(mapOf("animated_artwork_mode" to "ALL", "lyrics_blur" to true, "accent_choice" to "RED"))
            strong.sync()
        }
        val rows = server.accounts.values.first()
        assertTrue("setting/accent_choice" in rows)
        assertFalse(travelled in rows || "setting/lyrics_blur" in rows)
        // An older version put it there, and both phones had agreed about it.
        rows[travelled] = Server.Row(JsonPrimitive("ALL"), System.currentTimeMillis(), ++server.rev, 9)
        weak.state = weak.state.copy(agreed = weak.state.agreed + (travelled to com.music.bitchord.data.account.Agreed("old", null)))
        weak.use {
            AppSettings.takePrefs(mapOf("animated_artwork_mode" to "OPENED"))
            weak.sync()
            assertEquals("OPENED", AppSettings.exportPrefs()["animated_artwork_mode"])
            assertEquals("RED", AppSettings.exportPrefs()["accent_choice"])
        }
        // Nor is it told as deleted, which an older version would carry out.
        assertEquals(JsonPrimitive("ALL"), rows.getValue(travelled).value)
    }

    @Test
    fun `effects carried from a strong phone are put back once`() {
        ready(Server())
        val budget = 5_843_251_200L
        fun start(phone: String = "budget") = AppSettings.applyPerformanceTierOnce(listOf(60, 90), false, budget, 0, 2_400_000, phone)
        start()
        assertEquals("OFF", AppSettings.animatedArtwork.value.name)
        AppSettings.takePrefs(mapOf("animated_artwork_mode" to "ALL", "lyrics_blur" to true, "carried_effects_mended" to null))
        start()
        assertEquals("OPENED", AppSettings.animatedArtwork.value.name)
        assertFalse(AppSettings.lyricsBlur.value)
        // Chosen again by hand, it stays.
        AppSettings.setAnimatedArtwork(com.music.bitchord.ui.player.AnimatedArtwork.ALL)
        start()
        assertEquals("ALL", AppSettings.animatedArtwork.value.name)
        // The whole file came from another phone: this one gets its own.
        start("another")
        assertEquals("OFF", AppSettings.animatedArtwork.value.name)
        // A backup of another phone brings the rest, not the effects.
        AppSettings.importPrefs(mapOf("performance_tier_phone" to "a strong phone", "animated_artwork_mode" to "ALL", "accent_choice" to "RED"))
        assertEquals("OFF", AppSettings.animatedArtwork.value.name)
        assertEquals("RED", AppSettings.exportPrefs()["accent_choice"])
    }

    @Test
    fun `a change made without internet keeps its hour`() {
        val server = Server()
        ready(server)
        val a = Phone(1, server)
        val b = Phone(2, server)
        a.use { AppSettings.takePrefs(mapOf("accent_choice" to "RED")); a.sync() }
        b.use { b.sync() }
        // Changed on Monday, seen by the phone at once, but it has no internet.
        val monday = System.currentTimeMillis() - 172_800_000
        b.state = b.state.copy(unsent = mapOf("setting/accent_choice" to com.music.bitchord.data.account.Unsent("not yet known", monday)))
        a.use { AppSettings.takePrefs(mapOf("accent_choice" to "BLUE")); a.sync() }
        b.use { b.sync() }
        assertEquals("BLUE", b.accent)
    }

    @Test
    fun `what was heard is added up and never counted twice`() {
        val server = Server()
        ready(server)
        val a = Phone(1, server)
        val b = Phone(2, server)
        a.use {
            ListeningStats.record(song("1"), 60_000, countsAsPlay = true)
            a.sync()
        }
        ListeningStats.forgetAll()
        b.use {
            ListeningStats.record(song("1"), 30_000, countsAsPlay = true)
            ListeningStats.record(song("2"), 10_000, countsAsPlay = true)
            b.sync()
            b.state = b.state.copy(historyAt = 0)
            b.sync()
        }
        val own = runBlocking { ListeningStats.exportAll() }.flatMap { it.tracks }
        assertEquals("its own month holds only its own", 40_000L, own.sumOf { it.ms })
        val heard = runBlocking { ListeningStats.summary(com.music.bitchord.data.stats.ReplayPeriod.entries.first()) }
        assertEquals(100_000L, heard.totalMs)
        assertEquals(setOf("1", "2"), runBlocking { ListeningStats.recent() }.map { it.first.videoId }.toSet())
        ListeningStats.forgetAll()
    }

    @Test
    fun `a song taken out of the history is out on the other phone too, until it is played again`() {
        val server = Server()
        ready(server)
        val a = Phone(1, server)
        val b = Phone(2, server)
        a.use {
            HiddenHistory.all().keys.forEach { HiddenHistory.put(it, null) }
            ListeningStats.record(song("1"), 60_000, countsAsPlay = true)
            ListeningStats.record(song("2"), 60_000, countsAsPlay = true)
            HiddenHistory.hide(song("1").title, song("1").artist, System.currentTimeMillis() + 5)
            assertEquals(listOf(song("2").title), ListeningStats.recent().map { it.first.title })
            a.sync()
            ListeningStats.forgetAll()
            HiddenHistory.all().keys.forEach { HiddenHistory.put(it, null) }
        }
        b.use {
            b.sync()
            assertEquals(listOf(song("2").title), ListeningStats.recent().map { it.first.title })
            assertEquals("Replay still counts what was heard", 120_000L, ListeningStats.summary(com.music.bitchord.data.stats.ReplayPeriod.entries.first()).totalMs)
            Thread.sleep(10)
            ListeningStats.record(song("1"), 60_000, countsAsPlay = true)
            assertEquals(2, ListeningStats.recent().size)
            HiddenHistory.all().keys.forEach { HiddenHistory.put(it, null) }
        }
        ListeningStats.forgetAll()
    }

    @Test
    fun `a file played on another phone counts here, but is not offered as a file of this one`() {
        val server = Server()
        ready(server)
        val a = Phone(1, server)
        val b = Phone(2, server)
        a.use {
            ListeningStats.record(Song("content://media/external/audio/media/7", "My own file", "Me", "content://media/external/audio/albumart/7"), 60_000, countsAsPlay = true)
            ListeningStats.record(song("2"), 30_000, countsAsPlay = true)
            assertEquals("on its own phone it is there", 2, ListeningStats.recent().size)
            a.sync()
        }
        ListeningStats.forgetAll()
        b.use {
            b.sync()
            assertEquals(listOf(song("2").title), ListeningStats.recent().map { it.first.title })
            val summary = ListeningStats.summary(com.music.bitchord.data.stats.ReplayPeriod.entries.first())
            assertEquals(90_000L, summary.totalMs)
            val file = summary.songs.first { it.song.title == "My own file" }.song
            assertTrue(ListeningStats.isElsewhere(file.videoId))
            assertEquals(null, file.thumbnailUrl)
        }
        ListeningStats.forgetAll()
    }

    @Test
    fun `one account is one account, signed in to with Google or with Discord`() {
        val server = Server()
        ready(server)
        val a = Phone(1, server)
        a.use {
            LocalPlaylistStore.savePlaylist("Mine", listOf(song("1")))
            ListeningStats.record(song("1"), 60_000, countsAsPlay = true)
            a.sync("discord")
        }
        val install = a.state.install
        a.use {
            a.sync("google", signIn = 2)
            assertEquals(listOf("Mine"), LocalPlaylistStore.playlists.value.map { it.title })
            assertEquals("what this phone heard stays this phone's", 60_000L, ListeningStats.exportAll().flatMap { it.tracks }.sumOf { it.ms })
        }
        assertEquals(install, a.state.install)
        ListeningStats.forgetAll()
    }

    @Test
    fun `a phone emptied since finds its own listening again, once`() {
        val server = Server()
        ready(server)
        val a = Phone(1, server)
        a.use {
            ListeningStats.record(song("1"), 60_000, countsAsPlay = true)
            a.sync()
            // Emptied by the fault of build 25 to 30, and something heard since.
            ListeningStats.forgetAll()
            ListeningStats.record(song("2"), 5_000, countsAsPlay = true)
            a.state = a.state.copy(version = 0)
            a.sync()
        }
        fun heard() = runBlocking { ListeningStats.summary(com.music.bitchord.data.stats.ReplayPeriod.entries.first()) }.totalMs
        assertEquals(65_000L, heard())
        a.use { a.state = a.state.copy(version = 0, historyAt = 0); a.sync(); a.sync() }
        assertEquals("and not twice", 65_000L, heard())
        ListeningStats.forgetAll()
    }

    @Test
    fun `another person on the same phone has nothing of the first one`() {
        val server = Server()
        ready(server)
        val a = Phone(1, server)
        a.use {
            LocalPlaylistStore.savePlaylist("Hers", listOf(song("1")))
            ListeningStats.record(song("1"), 60_000, countsAsPlay = true)
            a.sync()
            val his = AppLoginSession(provider = "google", subject = "him by google", sessionToken = "him")
            a.state = SavedThings.visit(checkNotNull(SavedThings.meet(a.state, his)), his)
            assertTrue(LocalPlaylistStore.playlists.value.isEmpty())
            assertTrue(ListeningStats.exportAll().flatMap { it.tracks }.isEmpty())
            // And she finds all of hers when she signs in again.
            a.sync(signIn = 2)
            assertEquals(listOf("Hers"), LocalPlaylistStore.playlists.value.map { it.title })
        }
        assertEquals(60_000L, runBlocking { ListeningStats.summary(com.music.bitchord.data.stats.ReplayPeriod.entries.first()) }.totalMs)
        assertTrue("nothing of hers is his", server.accounts.getValue("him").keys.none { it.startsWith("playlist") || it.startsWith("history") })
        ListeningStats.forgetAll()
    }

    @Test
    fun `another account finds an empty phone, and what was never saved is asked about`() {
        val server = Server()
        ready(server)
        val a = Phone(1, server)
        a.use {
            LocalPlaylistStore.savePlaylist("Saved", listOf(song("1")))
            a.sync()
            assertNotNull("all of it is saved: nothing to ask", SavedThings.leave(a.state))
            assertTrue(LocalPlaylistStore.playlists.value.isEmpty())
        }
        a.use {
            a.state = SavedState(install = "phone1")
            LocalPlaylistStore.savePlaylist("Saved", listOf(song("1")))
            a.sync()
            Thread.sleep(5)
            LocalPlaylistStore.savePlaylist("Never saved", listOf(song("7")))
            assertNull(SavedThings.leave(a.state))
            assertEquals(listOf("Never saved"), LocalPlaylistStore.playlists.value.map { it.title })
            assertEquals(2, SavedThings.status.value.foreign)
        }
    }

    @Test
    fun `an Apple song is the same on every phone`() {
        val out = PortableIds.outgoing("{\"v\":\"src:abc-1::1440871420\"}", own = listOf("abc-1"))
        assertEquals("{\"v\":\"src:apple::1440871420\"}", out)
        assertEquals("{\"v\":\"src:xyz-2::1440871420\"}", PortableIds.incoming(out, own = listOf("xyz-2")))
        // Another addon's songs keep their number.
        assertEquals("src:other::1", PortableIds.outgoing("src:other::1", own = listOf("abc-1")))

        val made = SavedPlaylists.joined(
            now = emptyList(),
            changes = mapOf(
                "playlist/p" to buildJsonObject { put("t", "List") },
                "song/p:src:apple::1" to buildJsonObject {
                    put("s", buildJsonObject { put("videoId", "src:apple::1"); put("title", "One"); put("artist", "A") })
                    put("p", 0.0)
                },
            ),
            places = emptyMap(),
            own = listOf("xyz-2"),
        )
        assertEquals("src:xyz-2::1", made.single().songs.single().videoId)
    }

    @Test
    fun `places leave room and keep their order`() {
        val first = placesFor(listOf("a", "b", "c"), emptyMap())
        assertEquals(listOf(0.0, 1024.0, 2048.0), first.values.toList())
        val between = placesFor(listOf("n", "a", "x", "y", "b", "c", "z"), first)
        assertEquals(first["a"], between["a"])
        assertEquals(listOf("n", "a", "x", "y", "b", "c", "z"), between.entries.sortedBy { it.value }.map { it.key })
        val turned = placesFor(listOf("c", "b", "a"), first)
        assertEquals(listOf("c", "b", "a"), turned.entries.sortedBy { it.value }.map { it.key })
        // Two hundred times into the same gap.
        var ids = listOf("a", "b")
        var known = placesFor(ids, emptyMap())
        repeat(200) { ids = listOf(ids[0], "m$it") + ids.drop(1); known = placesFor(ids, known) }
        assertEquals(ids, known.entries.sortedBy { it.value }.map { it.key })
        assertFalse(known.values.toSet().size != ids.size)
    }

    @Test
    fun `made and thrown away before anybody heard of it`() {
        val state = SavedState().noting(mapOf("pin/1" to JsonPrimitive(1)), { true }, now = 10)
        assertEquals(10L, state.unsent.getValue("pin/1").at)
        assertEquals("the hour of a change does not move", 10L, state.noting(mapOf("pin/1" to JsonPrimitive(1)), { true }, now = 20).unsent.getValue("pin/1").at)
        assertTrue(state.noting(emptyMap(), { true }, now = 30).unsent.isEmpty())
        assertTrue(JsonNull is JsonElement)
    }
}
