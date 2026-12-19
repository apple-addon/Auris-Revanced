package com.music.bitchord.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.data.apple.AppleFace

/**
 * The one account avatar used everywhere the signed-in listener appears: the
 * top-bar profile button that opens the Settings / Accounts menu and the
 * Apple Music header at the top of Accounts. Both read the same Apple face
 * (falling back to the app login picture, then the Appix note icon), so they
 * can never disagree.
 */
@Composable
fun AppleAccountAvatar(
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    remember(context) { AppleFace.load(context) }
    val appleFace by AppleFace.face.collectAsStateWithLifecycle()
    val session by AppAuth.session.collectAsStateWithLifecycle()
    val photo = appleFace?.photoUrl?.takeIf { it.isNotBlank() }
        ?: session?.picture?.takeIf { it.isNotBlank() }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .thumbnailBorder(CircleShape),
    ) {
        Image(
            painter = painterResource(R.drawable.ic_apple_profile),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (photo != null) {
            AsyncImage(
                model = photo,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
