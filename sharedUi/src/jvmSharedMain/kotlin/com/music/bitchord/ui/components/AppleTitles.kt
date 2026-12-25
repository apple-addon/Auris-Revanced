package com.music.bitchord.ui.components

import androidx.compose.runtime.Composable
import com.music.bitchord.sharedui.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * A heading of Apple's pages in the app's language.
 *
 * Apple writes these in English for the listener's country, whatever language
 * the app is in, and asking it for another one turned the names of songs and
 * artists into that script as well. The headings are a small fixed set, so the
 * known ones are put into the app's language here, as they are drawn; one this
 * list does not know (an editor's own line) stays as Apple wrote it.
 */
@Composable
fun appleTitle(title: String): String {
    val plain = title.replace('\u00A0', ' ').trim()
    APPLE_TITLES[plain.lowercase().replace('\u2019', '\'')]?.let { return stringResource(it) }
    for ((start, text) in APPLE_TITLE_STARTS) {
        if (plain.length > start.length && plain.startsWith(start, ignoreCase = true)) {
            return stringResource(text, plain.substring(start.length))
        }
    }
    return title
}

private val APPLE_TITLES: Map<String, StringResource> = hashMapOf(
    "all" to Res.string.apple_title_all,
    "popular" to Res.string.apple_title_c_popular,
    "popular concerts" to Res.string.apple_title_c_popular_concerts,
    "performing artists" to Res.string.apple_title_performing_artists,
    "composition & lyrics" to Res.string.apple_title_composition_lyrics,
    "production & engineering" to Res.string.apple_title_production_engineering,
    "this week" to Res.string.apple_title_c_this_week,
    "next week" to Res.string.apple_title_c_next_week,
    "more upcoming" to Res.string.apple_title_c_more_upcoming,
    "upcoming" to Res.string.apple_title_c_upcoming,
    "concerts this week" to Res.string.apple_title_c_concerts_this_week,
    "concerts next week" to Res.string.apple_title_c_concerts_next_week,
    "more upcoming concerts" to Res.string.apple_title_c_more_upcoming_concerts,
    "categories" to Res.string.apple_title_categories,
    "category" to Res.string.apple_title_category,
    "videos" to Res.string.apple_title_videos,
    "curators" to Res.string.apple_title_curators,
    "curator" to Res.string.apple_title_curator,
    "genres" to Res.string.apple_title_genres,
    "genre" to Res.string.apple_title_genre,
    "podcasts" to Res.string.apple_title_podcasts,
    "podcast" to Res.string.apple_title_podcast,
    "episode" to Res.string.apple_title_episode,
    "more" to Res.string.apple_title_more,
    "album" to Res.string.apple_title_album,
    "artist" to Res.string.apple_title_artist,
    "song" to Res.string.apple_title_song,
    "playlist" to Res.string.apple_title_playlist,
    "station" to Res.string.apple_title_station,
    "music video" to Res.string.apple_title_music_video,
    "video extras" to Res.string.apple_title_video_extras,
    "top picks for you" to Res.string.apple_title_top_picks_for_you,
    "made for you" to Res.string.apple_title_made_for_you,
    "recently played" to Res.string.apple_title_recently_played,
    "recently added" to Res.string.apple_title_recently_added,
    "new releases for you" to Res.string.apple_title_new_releases_for_you,
    "new releases" to Res.string.apple_title_new_releases,
    "new release" to Res.string.apple_title_new_release,
    "latest release" to Res.string.apple_title_latest_release,
    "stations for you" to Res.string.apple_title_stations_for_you,
    "radio station" to Res.string.apple_title_radio_station,
    "live station" to Res.string.apple_title_live_station,
    "favourite artists" to Res.string.apple_title_favourite_artists,
    "favorite artists" to Res.string.apple_title_favorite_artists,
    "replay: your top music" to Res.string.apple_title_replay_your_top_music,
    "on air now" to Res.string.apple_title_on_air_now,
    "latest radio episodes" to Res.string.apple_title_latest_radio_episodes,
    "top songs" to Res.string.apple_title_top_songs,
    "top albums" to Res.string.apple_title_top_albums,
    "top playlists" to Res.string.apple_title_top_playlists,
    "top music videos" to Res.string.apple_title_top_music_videos,
    "top videos" to Res.string.apple_title_top_videos,
    "top results" to Res.string.apple_title_top_results,
    "top charts" to Res.string.apple_title_top_charts,
    "latest songs" to Res.string.apple_title_latest_songs,
    "best new songs" to Res.string.apple_title_best_new_songs,
    "new music" to Res.string.apple_title_new_music,
    "albums" to Res.string.apple_title_albums,
    "essential albums" to Res.string.apple_title_essential_albums,
    "singles & eps" to Res.string.apple_title_singles_eps,
    "live albums" to Res.string.apple_title_live_albums,
    "compilations" to Res.string.apple_title_compilations,
    "appears on" to Res.string.apple_title_appears_on,
    "more to see" to Res.string.apple_title_more_to_see,
    "more to hear" to Res.string.apple_title_more_to_hear,
    "featured on" to Res.string.apple_title_featured_on,
    "music videos" to Res.string.apple_title_music_videos,
    "playlists" to Res.string.apple_title_playlists,
    "artist playlists" to Res.string.apple_title_artist_playlists,
    "similar artists" to Res.string.apple_title_similar_artists,
    "songs" to Res.string.apple_title_songs,
    "artists" to Res.string.apple_title_artists,
    "stations" to Res.string.apple_title_stations,
    "related" to Res.string.apple_title_related,
    "related albums" to Res.string.apple_title_related_albums,
    "you might also like" to Res.string.apple_title_you_might_also_like,
    "now in spatial audio" to Res.string.apple_title_now_in_spatial_audio,
    "coming soon" to Res.string.apple_title_coming_soon,
    "browse by category" to Res.string.apple_title_browse_by_category,
    "daily top 100" to Res.string.apple_title_daily_top_100,
    "city charts" to Res.string.apple_title_city_charts,
    "more to explore" to Res.string.apple_title_more_to_explore,
    "broadcast radio" to Res.string.apple_title_broadcast_radio,
    "artist interviews" to Res.string.apple_title_artist_interviews,
    "everyone's talking about" to Res.string.apple_title_everyones_talking_about,
    "hosted shows" to Res.string.apple_title_hosted_shows,
    "recommended playlist" to Res.string.apple_title_recommended_playlist,
    "updated playlist" to Res.string.apple_title_updated_playlist,
    "new album" to Res.string.apple_title_new_album,
    "listen now" to Res.string.apple_title_listen_now,
)

private val APPLE_TITLE_STARTS: List<Pair<String, StringResource>> = listOf(
    "More by " to Res.string.apple_title_more_by,
    "More from " to Res.string.apple_title_more_from,
    "More Like " to Res.string.apple_title_more_like,
)
