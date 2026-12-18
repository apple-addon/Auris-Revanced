package com.music.bitchord.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.auth.LoginProvider

/**
 * Blocks the app behind a Google or Discord account login.
 *
 * The gate wraps the whole app so no screen (and no playback UI) is drawn
 * until the website has confirmed who is signed in. Once signed in, the
 * content is shown; active subscriptions get their Apple Music addon added
 * by [AppAuth] and load Home normally, while accounts without one land on
 * the ordinary Apple addon prompt.
 */
@Composable
fun AccountGate(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val session by AppAuth.session.collectAsStateWithLifecycle()
    val pending by AppAuth.pendingLink.collectAsStateWithLifecycle()
    val busy by AppAuth.busy.collectAsStateWithLifecycle()
    val error by AppAuth.error.collectAsStateWithLifecycle()

    LaunchedEffect(pending) {
        pending?.let { AppAuth.completeLogin(context, it) }
    }

    if (session == null) {
        LoginGateScreen(
            busy = busy,
            error = error,
            onGoogle = { AppAuth.startLogin(context, LoginProvider.GOOGLE) },
            onDiscord = { AppAuth.startLogin(context, LoginProvider.DISCORD) },
        )
    } else {
        content()
    }
}

/**
 * Two large logo choices only — Google and Discord — as asked. Tapping either
 * one opens that provider's sign-in page; the rest of the screen stays quiet.
 */
@Composable
private fun LoginGateScreen(
    busy: Boolean,
    error: String?,
    onGoogle: () -> Unit,
    onDiscord: () -> Unit,
) {
    val googleDescription = stringResource(R.string.continue_with_google)
    val discordDescription = stringResource(R.string.continue_with_discord)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LogoChoice(
                    background = Color.White,
                    description = googleDescription,
                    enabled = !busy,
                    onClick = onGoogle,
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.google_logo),
                        contentDescription = null,
                        tint = Color.Unspecified,
                        modifier = Modifier.size(72.dp),
                    )
                }
                LogoChoice(
                    background = Color(0xFF5865F2),
                    description = discordDescription,
                    enabled = !busy,
                    onClick = onDiscord,
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_discord),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(78.dp),
                    )
                }
            }
            if (busy) {
                Spacer(Modifier.height(30.dp))
                CircularProgressIndicator(
                    modifier = Modifier.size(26.dp),
                    strokeWidth = 2.5.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (!error.isNullOrBlank()) {
                Spacer(Modifier.height(22.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun LogoChoice(
    background: Color,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
    logo: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(132.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(background)
            .semantics { contentDescription = description }
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        logo()
    }
}
