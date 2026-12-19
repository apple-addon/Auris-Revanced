package com.music.bitchord.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap

/**
 * Lays a recorded image over a copy of what the screen shows inside [Rect]
 * (window pixels), stretched to the recording's size, so video surfaces the
 * recording cannot see fill its holes. Only the given holes (window
 * pixels) are taken from the screen; everything else stays the recording. Null where the platform has no such
 * copy or it failed.
 */
@Composable
internal expect fun rememberWindowPixelCopier(): suspend (Rect, ImageBitmap, List<Rect>) -> ImageBitmap?
