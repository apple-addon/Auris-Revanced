package com.music.bitchord.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.setValue
import com.music.bitchord.data.settings.BottomBarLook
import com.music.bitchord.data.settings.BottomBarTone
import androidx.compose.material.icons.rounded.Contrast
import com.music.bitchord.ui.components.AnchoredMenu
import com.music.bitchord.ui.components.MenuAnchor
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOff
import androidx.compose.material.icons.rounded.Brightness4
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.MotionPhotosOff
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.music.bitchord.words.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import androidx.compose.material.icons.rounded.Palette
import com.music.bitchord.data.settings.AccentChoice
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.AppleChrome
import com.music.bitchord.data.settings.MotionMode
import com.music.bitchord.data.settings.ThemeMode
import com.music.bitchord.ui.components.isGlassSupported
import com.music.bitchord.ui.theme.AppFonts
import kotlin.math.roundToInt

/** The Appearance category: theme, fonts and Liquid Glass. */
@Composable
internal fun AppearanceSettings(
    search: SettingsSearch,
    sheets: SettingsSheets,
    onAppLanguage: () -> Unit,
) {
    val liquidGlassHaptics by AppSettings.liquidGlassHaptics.collectAsStateWithLifecycle()
    val bottomBarLook by AppSettings.bottomBarLook.collectAsStateWithLifecycle()
    val bottomBarTone by AppSettings.bottomBarTone.collectAsStateWithLifecycle()
    val motionMode by AppSettings.motionMode.collectAsStateWithLifecycle()
    val effectiveMotionMode by AppSettings.effectiveMotionMode.collectAsStateWithLifecycle()
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val liquidGlass by AppSettings.liquidGlass.collectAsStateWithLifecycle()
    val liquidGlassIntensity by AppSettings.liquidGlassIntensity.collectAsStateWithLifecycle()
    val liquidGlassSupported = isGlassSupported()
    val softly = com.music.bitchord.ui.components.ThemeFade.change()
    val theme by AppSettings.themeMode.collectAsStateWithLifecycle()
    val accent by AppSettings.accentChoice.collectAsStateWithLifecycle()
    val appFont by AppSettings.appFont.collectAsStateWithLifecycle()
    SearchableSettingsGroup(search, SettingsCategory.APPEARANCE, header = "Theme & text") {
        val themeTitle = stringResource(R.string.theme)
        row(themeTitle, "dark mode", "light mode", "device theme", "system theme") {
            SettingsRow(icon = Icons.Rounded.Brightness4, title = themeTitle)
            SegmentedControl(
                options = ThemeMode.entries.map { it.localizedLabel() },
                selectedIndex = ThemeMode.entries.indexOf(theme),
                onSelect = { softly { AppSettings.setThemeMode(ThemeMode.entries[it]) } },
                modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }
        // Only Apple's look has an accent; the app's own is black and white.
        if (AppleChrome.active) {
            val accentTitle = stringResource(R.string.accent_colour)
            row(accentTitle, "accent", "colour", "color", "red", "blue") {
                SettingsRow(
                    icon = Icons.Rounded.Palette,
                    title = accentTitle,
                    subtitle = stringResource(R.string.accent_colour_subtitle),
                )
                SegmentedControl(
                    options = AccentChoice.entries.map {
                        stringResource(if (it == AccentChoice.RED) R.string.accent_red else R.string.accent_blue)
                    },
                    selectedIndex = AccentChoice.entries.indexOf(accent),
                    onSelect = { softly { AppSettings.setAccentChoice(AccentChoice.entries[it]) } },
                    modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
                )
            }
        }
        val fontsTitle = stringResource(R.string.custom_fonts)
        val fontValue = when (appFont) {
            AppFonts.CHOICE_SYSTEM -> stringResource(R.string.font_system)
            AppFonts.CHOICE_SERIF -> stringResource(R.string.font_serif)
            AppFonts.CHOICE_CUSTOM -> stringResource(R.string.font_custom)
            else -> stringResource(R.string.font_default)
        }
        row(fontsTitle, "typeface", "face", "font") {
            SettingsRow(
                icon = Icons.Rounded.TextFields,
                title = fontsTitle,
                value = fontValue,
                onClick = { sheets.showFontSheet = true },
            )
        }
        appLanguageRow(onAppLanguage)
        pagePaletteRow()
        catalogueCountryRow()
    }
    SearchableSettingsGroup(search, SettingsCategory.APPEARANCE, header = "Liquid glass") {
        val liquidGlassTitle = stringResource(R.string.liquid_glass)
        row(liquidGlassTitle, "glass", "blur") {
            SettingsRow(
                icon = Icons.Rounded.AutoAwesome,
                title = liquidGlassTitle,
                subtitle = stringResource(
                    if (liquidGlassSupported) {
                        R.string.liquid_glass_subtitle
                    } else {
                        R.string.liquid_glass_unavailable
                    },
                ),
                enabled = liquidGlassSupported,
                trailing = {
                    SettingsSwitch(
                        checked = liquidGlass,
                        onCheckedChange = AppSettings::setLiquidGlass,
                        enabled = liquidGlassSupported,
                    )
                },
                onClick = { AppSettings.setLiquidGlass(!liquidGlass) },
            )
        }
        // The slider below the toggle, shown only where the toggle itself
        // can be on: on a device the engine can't run on, the intensity is
        // a knob with nothing to turn.
        if (liquidGlassSupported) {
            val liquidGlassIntensityTitle = stringResource(R.string.liquid_glass_intensity)
            row(liquidGlassIntensityTitle, "glass", "intensity", "performance") {
                SliderRow(
                    icon = Icons.Rounded.Tune,
                    title = liquidGlassIntensityTitle,
                    subtitle = stringResource(R.string.liquid_glass_intensity_subtitle),
                    value = "${(liquidGlassIntensity * 100).roundToInt()}%",
                    sliderValue = liquidGlassIntensity,
                    onSliderValue = { AppSettings.setLiquidGlassIntensity(it) },
                    valueRange = AppSettings.MIN_LIQUID_GLASS_INTENSITY..
                        AppSettings.MAX_LIQUID_GLASS_INTENSITY,
                    steps = 8,
                    active = liquidGlass,
                )
            }
        }
        if (liquidGlassSupported) {
            val barTitle = stringResource(R.string.bottom_bar_look)
            val looks = BottomBarLook.entries.map { look -> look to stringResource(look.title) }
            row(
                barTitle, "glass", "classic", "old", "navigation", "mini player", "crystal", "water drop", "liquid drop", "lens",
                "selected tab",
            ) {
                MenuAnchor(
                    options = looks.map { (look, name) ->
                        AnchoredMenu.Option(name, selected = look == bottomBarLook) { AppSettings.setBottomBarLook(look) }
                    },
                ) { open ->
                    SettingsRow(
                        icon = Icons.Rounded.BlurOn,
                        title = barTitle,
                        subtitle = stringResource(R.string.bottom_bar_look_subtitle),
                        enabled = liquidGlass,
                        onClick = open,
                        trailing = {
                            Text(
                                text = stringResource(bottomBarLook.title),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                Icons.Rounded.UnfoldMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.size(20.dp),
                            )
                        },
                    )
                }
            }
        }
        // Not part of the menu above: it goes with every look in it, and with the solid bars too.
        val toneTitle = stringResource(R.string.bottom_bar_tone)
        row(toneTitle, "bottom bar", "mini player", "black", "silver", "white", "grey", "matte", "color", "navigation") {
            SettingsRow(
                icon = Icons.Rounded.Contrast,
                title = toneTitle,
                subtitle = stringResource(R.string.bottom_bar_tone_subtitle),
            )
            SegmentedControl(
                options = BottomBarTone.entries.map { stringResource(it.title) },
                selectedIndex = bottomBarTone.ordinal,
                onSelect = { AppSettings.setBottomBarTone(BottomBarTone.entries[it]) },
                modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }
        val hapticsTitle = stringResource(R.string.liquid_glass_haptics)
        row(hapticsTitle, "haptics", "glass", "vibrate") {
            SettingsRow(
                icon = Icons.Rounded.Vibration,
                title = hapticsTitle,
                subtitle = stringResource(R.string.liquid_glass_haptics_subtitle),
                trailing = {
                    SettingsSwitch(
                        checked = liquidGlassHaptics,
                        onCheckedChange = AppSettings::setLiquidGlassHaptics,
                    )
                },
                onClick = { AppSettings.setLiquidGlassHaptics(!liquidGlassHaptics) },
            )
        }
    }
    SearchableSettingsGroup(search, SettingsCategory.APPEARANCE, header = "Motion & display") {
        val animationsTitle = stringResource(R.string.animations)
        row(animationsTitle, "motion", "animation", "battery saver", "reduced motion") {
            SettingsRow(
                icon = Icons.Rounded.MotionPhotosOff,
                title = animationsTitle,
                subtitle = stringResource(
                    if (motionMode == effectiveMotionMode) {
                        R.string.motion_mode_subtitle
                    } else {
                        R.string.motion_system_override
                    },
                ),
            )
            SegmentedControl(
                options = listOf(
                    stringResource(R.string.motion_full),
                    stringResource(R.string.motion_reduced),
                    stringResource(R.string.motion_off),
                ),
                selectedIndex = MotionMode.entries.indexOf(motionMode),
                onSelect = { AppSettings.setMotionMode(MotionMode.entries[it]) },
                modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }
        val reduceDynamicBlurTitle = stringResource(R.string.reduce_dynamic_blur)
        row(reduceDynamicBlurTitle, "blur", "performance") {
            SettingsRow(
                icon = Icons.Rounded.BlurOff,
                title = reduceDynamicBlurTitle,
                subtitle = stringResource(R.string.reduce_dynamic_blur_subtitle),
                trailing = {
                    SettingsSwitch(
                        checked = reduceDynamicBlur,
                        onCheckedChange = AppSettings::setReduceDynamicBlur,
                    )
                },
                onClick = { AppSettings.setReduceDynamicBlur(!reduceDynamicBlur) },
            )
        }
    }
}

/** Whether the listener has the Appix addon: without it there is no Apple catalogue to colour. */
@Composable
private fun appleLooksReady(): Boolean {
    val member by com.music.bitchord.data.apple.AppleManifestLocator.membership.collectAsStateWithLifecycle()
    return member != com.music.bitchord.data.apple.AppleManifestLocator.Access.NONE
}

@Composable
private fun SettingsGroupScope.pagePaletteRow() {
    val looksReady = appleLooksReady()
    val applePagePalette by AppSettings.applePagePalette.collectAsStateWithLifecycle()
    val pagePaletteTitle = stringResource(R.string.provider_apple_page_palette)
    row(pagePaletteTitle, "page", "palette", "colours", "mesh", "apple", "auris") {
        SettingsRow(
            icon = Icons.Rounded.Palette,
            title = pagePaletteTitle,
            subtitle = stringResource(R.string.provider_apple_page_palette_subtitle),
            enabled = looksReady,
            trailing = {
                SettingsSwitch(
                    checked = applePagePalette && looksReady,
                    enabled = looksReady,
                    onCheckedChange = { wanted ->
                        AppSettings.setApplePagePalette(wanted)
                    },
                )
            },
            onClick = {
                if (looksReady) AppSettings.setApplePagePalette(!applePagePalette)
            },
        )
    }
}

/** Which country's Apple Music the New, Radio and Search pages show. */
@Composable
private fun SettingsGroupScope.catalogueCountryRow() {
    val looksReady = appleLooksReady()
    val catalogueStorefront by AppSettings.appleCatalogueStorefront.collectAsStateWithLifecycle()
    val storefrontTitle = stringResource(R.string.apple_catalogue_storefront)
    row(storefrontTitle, "storefront", "country", "catalogue", "region", "apple music") {
        SettingsRow(
            icon = Icons.Rounded.Language,
            title = storefrontTitle,
            subtitle = stringResource(R.string.apple_catalogue_storefront_subtitle),
            enabled = looksReady,
            value = if (catalogueStorefront.isBlank()) stringResource(R.string.crossfade_automatic)
            else com.music.bitchord.ui.components.countryName(catalogueStorefront),
            onClick = { if (looksReady) com.music.bitchord.ui.components.CatalogueCountryPicker.open = true },
        )
    }
}

/** How the player is coloured. On the page of the player since 2026-12-30: they stood under Appearance, far from its other rows. */
@Composable
internal fun SettingsGroupScope.playerColourRows() {
    val looksReady = appleLooksReady()
    val applePlayerTheme by AppSettings.applePlayerTheme.collectAsStateWithLifecycle()
    val squareCoverClipColours by AppSettings.squareCoverClipColours.collectAsStateWithLifecycle()
    val playerThemeTitle = stringResource(R.string.provider_apple_player_theme)
    row(playerThemeTitle, "player", "theme", "apple", "auris", "colours", "background") {
        SettingsRow(
            icon = Icons.Rounded.Palette,
            title = playerThemeTitle,
            subtitle = stringResource(R.string.provider_apple_player_theme_subtitle),
            enabled = looksReady,
            trailing = {
                SettingsSwitch(
                    checked = applePlayerTheme && looksReady,
                    enabled = looksReady,
                    onCheckedChange = { wanted ->
                        AppSettings.setApplePlayerTheme(wanted)
                    },
                )
            },
            onClick = {
                if (looksReady) AppSettings.setApplePlayerTheme(!applePlayerTheme)
            },
        )
    }
    // Nothing to choose while the player wears Appix's own mesh.
    val squareColoursReady = looksReady && applePlayerTheme
    val squareColoursTitle = stringResource(R.string.provider_square_cover_colours)
    row(squareColoursTitle, "player", "square", "cover", "full screen", "colours", "background", "gradient") {
        SettingsRow(
            icon = Icons.Rounded.Palette,
            title = squareColoursTitle,
            subtitle = stringResource(R.string.provider_square_cover_colours_subtitle),
            enabled = squareColoursReady,
            trailing = {
                SettingsSwitch(
                    checked = squareCoverClipColours && squareColoursReady,
                    enabled = squareColoursReady,
                    onCheckedChange = { wanted ->
                        AppSettings.setSquareCoverClipColours(wanted)
                    },
                )
            },
            onClick = {
                if (squareColoursReady) AppSettings.setSquareCoverClipColours(!squareCoverClipColours)
            },
        )
    }
}

@Composable
internal fun SettingsGroupScope.hideStatusBarRow() {
    val hideStatusBarInPlayer by AppSettings.hideStatusBarInPlayer.collectAsStateWithLifecycle()
    val hideStatusBarTitle = stringResource(R.string.hide_status_bar_in_player)
    row(hideStatusBarTitle, "status", "bar", "clock", "immersive", "fullscreen", "player") {
        SettingsRow(
            icon = Icons.Rounded.Fullscreen,
            title = hideStatusBarTitle,
            subtitle = stringResource(R.string.hide_status_bar_in_player_subtitle),
            trailing = {
                SettingsSwitch(
                    checked = hideStatusBarInPlayer,
                    onCheckedChange = AppSettings::setHideStatusBarInPlayer,
                )
            },
            onClick = { AppSettings.setHideStatusBarInPlayer(!hideStatusBarInPlayer) },
        )
    }
}

@Composable
internal fun SettingsGroupScope.motionPrefetchRow() {
    val motionPrefetchOverCellular by AppSettings.motionPrefetchOverCellular.collectAsStateWithLifecycle()
    val motionPrefetchTitle = stringResource(R.string.motion_prefetch_cellular)
    row(motionPrefetchTitle, "motion", "animated", "artwork", "canvas", "mobile data", "cellular", "prefetch") {
        SettingsRow(
            icon = Icons.Rounded.MotionPhotosOff,
            title = motionPrefetchTitle,
            subtitle = stringResource(R.string.motion_prefetch_cellular_subtitle),
            trailing = {
                SettingsSwitch(
                    checked = motionPrefetchOverCellular,
                    onCheckedChange = AppSettings::setMotionPrefetchOverCellular,
                )
            },
            onClick = { AppSettings.setMotionPrefetchOverCellular(!motionPrefetchOverCellular) },
        )
    }
}

/** The last group of the Appearance page, under Performance and Language, on the user's word. */
@Composable
internal fun AppIconSettings(search: SettingsSearch) {
    SearchableSettingsGroup(search, SettingsCategory.APPEARANCE, header = "App icon") {
        row(stringResource(R.string.app_icon), "icon", "launcher", "home screen", "logo", "picture", "black", "red", "white") {
            AppIconPicker(Modifier.padding(horizontal = 8.dp, vertical = 10.dp))
        }
    }
}

@Composable
internal fun ThemeMode.localizedLabel(): String = stringResource(
    when (this) {
        ThemeMode.SYSTEM -> R.string.system
        ThemeMode.LIGHT -> R.string.light
        ThemeMode.DARK -> R.string.dark
    },
)

private val BottomBarLook.title: Int
    get() = when (this) {
        BottomBarLook.CRYSTAL -> R.string.bottom_bar_crystal
        BottomBarLook.DROP -> R.string.bottom_bar_drop
        BottomBarLook.CLASSIC -> R.string.bottom_bar_classic
    }

private val BottomBarTone.title: Int
    get() = when (this) {
        BottomBarTone.AUTO -> R.string.crossfade_automatic
        BottomBarTone.BLACK -> R.string.bottom_bar_tone_black
        BottomBarTone.SILVER -> R.string.bottom_bar_tone_silver
    }
