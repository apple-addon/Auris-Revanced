package com.music.bitchord.ui.player

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Where title, artist and buttons are between the bar and the player: one of each, and never on the cover. */
class CoverTripTest {
    /** The bar and the open player of one layout, in dp: cover, title, artist, play, next. */
    private class Look(val name: String, val mini: Rect, val open: Rect, val bar: List<Rect>, val player: List<Rect>, val flip: Float? = null)

    private fun box(x: Float, y: Float, w: Float, h: Float) = Rect(x, y, x + w, y + h)

    private val upright = Look(
        "upright", box(22f, 772f, 44f, 44f), box(32f, 130f, 343f, 343f),
        listOf(box(78f, 772f, 180f, 22f), box(78f, 794f, 120f, 20f), box(300f, 784f, 21f, 21f), box(344f, 784f, 21f, 21f)),
        listOf(box(32f, 545f, 260f, 27f), box(32f, 572f, 160f, 24f), box(188f, 690f, 30f, 30f), box(292f, 680f, 51f, 51f)),
    )
    private val sideways = Look(
        "sideways", box(816f, 682f, 44f, 44f), box(90f, 117f, 516f, 516f),
        listOf(box(872f, 682f, 120f, 22f), box(872f, 704f, 100f, 20f), box(1050f, 694f, 21f, 21f), box(1090f, 694f, 21f, 21f)),
        listOf(box(715f, 205f, 340f, 27f), box(715f, 234f, 130f, 24f), box(915f, 360f, 30f, 30f), box(1010f, 350f, 51f, 51f)),
    )

    /** With the queue open the cover is a small one in the head, and the names stand beside it. */
    private val queue = Look(
        "queue", box(22f, 772f, 44f, 44f), box(32f, 60f, 62f, 62f),
        listOf(box(78f, 772f, 180f, 22f), box(78f, 794f, 120f, 20f), box(300f, 784f, 21f, 21f), box(344f, 784f, 21f, 21f)),
        listOf(box(106f, 68f, 180f, 22f), box(106f, 90f, 130f, 20f), box(188f, 690f, 30f, 30f), box(292f, 680f, 51f, 51f)),
    )

    /** A tablet held upright (Tab S9, 753 x 1204 dp): a narrow bar in the middle, a cover much wider than it. */
    private val tablet = Look(
        "tablet", box(190f, 1066f, 36f, 36f), box(133f, 183f, 472f, 472f),
        listOf(box(232f, 1066f, 196f, 18f), box(232f, 1084f, 90f, 16f), box(484f, 1074f, 21f, 21f), box(520f, 1074f, 21f, 21f)),
        listOf(box(98f, 778f, 262f, 27f), box(98f, 805f, 137f, 24f), box(355f, 1012f, 36f, 36f), box(442f, 1012f, 36f, 36f)),
    )
    private val looks = listOf(upright, sideways, queue, tablet)
    private val Look.wide get() = if (name == "sideways") 1204f else if (name == "tablet") 753f else 393f

    /** The bar's pill and the window, from which the player's panel grows. The player hangs in the panel's head. */
    private val Look.pill get() = Rect(mini.left - 8f, mini.top - 7f, bar.last().right + 20f, mini.bottom + 7f)
    private val Look.window get() = if (name == "sideways") 753f else if (name == "tablet") 1204f else 852f
    private fun Look.down(t: Float) = (1f - t) * pill.top
    private fun Look.lowest(t: Float) = pill.bottom + (window - pill.bottom) * t - down(t)

    /** Something of the bar, seen from the player at [t]: the bar stands still and the player rises. */
    private fun Look.barAt(rect: Rect, t: Float) = rect.translate(0f, -down(t))
    /** As the player's sleeve goes: see `dockRide`. */
    private fun Look.cover(t: Float) =
        lerp(barAt(mini, t), open.translate(0f, -down(t) * (1f - coverRide(mini.bottom, open.bottom, pill.top))), t)
    private fun Look.at(t: Float) = CoverTrip(barAt(mini, t), open, cover(t), down(t), rest(t))
    private fun Look.rest(t: Float) =
        down(t) * if (at0.goesUnder(bar[0], player[0])) restKeeps(coverRide(mini.bottom, open.bottom, pill.top), t) else 1f
    private val Look.at0 get() = CoverTrip(barAt(mini, 0f), open, cover(0f))
    private fun Look.under(i: Int) = at0.goesUnder(bar[i], player[i])

    /** The shares of the way at which the player's own name is seen: under the cover it comes there, beside it it flies. */
    private fun Look.steps(i: Int) = (0..200).map { it / 200f }.filter { !under(i) || it >= NAMES_COME }
    private fun Look.name(i: Int, t: Float): Rect {
        val trip = at(t)
        val from = barAt(bar[i], t)
        val at = trip.name(from, player[i], player[0].top, t)
        val high = from.height + (player[i].height - from.height) * t
        val wide = from.width + (player[i].width - from.width) * t
        val left = if (trip.mirrored) at.x - wide else at.x
        return Rect(left, at.y - high / 2f, left + wide, at.y + high / 2f)
    }
    private fun Look.button(i: Int, t: Float) = at(t).button(barAt(bar[i], t), player[i], t, lowest = lowest(t))

