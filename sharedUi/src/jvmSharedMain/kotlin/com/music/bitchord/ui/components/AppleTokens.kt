package com.music.bitchord.ui.components

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The measurements Apple Music's own app is built from.
 *
 * Every value here was read out of Apple's APK rather than guessed:
 * `res/values/dimens.xml` in the decoded resources, under the names in the
 * comments. They are kept in one place because the same numbers recur across
 * the Home, New, Radio, Library and Search pages, and three screens drifting
 * apart by a dp is exactly how an app stops looking like the one it copies.
 */
object AppleTokens {
    /** `dynamic_grid_item_spacing_gutter` — the gap between grid cells. */
    val GridGutter = 10.dp

    /** `dynamic_grid_peek` — how much of the next cell shows at the edge. */
    val GridPeek = 36.dp

    /** `grid_bottom_padding` — the breathing room under a grid. */
    val GridBottomPadding = 12.dp

    /** `corner_radius_s` — artwork tiles. */
    val CornerSmall = 5.dp

    /** `corner_radius_m` — cards that hold text on top of art. */
    val CornerMedium = 7.dp

    /** `corner_radius_l` — sheets and large surfaces. */
    val CornerLarge = 10.dp

    /** `corner_radius_xl` — hero art. */
    val CornerHero = 14.dp

    /** `radio_live_tile_corner_radius` — live station tiles. */
    val LiveTileRadius = 20.dp

    /** `MusicTitle2` — the 20sp bold heading above a shelf. */
    val SectionTitleSize = 20.sp

    /** `listen_now_header_title_margin_top` — space above a section title. */
    val SectionTitleTop = 13.dp

    /**
     * Below each shelf: Apple's `editorial_grouping_swoosh_margin_bottom`
     * (16dp) plus the header's own 16dp top margin, less what
     * [SectionTitleTop] already gives. Measured on Apple Music 7.0.3: 44dp
     * from a shelf's last subtitle to the next title; ours was 14 without it.
     */
    val ShelfBottom = 30.dp

    /** The space between a section title and its shelf. */
    val SectionTitleBottom = 10.dp

    /** `Subhead` — the 15sp "See All" and card subtitle. */
    val SubheadSize = 15.sp

    /** `Body` — the 17sp feature-card subtitle and search field text. */
    val BodySize = 17.sp

    /** `Footnote` — the 13sp text over feature artwork. */
    val FootnoteSize = 13.sp

    /** `EyeBrow` — the 11sp all-caps kicker above a feature card. */
    val EyebrowSize = 11.sp

    /** `search_view_background_height` — the search field. */
    val SearchFieldHeight = 48.dp

    /** `corner_radius_l` — the search field's corner. */
    val SearchFieldRadius = 10.dp

    /** A Library category row's height, from `large_list_a_item_library`. */
    val LibraryRowHeight = 41.dp

    /** The width of a Musicify feature card: 327dp on a 393dp phone. */
    val FeatureCardWidth = 327.dp

    /** The width of a Radio "On Air Now" card. */
    val OnAirCardWidth = 316.dp

    /** The width of a Home hero card, leaving the next one peeking. */
    val HomeHeroWidth = 234.dp

    /** `corner_radius_xl`, the power swoosh card's corner. */
    val HeroCorner = 14.dp

    /** `default_showcase_aspect_ratio` — New's feature artwork. */
    const val FeatureAspect = 1.4545f

    /** A Home hero card's portrait crop. */
    const val HeroAspect = 0.75f

    /**
     * `search_landing_title_item_aspect_ratio` — the genre wall's tile.
     *
     * 1.777, i.e. 16:9, which is wider than the 1.9 the wall was drawn at.
     */
    const val SearchTileAspect = 1.777f

    /** `Headline` — the size Apple labels a tile with. */
    val TileLabelSize = 17.sp

    /** `search_filter_height` — the filter pills above results. */
    val SearchFilterHeight = 42.dp

    /** `search_filter_margin_bottom`. */
    val SearchFilterGap = 6.dp
}
