package com.music.bitchord.ui.components

import androidx.compose.runtime.setValue
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.data.apple.AppleFace

/**
 * The one account avatar used everywhere the signed-in listener appears: the
 * top-bar profile button that opens the Settings / Accounts menu and the
 * Apple Music header at the top of Accounts, so they can never disagree.
 *
 * The picture of the Google or Discord account used to sign in, else Apple's
 * own, else the first letter of the name.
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
    val photo = session?.picture?.takeIf { it.isNotBlank() }
        ?: appleFace?.photoUrl?.takeIf { it.isNotBlank() }
    val letter = (appleFace?.name?.takeIf { it.isNotBlank() } ?: session?.name)
        ?.firstOrNull { it.isLetterOrDigit() }
        ?.uppercaseChar()
    // Half the circle, in the top bar's small button and the Accounts header alike.
    val letterSize = with(LocalDensity.current) { (size * 0.5f).toSp() }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            // A step off the surface, or the circle is lost on a card of the same grey.
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f))
            .thumbnailBorder(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        // The picture as it was last drawn, wherever that was: a page that opens has it in its first frame.
        val known = lastFace?.takeIf { it.first == photo }?.second
        if (known != null) {
            Image(known, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else if (letter != null) {
            Text(
                text = letter.toString(),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = letterSize, lineHeight = letterSize),
                fontWeight = FontWeight.SemiBold,
            )
        } else if (photo == null) {
            Icon(
                Icons.Rounded.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(size * 0.6f),
            )
        }
        // Over the letter, which stands in until the picture is there.
        if (photo != null) {
            AsyncImage(
                model = photo,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { done -> if (known == null) lastFace = photo to done.painter },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** The account picture that was drawn last, by its address. */
private var lastFace: Pair<String, androidx.compose.ui.graphics.painter.Painter>? by androidx.compose.runtime.mutableStateOf(null)

/**
 * The colours of the listener's own picture as a light, for what stands behind it: the picture a few points large, drawn over
 * all of [modifier]. Nothing where there is no picture.
 */
@Composable
internal fun AccountPictureLight(modifier: Modifier, strength: Float) {
    val appleFace by AppleFace.face.collectAsStateWithLifecycle()
    val session by AppAuth.session.collectAsStateWithLifecycle()
    val photo = session?.picture?.takeIf { it.isNotBlank() } ?: appleFace?.photoUrl?.takeIf { it.isNotBlank() } ?: return
    val context = LocalContext.current
    val few = remember(photo) { coil3.request.ImageRequest.Builder(context).data(photo).size(14).precision(coil3.size.Precision.EXACT).memoryCacheKey("light:$photo").build() }
    AsyncImage(
        model = few, contentDescription = null, contentScale = ContentScale.Crop, alpha = strength,
        // The light bends the edges of the few points; where the phone cannot blur, their own softness has to do.
        modifier = modifier.blur(28.dp),
    )
}