    @Test
    fun `they leave the bar where they stand and arrive where they belong`() = looks.forEach { look ->
        for (i in 0..1) {
            val bar = look.barAt(look.bar[i], 0f)
            if (look.under(i)) near(Offset(bar.left, bar.center.y), look.at(0f).beside(bar), "${look.name} $i in the bar")
            else near(bar.topLeft, look.name(i, 0f).topLeft, "${look.name} $i in the bar")
            near(look.player[i].topLeft, look.name(i, 1f).topLeft, "${look.name} $i in the player")
        }
        for (i in 2..3) {
            near(look.barAt(look.bar[i], 0f).center, look.button(i, 0f), "${look.name} $i in the bar")
            near(look.player[i].center, look.button(i, 1f), "${look.name} $i in the player")
        }
    }

    @Test
    fun `no name lies on the cover on the way, and the artist stays under the title`() = looks.forEach { look ->
        for (i in 0..1) for (t in look.steps(i)) {
            val cover = look.cover(t)
            val name = look.name(i, t)
            val into = minOf(cover.right - name.left, cover.bottom - name.top)
            assertTrue(name.left >= cover.right - 1f || into <= name.height * 0.35f, "${look.name}: $i at $t lies $into on the cover")
            assertTrue(look.name(1, t).center.y > look.name(0, t).center.y + 12f, "${look.name}: the lines at $t")
        }
    }

    /** It went right, down and left round the cover's corner until 2026-12-30. */
    @Test
    fun `the player's name stands under the cover from its first picture on, inside the panel and at the cover's edge`() =
        listOf(upright, tablet).forEach { look ->
            assertTrue(look.under(0) && NAMES_GONE < NAMES_COME)
            for (i in 0..1) for (t in look.steps(i)) {
                val name = look.name(i, t)
                assertEquals(look.player[i].left - look.open.left, name.left - look.cover(t).left, 0.6f, "${look.name} $i at $t")
                // Hardly seen yet before that.
                if (t > NAMES_COME + 0.06f) assertTrue(name.bottom <= look.lowest(t) + 3f, "${look.name}: $i at $t is under the panel's edge: $name, ${look.lowest(t)}")
            }
        }

    /** The seek bar ran through the play button until 2026-12-30: the rest rose with the panel, over the whole window. */
    @Test
    fun `the rest of the player is clear of the names and the buttons by the time it is seen`() {
        val seek = Rect(32f, 618f, 361f, 662f)
        for (step in (DOCK_REST_COMES * 200).toInt() + 2..200) {
            val t = step / 200f
            val rest = seek.translate(0f, upright.rest(t) - upright.down(t))
            for (i in 2..3) assertTrue(!around(upright.button(i, t), 14f + 16f * t).overlaps(rest), "button $i at $t: $rest")
            assertTrue(upright.name(1, t).bottom - 4f <= rest.top, "the artist at $t: ${upright.name(1, t)}, $rest")
        }
    }

    private fun around(at: Offset, side: Float) = Rect(at.x - side / 2f, at.y - side * 0.35f, at.x + side / 2f, at.y + side * 0.35f)

    /** The five buttons of the wide bar and where they go: transport in a row, the words and the queue in one below it. */
    @Test
    fun `lying on its side no button crosses another, a name or the seek bar`() {
        val bar = listOf(1010f, 1050f, 1090f, 1132f, 1168f).map { box(it, 694f, 21f, 21f) }
        val player = listOf(box(808f, 350f, 51f, 51f), box(915f, 360f, 30f, 30f), box(1010f, 350f, 51f, 51f), box(778f, 480f, 24f, 24f), box(1054f, 480f, 24f, 24f))
        val seek = box(715f, 300f, 430f, 8f)
        for (step in 0..200) {
            val t = step / 200f
            val at = bar.indices.map { i ->
                val middle = sideways.at(t).button(sideways.barAt(bar[i], t), player[i], t, late = i >= 3, lowest = sideways.lowest(t))
                around(middle, 14f + (if (i == 0 || i == 2) 20f else 12f) * t)
            }
            for (a in at.indices) for (b in a + 1 until at.size) assertTrue(!at[a].overlaps(at[b]), "$a and $b at $t: ${at[a]} ${at[b]}")
            for (i in 0..1) {
                // As long as they may be read, in the bar's words or the player's.
                val name = sideways.name(i, t)
                val trip = sideways.at(t)
                val end = trip.reach(Rect(name.left, name.top, name.left, name.bottom), 120f, 340f, 1190f, at, 7f, 14f, t)
                for (b in at) assertTrue(!Rect(name.left, name.top + 3f, minOf(end, name.left + 340f * (0.7f + 0.3f * t)), name.bottom - 3f).overlaps(b), "name $i to $end at $t under $b")
            }
            for (b in at) assertTrue(b.bottom <= sideways.lowest(t) + 1f, "cut by the panel's edge at $t: $b, ${sideways.lowest(t)}")
            // The equalizer's button stands in the middle of the lowest row, and is seen from here on.
            if (t > CLEAR_FROM) for (b in at) assertTrue(!b.overlaps(around(Offset(928f, 492f), 26f)), "over the equalizer at $t: $b")
            // The seek bar is seen from about here on.
            if (t > 0.72f) for (b in at) assertTrue(!b.overlaps(seek), "over the seek bar at $t: $b")
        }
    }

