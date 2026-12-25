package com.music.bitchord.auth

import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** How far a sign-in page has loaded, 0 to 100, told by its own WebView. */
internal class PageProgress {
    val percent = mutableIntStateOf(0)
}

/** Reports a page's loading into [progress]; a page with its own needs extends it. */
internal open class ProgressChromeClient(private val progress: PageProgress) : WebChromeClient() {
    override fun onProgressChanged(view: WebView, newProgress: Int) {
        progress.percent.intValue = newProgress
    }
}

/**
 * A sign-in page with a thin line along its top while it loads. Without it the
 * page was plain black for as long as the other service took to answer.
 */
@Composable
internal fun WithLoadingLine(modifier: Modifier = Modifier, page: @Composable (PageProgress) -> Unit) {
    val progress = remember { PageProgress() }
    // Clipped: until its first page is there, a WebView paints its own colour
    // over everything, and the title with the way out was gone behind it.
    Box(modifier.fillMaxSize().clipToBounds()) {
        page(progress)
        val percent = progress.percent.intValue
        if (percent < 100) {
            LinearProgressIndicator(
                progress = { percent.coerceAtLeast(8) / 100f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.Transparent,
            )
        }
    }
}
