package com.music.bitchord.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.apple.AppleManifestLocator
import com.music.bitchord.data.settings.AppSettings
import kotlinx.coroutines.launch

/**
 * The provider combinations in a sheet, with the restart that applies a
 * change — the account sheet's "Music catalogue". The same four, applied the
 * same way, as Settings > Providers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeProviderPicker(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val axes by AppSettings.providerAxes.collectAsStateWithLifecycle()
    val current = com.music.bitchord.data.settings.ProviderCombination.of(axes)
    // The Apple combinations are offered only when an Apple Music manifest
    // is installed: Apple's catalogue is read through it. Known before the
    // sheet opens, so it slides up in its final state.
    val appleAccess by AppleManifestLocator.access.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    // Opens all the way: half open hid two of the four choices (2026-12-15, user).
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        ProviderCombinationSheet(
            selected = current,
            appleAvailable = appleAccess != AppleManifestLocator.Access.NONE,
            onSelect = { combination ->
                if (combination == current) {
                    onDismiss()
                } else {
                    // Written before the restart so the new process reads it;
                    // Home, the tabs, Library and Search are built from it at
                    // start. Stays open if the server refuses: the row then
                    // says what is missing.
                    scope.launch {
                        applyProviderCombination(context, combination)
                        if (AppSettings.providerCombination == combination) onDismiss()
                    }
                }
            },
        )
    }
}
