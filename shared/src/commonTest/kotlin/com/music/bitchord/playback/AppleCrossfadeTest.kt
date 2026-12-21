package com.music.bitchord.playback

import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppleCrossfadeTest {
    private fun near(expected: Double, actual: Float, tolerance: Double = 1e-4) =
        assertTrue(abs(expected - actual) < tolerance, "expected $expected, got $actual")

    @Test
    fun fadeInIsApplesLogCurve() {
        near(0.0, AppleCrossfade.fadeInLevel(0f))
        near(1.0, AppleCrossfade.fadeInLevel(1f))
        for (p in listOf(0.1, 0.25, 0.5, 0.75, 0.9)) {
            near(ln(1 + p) / ln(2.0), AppleCrossfade.fadeInLevel(p.toFloat()))
        }
    }

    @Test
    fun fadeOutIsApplesExponentialCurve() {
        near(1.0, AppleCrossfade.fadeOutLevel(0f))
        near(0.0, AppleCrossfade.fadeOutLevel(1f))
        for (p in listOf(0.1, 0.25, 0.5, 0.75, 0.9)) {
            near((10.0.pow(1 - p) - 1) / 9, AppleCrossfade.fadeOutLevel(p.toFloat()))
        }
    }

    @Test
    fun theTwoLevelsNeverSumAboveOne() {
        for (i in 0..100) {
            val p = i / 100f
            assertTrue(AppleCrossfade.fadeInLevel(p) + AppleCrossfade.fadeOutLevel(p) <= 1.0001f, "at $p")
        }
    }

    @Test
    fun manualPlanEndsWithTheOutgoingSong() {
        val plan = AppleCrossfade.manualPlan(outgoingDurationMs = 200_000, fadeMs = 6_000)
        assertEquals(194_000, plan.incomingStartMs)
        assertEquals(AppleCrossfade.Fade(194_000, 6_000), plan.fadeOut)
        assertEquals(plan.fadeOut, plan.fadeIn)
        assertNull(plan.crossingMs)
        // Before the crossfade the outgoing song is untouched.
        near(1.0, plan.outLevel(190_000.0))
        near(0.0, plan.inLevel(190_000.0))
        // At its end the incoming song is fully in.
        near(1.0, plan.inLevel(200_000.0))
        near(0.0, plan.outLevel(200_000.0))
    }

    @Test
    fun manualCrossingIsWhereFadeInPassesFadeOut() {
        val plan = AppleCrossfade.manualPlan(200_000, 6_000)
        // About a third of the way in.
        assertFalse(plan.crossed(194_000 + 0.32 * 6_000))
        assertTrue(plan.crossed(194_000 + 0.34 * 6_000))
    }

    @Test
    fun crossfadeEndsWhenOldIsGoneAndNewIsIn() {
        val plan = AppleCrossfade.manualPlan(200_000, 6_000)
        // log2(1 + p) > 0.95 from p ≈ 0.932.
        assertFalse(plan.done(194_000 + 0.92 * 6_000))
        assertTrue(plan.done(194_000 + 0.94 * 6_000))
    }

    @Test
    fun nextTrackOfTheSameDiscStaysGapless() {
        val a3 = AppleCrossfade.AlbumPosition("1753101056", disc = 1, track = 3)
        val a4 = AppleCrossfade.AlbumPosition("1753101056", disc = 1, track = 4)
        val a5 = AppleCrossfade.AlbumPosition("1753101056", disc = 1, track = 5)
        val b4 = AppleCrossfade.AlbumPosition("1440913570", disc = 1, track = 4)
        val disc2 = AppleCrossfade.AlbumPosition("1753101056", disc = 2, track = 4)
        assertTrue(AppleCrossfade.isNextOnAlbum(a3, a4))
        assertFalse(AppleCrossfade.isNextOnAlbum(a3, a5))
        assertFalse(AppleCrossfade.isNextOnAlbum(a4, a3))
        assertFalse(AppleCrossfade.isNextOnAlbum(a3, b4))
        assertFalse(AppleCrossfade.isNextOnAlbum(a3, disc2))
        assertFalse(AppleCrossfade.isNextOnAlbum(a3, null))
        assertFalse(canFade(outgoingAlbum = a3, incomingAlbum = a4))
        assertTrue(canFade(outgoingAlbum = a3, incomingAlbum = a5))
    }

    @Test
    fun noCrossfadeForRepeatOneVideosOrTheSameItem() {
        assertTrue(canFade())
        assertFalse(canFade(repeatOne = true))
        assertFalse(canFade(outgoingIsVideo = true))
        assertFalse(canFade(incomingIsVideo = true))
        assertFalse(canFade(sameItem = true))
    }

    @Test
    fun shortSongsNeedTwiceTheLength() {
        assertTrue(AppleCrossfade.longEnough(12_000, 6_000, composed = false))
        assertFalse(AppleCrossfade.longEnough(11_999, 6_000, composed = false))
        assertTrue(AppleCrossfade.longEnough(11_999, 6_000, composed = true))
    }

    @Test
    fun automaticWithoutAnalysisFallsBackToTheSetLength() {
        val plan = AppleCrossfade.automaticPlan(null, null, leadDurationMs = 180_000, fallbackMs = 6_000)
        assertEquals(174_000, plan.incomingStartMs)
        assertEquals(AppleCrossfade.Fade(174_000, 6_000), plan.fadeOut)
        assertTrue(plan.automatic)
    }

    @Test
    fun automaticFallbackIsTheSetLengthEndingWithTheSong() {
        val lead = AppleAudioAnalysis(
            fades = AppleAudioAnalysis.Fades(fadeOut = AppleAudioAnalysis.Span(170_000.0, 175_000.0)),
        )
        val plan = AppleCrossfade.automaticPlan(lead, null, leadDurationMs = 180_000, fallbackMs = 6_000)
        // Apple's fallback runs to the song's end, not to the analysed fade-out.
        assertEquals(174_000, plan.incomingStartMs)
        assertEquals(AppleCrossfade.Fade(174_000, 6_000), plan.fadeOut)
        assertNull(plan.crossingMs)
        // Apple composes from the loudness curves: fades alone fall back too.
        val follow = AppleAudioAnalysis(
            fades = AppleAudioAnalysis.Fades(fadeIn = AppleAudioAnalysis.Span(0.0, 2_000.0)),
        )
        assertEquals(plan, AppleCrossfade.automaticPlan(lead, follow, 180_000, 6_000))
    }

    @Test
    fun envelopesAreRunningPeaks() {
        val values = doubleArrayOf(1.0, 3.0, 2.0)
        assertContentEquals(doubleArrayOf(1.0, 3.0, 3.0), AppleCrossfade.envelope(values, rising = true))
        assertContentEquals(doubleArrayOf(3.0, 3.0, 2.0), AppleCrossfade.envelope(values, rising = false))
    }

    @Test
    fun overlapMeasurementsMatchApplesComposer() {
        val o = assertNotNull(AppleCrossfade.overlaps(doubleArrayOf(1.0, 0.5), doubleArrayOf(0.25, 1.0)))
        assertEquals(2, o.size)
        assertEquals(0.3125, o.dip[0], 1e-9)
        assertEquals(1.0 / 6.0, o.dip[1], 1e-9)
        assertContentEquals(intArrayOf(2, 2), o.crossing)
        assertEquals(6.0, o.ratioBefore[1], 1e-9)
        assertTrue(o.ratioBefore[0] > 1e38 && o.ratioAfter[1] > 1e38)
        assertEquals(0.0, o.maxSum[0])
        assertEquals(sqrt(0.3125), o.maxSum[1], 1e-9)
    }

    /** An outgoing song fading over its last 8 s and an incoming one rising over 4 s, beats 150 ms apart. */
    private fun fadingPair(flat: Boolean = false): Pair<AppleAudioAnalysis, AppleAudioAnalysis> {
        val lead = AppleAudioAnalysis(
            beats = AppleAudioAnalysis.Beats(
                beatsInMilliseconds = (0 until 360).map { 250.0 + 500 * it },
                barsInMilliseconds = (0 until 90).map { 250.0 + 2_000 * it },
            ),
            fades = AppleAudioAnalysis.Fades(fadeOut = AppleAudioAnalysis.Span(172_000.0, 180_000.0)),
            loudnessCurve = AppleAudioAnalysis.Curve(
                (0 until 360).map { val t = 0.5 + 0.5 * it; if (flat || t <= 172) -8.0 else -8.0 - 32.0 * (t - 172) / 8 },
            ),
        )
        val follow = AppleAudioAnalysis(
            beats = AppleAudioAnalysis.Beats(
                beatsInMilliseconds = (0 until 400).map { 100.0 + 500 * it },
                barsInMilliseconds = (0 until 100).map { 100.0 + 2_000 * it },
            ),
            fades = AppleAudioAnalysis.Fades(fadeIn = AppleAudioAnalysis.Span(0.0, 4_000.0)),
            loudnessCurve = AppleAudioAnalysis.Curve(
                (0 until 400).map { if (flat) -8.0 else -40.0 + 32.0 * minOf(1.0, (0.5 + 0.5 * it) / 4) },
            ),
        )
        return lead to follow
    }

    @Test
    fun automaticOverlapsTheAnalysedFadesOnTheBeat() {
        // Expected values from an independent reference of Apple's composer.
        val (lead, follow) = fadingPair()
        val plan = AppleCrossfade.automaticPlan(lead, follow, 180_000, 6_000, followDurationMs = 200_000)
        assertTrue(plan.automatic)
        assertEquals(176_150, plan.incomingStartMs)
        assertEquals(178_000, plan.crossingMs)
        // Both songs fade on their own here, so each gets Apple's 0.1 s edge.
        assertEquals(AppleCrossfade.Fade(179_900, 100), plan.fadeOut)
        assertEquals(AppleCrossfade.Fade(176_150, 100), plan.fadeIn)
        // The incoming beats (100 ms + n·500) land on the outgoing ones (250 ms + n·500).
        assertEquals(250L, (plan.incomingStartMs + 100) % 500)
    }

    @Test
    fun automaticBarelyOverlapsTwoLoudSongs() {
        val (lead, follow) = fadingPair(flat = true)
        val plan = AppleCrossfade.automaticPlan(lead, follow, 180_000, 6_000, followDurationMs = 200_000)
        assertEquals(179_150, plan.incomingStartMs)
        assertEquals(180_000, plan.crossingMs)
        assertEquals(AppleCrossfade.Fade(179_900, 100), plan.fadeOut)
        assertEquals(AppleCrossfade.Fade(179_150, 100), plan.fadeIn)
    }

    @Test
    fun parsesTheServersAnswer() {
        val json = Json { ignoreUnknownKeys = true }
        val body = """{"analysis":{"1753101077":{"beats":{"barsInMilliseconds":[1876,4380],""" +
            """"beatsInMilliseconds":[1250,1876]},"bpm":{"main":96},"fades":{"fadeIn":{"startInMilliseconds":0,""" +
            """"endInMilliseconds":2000},"fadeOut":{"startInMilliseconds":184640,"endInMilliseconds":187320}},""" +
            """"loudnessCurve":{"value":[-14.4,-9.5]},"key":{"main":{"mode":"minor","tonic":"A♭"}},""" +
            """"album":{"id":"1753101056","disc":1,"track":3}},"1":null}}"""
        val parsed = json.decodeFromString(AppleAudioAnalysisResponse.serializer(), body).analysis
        val song = assertNotNull(parsed["1753101077"])
        assertTrue(song.hasFeatures)
        assertEquals(AppleCrossfade.AlbumPosition("1753101056", 1, 3), song.albumPosition)
        assertEquals(187_320.0, song.fades?.fadeOut?.endInMilliseconds)
        assertTrue(parsed.containsKey("1"))
        assertNull(parsed["1"])
    }

    private fun canFade(
        outgoingIsVideo: Boolean = false,
        incomingIsVideo: Boolean = false,
        repeatOne: Boolean = false,
        sameItem: Boolean = false,
        outgoingAlbum: AppleCrossfade.AlbumPosition? = null,
        incomingAlbum: AppleCrossfade.AlbumPosition? = null,
    ) = AppleCrossfade.canCrossfade(outgoingIsVideo, incomingIsVideo, repeatOne, sameItem, outgoingAlbum, incomingAlbum)
}
