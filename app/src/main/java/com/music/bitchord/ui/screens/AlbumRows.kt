package com.music.bitchord.ui.screens

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.Song

/**
 * The numbers beside an album's songs, by [Song.videoId]: the sleeve's own, which begin again on every
 * disc and leave out a song Apple does not carry. Where one song does not say its number, or two say
 * the same, all of them are counted through instead.
 */
internal fun albumNumbers(songs: List<Song>): Map<String, Int> {
    val own = songs.map { (it.discNumber ?: 1) to it.trackNumber }
    val told = own.all { it.second != null } && own.distinct().size == own.size
    return songs.withIndex().associate { (place, song) -> song.videoId to (song.trackNumber.takeIf { told } ?: (place + 1)) }
}

/** The places in [songs] where a disc begins, and which one; empty on an album of a single disc. */
internal fun discStarts(songs: List<Song>): Map<Int, Int> {
    if (songs.mapNotNull { it.discNumber }.distinct().size < 2) return emptyMap()
    val starts = LinkedHashMap<Int, Int>()
    var disc: Int? = null
    songs.forEachIndexed { place, song ->
        val its = song.discNumber ?: disc ?: 1
        if (its != disc) starts[place] = its
        disc = its
    }
    return starts
}

/** Whether a credit names more than one artist, so that the songs under it are likely to name their own. */
internal fun namesSeveral(credit: String): Boolean =
    ", " in credit || " & " in credit || credit.trim().equals("Various Artists", ignoreCase = true)

/**
 * A playlist's notes as Apple shows them: all of [text] where it [fits], or as much of it as leaves room
 * for "… MORE" behind the last word.
 */
internal fun notesUpToMore(text: String, more: String, ink: Color, fits: (AnnotatedString) -> Boolean): AnnotatedString {
    val whole = AnnotatedString(text)
    if (fits(whole)) return whole
    fun upTo(end: Int) = buildAnnotatedString {
        append(text.take(end).trimEnd(' ', ',', '.', '\n')); append("\u2026 ")
        withStyle(SpanStyle(color = ink, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, letterSpacing = 0.sp)) { append(more) }
    }
    var least = 0
    var most = text.length
    while (least < most) {
        val middle = (least + most + 1) / 2
        if (fits(upTo(middle))) least = middle else most = middle - 1
    }
    return upTo(least)
}

/** An album, playlist or artist from Apple's catalogue or library: the pages whose top bar is Apple's own, share and menu. */
internal fun DetailPage.isAppleRelease(): Boolean =
    appleCatalogue && (type == BrowseType.ALBUM || type == BrowseType.PLAYLIST || type == BrowseType.ARTIST) && editorialDestination == null &&
        !browseId.startsWith("apple:library:") && !browseId.startsWith("apple:charts")
