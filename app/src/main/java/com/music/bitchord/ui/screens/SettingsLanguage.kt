package com.music.bitchord.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Language
import androidx.compose.runtime.Composable
import com.music.bitchord.words.stringResource
import com.music.bitchord.R
import com.music.bitchord.words.LANGUAGES
import com.music.bitchord.words.Words
import androidx.compose.ui.platform.LocalContext

/** The Language category. */
@Composable
internal fun LanguageSettings(
    search: SettingsSearch,
    onAppLanguage: () -> Unit,
) {
    SearchableSettingsGroup(search, SettingsCategory.LANGUAGE) {
        val appLanguageTitle = stringResource(R.string.app_language)
        row(appLanguageTitle, "locale", "translate") {
            val selectedLanguage = Words.tag(LocalContext.current)
            SettingsRow(
                icon = Icons.Rounded.Language,
                title = appLanguageTitle,
                value = LANGUAGES.first { it.tag == selectedLanguage }.name,
                onClick = onAppLanguage,
            )
        }
    }
}