    @Test
    fun `upright play and next go the short way over the screen, on the panel, clear of the cover and of each other`() {
        listOf(upright, tablet).forEach { look ->
            for (i in 2..3) {
                val from = look.bar[i].center
                val to = look.player[i].center
                for (step in 0..200) {
                    val t = step / 200f
                    val at = look.button(i, t) + Offset(0f, look.down(t))
                    assertTrue(at.y in minOf(from.y, to.y) - 0.5f..maxOf(from.y, to.y) + 0.5f && at.x in minOf(from.x, to.x) - 0.5f..maxOf(from.x, to.x) + 0.5f, "${look.name} $i at $t: $at")
                    val seen = around(look.button(i, t), 14f + 16f * t)
                    assertTrue(seen.bottom <= look.lowest(t) + 1f, "${look.name}: $i cut by the panel's edge at $t")
                    assertTrue(!seen.overlaps(look.cover(t)), "${look.name}: $i on the cover at $t: $seen, ${look.cover(t)}")
                }
            }
            for (step in 0..200) assertTrue(!around(look.button(2, step / 200f), 30f).overlaps(around(look.button(3, step / 200f), 30f)), "${look.name} at $step")
        }
        // From the bar's height on they are part of their row.
        for (step in 180..200) {
            val t = step / 200f
            assertEquals(upright.player[2].center.y + upright.rest(t) - upright.down(t), upright.button(2, t).y, 3f, "play is one of its row at $t")
        }
    }

    @Test
    fun `a title that fits into the bar is read whole all the way, up to a button at its height`() = listOf(upright, tablet).forEach { look ->
        for (i in 0..1) for (t in look.steps(i)) {
            val at = (2..3).map { around(look.button(it, t), 14f + 16f * t) }
            run {
                val name = look.name(i, t)
                // The player's column is as wide as its words upright.
                val line = Rect(name.left, name.top, name.left, name.bottom)
                // As long as the bar's column, and letters that grow on the way.
                val bar = look.bar[i].width * name.height / look.bar[i].height
                val words = name.left + minOf(name.width, bar)
                val end = look.at(t).reach(line, bar, look.player[i].width, look.wide - 10f, at, 6f, 14f, t)
                val button = at.filter { it.top - 6f < name.bottom && it.bottom + 6f > name.top }.minOfOrNull { it.left - 6f } ?: look.wide
                assertTrue(end >= minOf(words + 14f, button) - 1f, "${look.name}: $i at $t is cut at ${end - name.left} of ${words - name.left}")
                assertTrue(at.none { it.top < name.bottom && it.bottom > name.top && it.left < minOf(end, words) }, "${look.name}: $i on a button at $t")
            }
        }
    }

    @Test
    fun `nothing leaps between two pictures`() = looks.forEach { look ->
        val far = (look.mini.center - look.open.center).getDistance() + look.open.width
        for (step in 1..200) for (i in 0..3) {
            if (i < 2 && look.under(i) && (step - 1) / 200f < NAMES_COME) continue
            val before = if (i < 2) look.name(i, (step - 1) / 200f).topLeft else look.button(i, (step - 1) / 200f)
            val now = if (i < 2) look.name(i, step / 200f).topLeft else look.button(i, step / 200f)
            assertTrue((now - before).getDistance() < far / 40f, "${look.name}: $i leaps ${(now - before).getDistance()} at ${step / 200f}")
        }
    }

    @Test
    fun `read from the right it is the same, mirrored`() {
        fun Rect.flip() = Rect(400f - right, top, 400f - left, bottom)
        val urdu = Look("mirrored", upright.mini.flip(), upright.open.flip(), upright.bar.map { it.flip() }, upright.player.map { it.flip() })
        for (step in 0..20) for (i in 0..1) near(upright.name(i, step / 20f).flip().topLeft, urdu.name(i, step / 20f).topLeft, "at $step")
    }

    private fun near(want: Offset, is_: Offset, what: String) = assertTrue((want - is_).getDistance() < 0.6f, "$what: $is_, wanted $want")
}
