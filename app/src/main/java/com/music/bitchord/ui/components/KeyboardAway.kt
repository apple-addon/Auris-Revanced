package com.music.bitchord.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController

/**
 * [then], with the keyboard put away first. What a search result opens (the list
 * of languages, for one) came up behind the keyboard, with half of it out of reach.
 */
@Composable
internal fun keyboardAway(then: () -> Unit): () -> Unit {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    return {
        focus.clearFocus(force = true)
        keyboard?.hide()
        then()
    }
}
