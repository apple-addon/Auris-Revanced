package com.music.bitchord.ui.screens

import com.music.bitchord.ui.uiText
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VideoLabel
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.music.bitchord.words.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.lyrics.translationLanguageName
import com.music.bitchord.data.settings.AppSettings
import java.util.Locale
import kotlin.math.roundToInt

/** The Now Playing category: the player's look, its artwork and its lyrics. */
@Composable
internal fun NowPlayingSettings(
    search: SettingsSearch,
    sheets: SettingsSheets,
    windowWidth: Dp,
    onLyricsSources: () -> Unit,
    onTranslationLanguage: () -> Unit,
) {
    val context = LocalContext.current
    val lyricsBlur by AppSettings.lyricsBlur.collectAsStateWithLifecycle()
    val animatedCanvas by AppSettings.animatedCanvas.collectAsStateWithLifecycle()
    val animatedArtwork by AppSettings.animatedArtwork.collectAsStateWithLifecycle()
    val reducePlayerMotion by AppSettings.reducePlayerMotion.collectAsStateWithLifecycle()
    val canvasOverCellular by AppSettings.canvasOverCellular.collectAsStateWithLifecycle()
    val miniPlayerMotion by AppSettings.miniPlayerMotion.collectAsStateWithLifecycle()
    val syncedLyrics by AppSettings.syncedLyrics.collectAsStateWithLifecycle()
    val lyricsSources by AppSettings.lyricsSources.collectAsStateWithLifecycle()
    val translationLanguage by AppSettings.translationLanguage.collectAsStateWithLifecycle()
    val hideVolumeBar by AppSettings.hideVolumeBar.collectAsStateWithLifecycle()
    val hideSongStatus by AppSettings.hideSongStatus.collectAsStateWithLifecycle()
    val textGlow by AppSettings.textGlow.collectAsStateWithLifecycle()
    val liveBlur by AppSettings.liveBlur.collectAsStateWithLifecycle()
    val spotifyCanvasOn by AppSettings.spotifyCanvasEnabled.collectAsStateWithLifecycle()
    val prioritizeSpotify by AppSettings.prioritizeSpotifyCanvas.collectAsStateWithLifecycle()
    val showNowPlayingLyrics by AppSettings.showNowPlayingLyrics.collectAsStateWithLifecycle()
    val transportSmoothness by AppSettings.transportSmoothness.collectAsStateWithLifecycle()
    val saveScope = rememberCoroutineScope()
    // What one sees first, then the words, the cover, and what costs battery.
    SearchableSettingsGroup(search, SettingsCategory.NOW_PLAYING, header = "Player look") {
        playerColourRows()
        val nowPlayingColorsTitle = stringResource(R.string.custom_now_playing)
        row(nowPlayingColorsTitle, "colour", "color", "buttons", "seekbar", "text", "lyrics", "artwork") {
            SettingsRow(
                icon = Icons.Rounded.Palette,
                title = nowPlayingColorsTitle,
                subtitle = stringResource(R.string.custom_now_playing_help),
                onClick = { sheets.showPlayerColors = true },
            )
        }
        val hideVolumeBarTitle = stringResource(R.string.hide_volume_bar)
        row(hideVolumeBarTitle, "volume", "player") {
            SettingsRow(
                icon = Icons.Rounded.VolumeOff,
                title = hideVolumeBarTitle,
                subtitle = stringResource(R.string.hide_volume_bar_subtitle),
                trailing = {
                    SettingsSwitch(
                        checked = hideVolumeBar,
                        onCheckedChange = AppSettings::setHideVolumeBar,
                    )
                },
                onClick = { AppSettings.setHideVolumeBar(!hideVolumeBar) },
            )
        }
        val hideSongStatusTitle = stringResource(R.string.hide_song_status)
        row(hideSongStatusTitle, "player", "playing from", "played by") {
            SettingsRow(
                icon = Icons.Rounded.VisibilityOff,
                title = hideSongStatusTitle,
                subtitle = stringResource(R.string.hide_song_status_subtitle),
                trailing = {
                    SettingsSwitch(
                        checked = hideSongStatus,
                        onCheckedChange = AppSettings::setHideSongStatus,
                    )
                },
                onClick = { AppSettings.setHideSongStatus(!hideSongStatus) },
            )
        }
        hideStatusBarRow()
        upgradeBadgeRow()
    }
    SearchableSettingsGroup(search, SettingsCategory.NOW_PLAYING, header = "Lyrics") {
        val syncedLyricsTitle = stringResource(R.string.synced_lyrics)
        // Same reasoning as Animated cover art above: the lyrics source and
        // translation rows are only here while this is on.
        row(syncedLyricsTitle, "lyrics", "translation", "lrclib", "paxsenix") {
            SettingsRow(
                icon = Icons.AutoMirrored.Rounded.Notes,
                title = syncedLyricsTitle,
                subtitle = stringResource(R.string.synced_lyrics_subtitle),
                trailing = {
                    SettingsSwitch(
                        checked = syncedLyrics,
                        onCheckedChange = AppSettings::setSyncedLyrics,
                    )
                },
                onClick = { AppSettings.setSyncedLyrics(!syncedLyrics) },
            )
        }
        // Nothing to choose between while the feature is off, and the
        // sources are third-party services being reached on the user's
        // connection — which is the part worth being able to narrow.
        if (syncedLyrics) {
            val lyricsBlurTitle = stringResource(R.string.blur_unfocused_lyrics)
            row(lyricsBlurTitle, "lyrics", "blur") {
                SettingsRow(
                    icon = Icons.Rounded.BlurOn,
                    title = lyricsBlurTitle,
                    subtitle = stringResource(R.string.blur_unfocused_lyrics_subtitle),
                    trailing = {
                        SettingsSwitch(
                            checked = lyricsBlur,
                            onCheckedChange = AppSettings::setLyricsBlur,
                        )
                    },
                    onClick = { AppSettings.setLyricsBlur(!lyricsBlur) },
                )
            }
            val lyricsSourcesTitle = stringResource(R.string.lyrics_sources)
            row(lyricsSourcesTitle, "lyrics", "lrclib", "paxsenix") {
                SettingsRow(
                    icon = Icons.Rounded.Language,
                    title = lyricsSourcesTitle,
                    subtitle = remember(lyricsSources) {
                        lyricsSources
                            .sortedBy { it.ordinal }
                            .joinToString(", ") { it.label }
                    }.ifEmpty { stringResource(R.string.no_lyrics_sources_enabled) },
                    trailing = { Chevron() },
                    onClick = onLyricsSources,
                )
            }
            val translationLanguageTitle = stringResource(R.string.translation_language)
            row(translationLanguageTitle, "lyrics", "translate") {
                SettingsRow(
                    icon = Icons.Rounded.Translate,
                    title = translationLanguageTitle,
                    subtitle = if (translationLanguage.isBlank()) {
                        stringResource(R.string.translation_language_subtitle)
                    } else {
                        translationLanguageName(
                            translationLanguage,
                            rememberAppLocale() ?: Locale.getDefault(),
                        )
                    },
                    value = translationLanguage.takeIf { it.isNotBlank() }?.let {
                        translationLanguageName(it, rememberAppLocale() ?: Locale.getDefault())
                    },
                    onClick = onTranslationLanguage,
                )
            }
        }
        val nowPlayingLyricsTitle = stringResource(R.string.custom_now_playing_lyrics)
        row(nowPlayingLyricsTitle, "lyrics", "line", "clean") {
            SettingsRow(
                icon = Icons.AutoMirrored.Rounded.Notes,
                title = nowPlayingLyricsTitle,
                subtitle = stringResource(R.string.custom_now_playing_lyrics_help),
                trailing = {
                    SettingsSwitch(
                        checked = showNowPlayingLyrics,
                        onCheckedChange = AppSettings::setShowNowPlayingLyrics,
                    )
                },
                onClick = { AppSettings.setShowNowPlayingLyrics(!showNowPlayingLyrics) },
            )
        }
    }
    SearchableSettingsGroup(search, SettingsCategory.NOW_PLAYING, header = "Cover art") {
        val animatedCoverArtTitle = stringResource(R.string.animated_cover_art)
        // Carries the keywords of the rows that only appear once it is on,
        // so searching "spotify" with animated covers switched off turns up
        // the switch that brings the Spotify row back rather than nothing.
        row(animatedCoverArtTitle, "canvas", "video", "spotify", "animated", "thumbnail", "motion") {
            SettingsRow(
                icon = Icons.Rounded.Animation,
                title = animatedCoverArtTitle,
                subtitle = animatedArtwork.description,
            )
            SegmentedControl(
                options = com.music.bitchord.ui.player.AnimatedArtwork.entries.map { uiText(it.label) },
                selectedIndex = com.music.bitchord.ui.player.AnimatedArtwork.entries.indexOf(animatedArtwork),
                onSelect = { AppSettings.setAnimatedArtwork(com.music.bitchord.ui.player.AnimatedArtwork.entries[it]) },
                modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }
        // Reads as part of the Animated cover art option above it, not
        // as a separate setting. Nothing to narrow while the clip itself
        // is off. Defaults to off: a clip loops for as long as its track
        // plays, so on cellular this is not a one-time video cost but
        // that cost repeated on every loop — see AppSettings.canvasOverCellular.
        if (animatedCanvas) {
            row("Reduce Now Playing motion", "canvas", "motion") {
                SettingsRow(
                    icon = Icons.Rounded.SlowMotionVideo,
                    title = com.music.bitchord.ui.audio.audioText("Reduce Now Playing motion"),
                    trailing = { SettingsSwitch(checked = reducePlayerMotion, onCheckedChange = AppSettings::setReducePlayerMotion) },
                    onClick = { AppSettings.setReducePlayerMotion(!reducePlayerMotion) },
                )
            }
            row("Animated cover in mini player", "canvas", "mini") {
                SettingsRow(
                    icon = Icons.Rounded.VideoLabel,
                    title = com.music.bitchord.ui.audio.audioText("Animated cover in mini player"),
                    trailing = { SettingsSwitch(checked = miniPlayerMotion, onCheckedChange = AppSettings::setMiniPlayerMotion) },
                    onClick = { AppSettings.setMiniPlayerMotion(!miniPlayerMotion) },
                )
            }
            val coverCellularTitle = stringResource(R.string.animated_cover_cellular)
            row(coverCellularTitle, "canvas", "cellular") {
                SettingsRow(
                    icon = Icons.Rounded.SignalCellularAlt,
                    title = coverCellularTitle,
                    trailing = { SettingsSwitch(checked = canvasOverCellular, onCheckedChange = AppSettings::setCanvasOverCellular) },
                    onClick = { AppSettings.setCanvasOverCellular(!canvasOverCellular) },
                )
            }
            motionPrefetchRow()
            val spotifyCanvasTitle = stringResource(R.string.spotify_canvas_enabled)
            row(spotifyCanvasTitle, "spotify", "canvas") {
                SettingsRow(
                    icon = Icons.Rounded.SmartDisplay,
                    title = spotifyCanvasTitle,
                    trailing = { SettingsSwitch(checked = spotifyCanvasOn, onCheckedChange = AppSettings::setSpotifyCanvasEnabled) },
                    onClick = { AppSettings.setSpotifyCanvasEnabled(!spotifyCanvasOn) },
                )
            }
            if (spotifyCanvasOn) {
                val prioritizeTitle = stringResource(R.string.prioritize_spotify_canvas)
                row(prioritizeTitle, "spotify", "canvas", "priority") {
                SettingsRow(
                    icon = Icons.Rounded.PriorityHigh,
                    title = prioritizeTitle,
                    trailing = { SettingsSwitch(checked = prioritizeSpotify, onCheckedChange = AppSettings::setPrioritizeSpotifyCanvas) },
                    onClick = { AppSettings.setPrioritizeSpotifyCanvas(!prioritizeSpotify) },
                )
            }
            }
        }
    }
    SearchableSettingsGroup(search, SettingsCategory.NOW_PLAYING, header = "Motion & display") {
        val textGlowTitle = stringResource(R.string.custom_text_glow)
        row(textGlowTitle, "glow", "shadow", "text") {
            SettingsRow(
                icon = Icons.Rounded.AutoAwesome,
                title = textGlowTitle,
                subtitle = stringResource(R.string.custom_text_glow_help),
                trailing = {
                    SettingsSwitch(
                        checked = textGlow,
                        onCheckedChange = AppSettings::setTextGlow,
                    )
                },
                onClick = { AppSettings.setTextGlow(!textGlow) },
            )
        }
        val liveBlurTitle = stringResource(R.string.custom_live_blur)
        row(liveBlurTitle, "blur", "artwork", "player", "battery") {
            SettingsRow(
                icon = Icons.Rounded.BlurOn,
                title = liveBlurTitle,
                subtitle = stringResource(R.string.custom_live_blur_help),
                trailing = {
                    SettingsSwitch(
                        checked = liveBlur,
                        onCheckedChange = AppSettings::setLiveBlur,
                    )
                },
                onClick = { AppSettings.setLiveBlur(!liveBlur) },
            )
        }
        val transportSmoothnessTitle = stringResource(R.string.custom_transport_smoothness)
        row(transportSmoothnessTitle, "smoothness", "animation", "controls") {
            SliderRow(
                icon = Icons.Rounded.Tune,
                title = transportSmoothnessTitle,
                subtitle = stringResource(R.string.custom_transport_smoothness_help),
                value = "${(transportSmoothness * 100).roundToInt()}%",
                sliderValue = transportSmoothness,
                onSliderValue = { AppSettings.setTransportSmoothness(it) },
                valueRange = 0f..1f,
                steps = 0,
            )
        }
    }
}

@Composable
private fun SettingsGroupScope.upgradeBadgeRow() {
    val showUpgradeBadge by AppSettings.showUpgradeBadge.collectAsStateWithLifecycle()
    val upgradeBadgeTitle = stringResource(R.string.custom_upgrade_badge)
    row(upgradeBadgeTitle, "upgrade", "badge", "indicator") {
        SettingsRow(
            icon = Icons.Rounded.AutoAwesome,
            title = upgradeBadgeTitle,
            subtitle = stringResource(R.string.custom_upgrade_badge_help),
            trailing = {
                SettingsSwitch(
                    checked = showUpgradeBadge,
                    onCheckedChange = AppSettings::setShowUpgradeBadge,
                )
            },
            onClick = { AppSettings.setShowUpgradeBadge(!showUpgradeBadge) },
        )
    }
}
