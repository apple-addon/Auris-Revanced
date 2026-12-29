package com.music.bitchord.ui.words

import androidx.compose.runtime.Composable
import com.music.bitchord.ui.AppUi
import org.jetbrains.compose.resources.StringArrayResource
import org.jetbrains.compose.resources.StringResource

/*
 * The shared screens' texts in the app's language. Their English lies in `composeResources/values`; the other languages lie
 * with the app's own, in `app/src/main/words/shared`, and come through [com.music.bitchord.ui.AppUiHost.word]. As resources
 * of this module each language made the class of every text longer (200 KB for sixteen), and a text came one frame late.
 */

private val VALUE = Regex("""%(\d+)\$[ds]""")

/** Between the lines of a list of texts. */
const val WORDS_APART = '\u0001'

@Composable
fun stringResource(resource: StringResource, vararg values: Any): String {
    val own = AppUi.wordOf(resource.key) ?: return org.jetbrains.compose.resources.stringResource(resource, *values)
    return if (values.isEmpty()) own else VALUE.replace(own) { values[it.groupValues[1].toInt() - 1].toString() }
}

@Composable
fun stringArrayResource(resource: StringArrayResource): List<String> =
    AppUi.wordOf(resource.key)?.split(WORDS_APART) ?: org.jetbrains.compose.resources.stringArrayResource(resource)
