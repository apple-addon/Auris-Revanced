package com.music.bitchord.data.settings

/**
 * The four ways the app can be put together, chosen in Settings > Providers
 * (2026-12-15, user). They replace the separate Source and Appearance
 * choices: each combination fixes both, and Recommendations (Autoplay) stays
 * a choice of its own.
 *
 * | Combination      | Look, Home, New/Radio, pages | Search first | Library            |
 * |------------------|------------------------------|--------------|--------------------|
 * | [YOUTUBE]        | YouTube Music                | YouTube      | the app's own      |
 * | [SPOTIFY]        | Spotify                      | Spotify      | the app's own      |
 * | [SPOTIFY_APPLE]  | Spotify                      | Apple Music  | Apple's, with the  |
 * |                  |                              |              | other providers'   |
 * | [APPLE]          | Apple Music                  | Apple Music  | Apple's            |
 *
 * The first two keep Apple's catalogue out entirely: no Apple search, pages,
 * library, likes or Autoplay. With an Apple Music addon installed, songs may
 * still *play* from it and show its lyrics, as any playback source may.
 * [APPLE] alone keeps playback to Apple's own catalogue, apart from songs the
 * listener picks out of the Spotify or YouTube search results.
 *
 * Stored as the [ProviderAxes] UI and Source values it maps to, so nothing
 * else that reads the axes has to change.
 */
enum class ProviderCombination(
    /** The look: Home, the tab bar, New/Radio and the catalogue pages. */
    val ui: MusicProvider,
    /** Search's first catalogue, the Library, likes and playlists. */
    val source: MusicProvider,
) {
    YOUTUBE(MusicProvider.YOUTUBE, MusicProvider.YOUTUBE),
    SPOTIFY(MusicProvider.SPOTIFY, MusicProvider.SPOTIFY),
    SPOTIFY_APPLE(MusicProvider.SPOTIFY, MusicProvider.APPLE),
    APPLE(MusicProvider.APPLE, MusicProvider.APPLE),
    ;

    /** Whether Apple's catalogue (search, library, pages, Autoplay) is part of it. */
    val usesApple: Boolean get() = source == MusicProvider.APPLE

    companion object {
        /**
         * The combination a pair of axes stands for. Pairs the old separate
         * choices allowed that are not one of the four land on the nearest:
         * Apple's look is Apple Music; Apple as the source is Spotify + Apple;
         * otherwise the look decides.
         */
        fun of(axes: ProviderAxes): ProviderCombination = when {
            axes.ui == MusicProvider.APPLE -> APPLE
            axes.source == MusicProvider.APPLE -> SPOTIFY_APPLE
            axes.ui == MusicProvider.SPOTIFY -> SPOTIFY
            else -> YOUTUBE
        }
    }
}
