package com.music.bitchord.data.settings

import com.music.bitchord.ui.player.AnimatedArtwork

/**
 * The three ready-made combinations of the app's heavy visual settings, picked
 * for the phone on first start and offered again in Settings › Performance.
 * Each setting stays individually changeable afterwards.
 */
enum class PerformanceTier {
    /**
     * 60 Hz screens or modest hardware: smoothness first. Motion covers, glass,
     * live blur and glow off, and decorative motion (loops, ambient movement)
     * reduced; page transitions stay.
     */
    LIGHT,
    /** 90 Hz: glass on its cheaper path, motion covers where Apple moves them. */
    BALANCED,
    /** 120 Hz and up on capable hardware: everything on, at the screen's top rate. */
    FULL,
    ;

    /** The visual settings this tier sets. */
    data class Combination(
        val animatedArtwork: AnimatedArtwork,
        val liquidGlass: Boolean,
        val glassPerformance: Boolean,
        val reduceDynamicBlur: Boolean,
        val liveBlur: Boolean,
        val lyricsBlur: Boolean,
        val textGlow: Boolean,
        val highRefresh: Boolean,
        val motion: MotionMode,
    )

    val combination: Combination
        get() = when (this) {
            LIGHT -> Combination(
                animatedArtwork = AnimatedArtwork.OFF,
                liquidGlass = false,
                glassPerformance = true,
                reduceDynamicBlur = true,
                liveBlur = false,
                lyricsBlur = false,
                textGlow = false,
                highRefresh = false,
                motion = MotionMode.REDUCED,
            )
            BALANCED -> Combination(
                animatedArtwork = AnimatedArtwork.APPLE,
                liquidGlass = true,
                glassPerformance = true,
                reduceDynamicBlur = false,
                liveBlur = false,
                lyricsBlur = true,
                textGlow = false, // off in every tier (user, 2026-12-13)
                highRefresh = true,
                motion = MotionMode.FULL,
            )
            FULL -> Combination(
                animatedArtwork = AnimatedArtwork.ALL,
                liquidGlass = true,
                glassPerformance = false,
                reduceDynamicBlur = false,
                liveBlur = true,
                lyricsBlur = true,
                textGlow = false, // off in every tier (user, 2026-12-13)
                highRefresh = true,
                motion = MotionMode.FULL,
            )
        }

    companion object {
        /**
         * The tier for a screen whose fastest mode is [maxRefreshRate], capped by
         * the hardware behind it: a fast screen on a phone with little memory
         * and no media performance class gets one tier less, so it keeps its
         * frame rate rather than paying for effects it cannot draw in time.
         */
        fun recommended(
            maxRefreshRate: Int,
            totalRamBytes: Long,
            lowRamDevice: Boolean,
            mediaPerformanceClass: Int,
            /** The fastest core's top clock in kHz, 0 when unknown. */
            maxCpuKhz: Int = 0,
        ): PerformanceTier {
            val byScreen = when {
                maxRefreshRate >= 110 -> FULL
                maxRefreshRate >= 85 -> BALANCED
                else -> LIGHT
            }
            val gib = totalRamBytes / (1024.0 * 1024 * 1024)
            // Each limit on its own; the lowest wins. (Checked in one `when`,
            // the memory rule answered first and a budget CPU was never looked at.)
            val byMemory = when {
                lowRamDevice || (totalRamBytes in 1 until (3.5 * GIB).toLong()) -> LIGHT
                gib < 5.5 && mediaPerformanceClass < 31 && totalRamBytes > 0 -> BALANCED
                else -> FULL
            }
            // The clock separates a budget chip behind a fast screen (a
            // Snapdragon 680 at 2.4 GHz drives a 90 Hz panel it cannot fill
            // with glass and video) from a flagship. A phone Android itself
            // rates as high-performance media hardware is trusted.
            val byCpu = when {
                mediaPerformanceClass >= 33 -> FULL
                maxCpuKhz in 1 until 2_600_000 -> LIGHT
                maxCpuKhz in 1 until 3_000_000 -> BALANCED
                else -> FULL
            }
            val byHardware = minOf(byMemory, byCpu)
            return if (byScreen.ordinal <= byHardware.ordinal) byScreen else byHardware
        }

        private const val GIB = 1024.0 * 1024 * 1024
    }
}
