package com.music.bitchord.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap

@Composable
internal actual fun rememberWindowPixelCopier(): suspend (Rect, ImageBitmap, List<Rect>) -> ImageBitmap? = { _, _, _ -> null }
