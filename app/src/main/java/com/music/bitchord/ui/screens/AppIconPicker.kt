package com.music.bitchord.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.music.bitchord.words.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.settings.AppIcon

/** An app icon the way a home screen draws it: the middle 72 of the canvas's 108. */
@Composable
internal fun AppIconPicture(icon: AppIcon, shape: Shape, modifier: Modifier = Modifier, contentDescription: String? = null) {
    Box(modifier.clip(shape).background(Brush.verticalGradient(listOf(Color(icon.top), Color(icon.bottom))))) {
        Image(
            painter = painterResource(icon.mark),
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = CANVAS_TO_VISIBLE; scaleY = CANVAS_TO_VISIBLE },
        )
    }
}

/** The icons side by side; a tap puts one on the home screen. */
@Composable
internal fun AppIconPicker(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val activity = remember(context) { context.window() }
    var chosen by remember { mutableStateOf(AppIcon.current(context)) }
    Row(modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        AppIcon.entries.forEach { icon ->
            val on = icon == chosen
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .weight(1f)
                    .selectable(
                        selected = on,
                        role = Role.RadioButton,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        activity?.let {
                            AppIcon.choose(it, icon)
                            chosen = icon
                        }
                    }
                    .padding(vertical = 4.dp),
            ) {
                val accent = MaterialTheme.colorScheme.primary
                Box(
                    Modifier.border(2.5.dp, if (on) accent else Color.Transparent, RoundedCornerShape(21.dp)).padding(5.dp),
                ) {
                    val shape = RoundedCornerShape(16.dp)
                    AppIconPicture(
                        icon,
                        shape,
                        // The hairline keeps the white ones apart from a white page.
                        Modifier.size(60.dp).border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, shape),
                    )
                }
                Text(
                    text = stringResource(icon.title),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (on) FontWeight.W600 else FontWeight.W400,
                    color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
            }
        }
    }
}

private const val CANVAS_TO_VISIBLE = 1.5f

/** The window this page is drawn in, under whatever wraps its context (language, page size). */
private tailrec fun Context.window(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.window()
    else -> null
}
