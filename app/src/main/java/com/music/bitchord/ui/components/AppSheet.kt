package com.music.bitchord.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * A sheet from the lower edge. The page over it stays as it is, as nothing of ours dims one (the user's rule); the sheet
 * stands out by a paper of its own and a fine line along its edge, and what lies on it takes that paper for its ground.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val paper = if (scheme.background.luminance() < 0.5f) Color(0xFF1C1C1E) else Color(0xFFF8F8FA)
    val line = scheme.onBackground.copy(alpha = 0.16f)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = CORNER, topEnd = CORNER),
        containerColor = paper,
        scrimColor = Color.Transparent,
        dragHandle = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxWidth().height(26.dp).drawBehind {
                    val r = CORNER.toPx()
                    drawPath(
                        Path().apply {
                            moveTo(0f, size.height)
                            lineTo(0f, r)
                            arcTo(Rect(0f, 0f, 2 * r, 2 * r), 180f, 90f, false)
                            lineTo(size.width - r, 0f)
                            arcTo(Rect(size.width - 2 * r, 0f, size.width, 2 * r), 270f, 90f, false)
                            lineTo(size.width, size.height)
                        },
                        line, style = Stroke(1.dp.toPx()),
                    )
                },
            ) { Box(Modifier.size(width = 36.dp, height = 5.dp).background(scheme.onBackground.copy(alpha = 0.22f), CircleShape)) }
        },
    ) {
        val column = this
        MaterialTheme(colorScheme = remember(scheme, paper) { scheme.copy(background = paper) }) { column.content() }
    }
}

private val CORNER = 18.dp
