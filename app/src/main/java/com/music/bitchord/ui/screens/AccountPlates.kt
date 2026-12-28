package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.R
import com.music.bitchord.data.apple.AddonDashboardState
import com.music.bitchord.data.apple.AppleAddonDashboard
import com.music.bitchord.data.apple.FREE_TIER
import com.music.bitchord.data.apple.FULL_TIER
import com.music.bitchord.ui.components.AppleAccountAvatar
import com.music.bitchord.ui.inOrder

@Composable
private fun daysLeftWord(days: Int): String = stringResource(if (days == 1) R.string.plan_day_left else R.string.plan_days_left)

/** The last day of the plan that runs now; one that waits behind it has a line of its own. */
@Composable
private fun runsUntil(state: AddonDashboardState): String? = when {
    state.trialWaiting -> stringResource(R.string.plan_trial_waits)
    state.nextName.isNotBlank() && state.nextStart * 1_000 > System.currentTimeMillis() -> stringResource(R.string.plan_runs_until, longDay(state.nextStart))
    state.expiry > 0 -> stringResource(R.string.plan_runs_until, longDay(state.expiry))
    else -> null
}

/** How much of the period is left, in the plan's ink. */
@Composable
private fun DaysBar(state: AddonDashboardState, days: Int, look: PlanLook, modifier: Modifier = Modifier) {
    val part = (days.toFloat() / state.planDays.coerceAtLeast(1)).coerceIn(0.02f, 1f)
    Box(modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(look.ink.copy(alpha = 0.16f))) {
        Box(Modifier.fillMaxWidth(part).height(6.dp).clip(CircleShape).background(look.ink))
    }
}

/**
 * The plan at the head of the account, once: it was told in three cards of the same grey, "Membership", "Validity" and
 * "Account", and none of them said it at a glance (2026-12-28, user).
 */
@Composable
internal fun PlanHero(state: AddonDashboardState, onPlans: () -> Unit) {
    if (!state.active) {
        PlanCardPlain {
            PlanHeading(stringResource(if (state.expiry > 0) R.string.plan_ended else R.string.plan_none))
            PlanSaying(
                when {
                    state.expiry > 0 -> stringResource(R.string.plan_ran_until, longDay(state.expiry))
                    state.plansOpen -> stringResource(R.string.plan_choose)
                    else -> stringResource(R.string.addon_see_plans_now)
                },
                modifier = Modifier.padding(top = 4.dp),
            )
            PlanButton(stringResource(R.string.plans_see), onPlans, Modifier.fillMaxWidth().padding(top = 16.dp))
        }
        return
    }
    val look = planLook(state.tier)
    val now = System.currentTimeMillis() / 1_000
    val days = state.daysNow(now)
    val waits = state.nextName.isNotBlank() && state.nextStart > now
    PlanPlate(look) {
        PlanHeading(state.plan.ifBlank { stringResource(R.string.addon_period) }.inOrder(), look.ink)
        Row(Modifier.padding(top = 10.dp)) {
            PlanFigure("$days", look.ink, 68, Modifier.alignByBaseline())
            PlanSaying(daysLeftWord(days), look.ink, Modifier.padding(start = 9.dp).alignByBaseline())
        }
        DaysBar(state, days, look, Modifier.padding(top = 10.dp))
        runsUntil(state)?.let { PlanSaying(it, look.ink, Modifier.padding(top = 12.dp)) }
        if (waits) {
            PlanSaying(stringResource(R.string.plans_next_paid, state.nextName.inOrder(), longDay(state.nextStart)), look.ink, Modifier.padding(top = 4.dp))
        }
        val renews = state.renewOpen && state.plansOpen && state.tier != FREE_TIER
        PlanButton(
            text = if (renews) state.renewText.ifBlank { stringResource(R.string.addon_renew) } else stringResource(R.string.plans_see),
            onClick = onPlans, look = look, quiet = !renews, modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
        )
        if (state.renewNote.isNotBlank()) PlanSaying(state.renewNote, look.soft, Modifier.fillMaxWidth().padding(top = 10.dp), centred = true)
    }
}

/** What keeps the music from playing, each with the one thing that helps. */
@Composable
internal fun AccountNotices(state: AddonDashboardState, onContact: () -> Unit, onApple: () -> Unit, onSignInAgain: () -> Unit) {
    if (state.stopped.isNotBlank()) Notice(null, state.stopped, stringResource(R.string.pay_write), onContact)
    if (!state.active) return
    if (state.appleEndedAt > 0L) {
        Notice(stringResource(R.string.plan_apple_ended), stringResource(R.string.apple_music_ended_text, appleEndedDay(state.appleEndedAt)), stringResource(R.string.plan_renew_with_apple), onApple)
    } else if (state.appleLinked && state.reauthRequired && state.portalUrl.isNotBlank()) {
        Notice(stringResource(R.string.plan_apple_again), stringResource(R.string.plan_apple_again_text), stringResource(R.string.plan_sign_in_again), onSignInAgain)
    }
}

@Composable
private fun Notice(title: String?, text: String, button: String, onClick: () -> Unit) = PlanCardPlain {
    if (title != null) PlanHeading(title, MaterialTheme.colorScheme.error)
    PlanSaying(text, if (title == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onBackground, Modifier.padding(top = if (title == null) 0.dp else 4.dp))
    PlanButton(button, onClick, Modifier.fillMaxWidth().padding(top = 14.dp))
}

/** The link other players take. */
@Composable
internal fun AddonLinkCard(link: String, onCopy: () -> Unit, onNew: () -> Unit) = PlanCardPlain {
    PlanHeading(stringResource(R.string.link_title))
    PlanSaying(stringResource(R.string.link_text), modifier = Modifier.padding(top = 4.dp))
    Text(
        text = AppleAddonDashboard.maskManifest(link).inOrder(),
        color = MaterialTheme.colorScheme.onBackground, fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 18.sp,
        modifier = Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.55f)).padding(horizontal = 13.dp, vertical = 11.dp),
    )
    PlanButtonPair(
        Modifier.padding(top = 12.dp),
        first = { PlanButton(stringResource(R.string.addon_copy), onCopy, it, icon = Icons.Rounded.ContentCopy) },
        second = { PlanButton(stringResource(R.string.link_make_new), onNew, it, quiet = true) },
    )
}

/** How they sign in, and the second way that can be added so that neither is the only one. */
@Composable
internal fun SignInCard(state: AddonDashboardState, onAddGoogle: () -> Unit, onAddDiscord: () -> Unit, onSignOut: () -> Unit) {
    val added = stringResource(R.string.acc_added)
    val add = stringResource(R.string.acc_add)
    PlanCardPlain {
        PlanHeading(stringResource(R.string.acc_sign_in))
        Spacer(Modifier.height(4.dp))
        val google = state.googleLinked || state.isGoogleLogin
        WayIn(R.drawable.google_logo, "Google", if (google) state.email.ifBlank { added } else add, onAddGoogle.takeIf { !google && state.linkGoogleAvailable && state.configToken.isNotBlank() })
        val discord = state.discordLinked || !state.isGoogleLogin
        WayIn(R.drawable.ic_discord, "Discord", if (discord) state.discordUsername.ifBlank { added } else add, onAddDiscord.takeIf { !discord && state.linkDiscordAvailable })
        PlanButton(stringResource(R.string.sign_out), onSignOut, Modifier.fillMaxWidth().padding(top = 12.dp), quiet = true)
    }
}

@Composable
private fun WayIn(mark: Int, name: String, value: String, onAdd: (() -> Unit)?) = Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier.fillMaxWidth().then(if (onAdd == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onAdd)).padding(vertical = 11.dp),
) {
    Icon(painterResource(mark), contentDescription = null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(20.dp))
    Spacer(Modifier.width(13.dp))
    Text(name, color = MaterialTheme.colorScheme.onBackground, fontSize = 16.sp)
    Text(
        text = value, color = if (onAdd == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary, fontSize = 15.sp,
        fontWeight = if (onAdd == null) FontWeight.Normal else FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f).padding(start = 14.dp),
    )
}

/** Who listens and on which plan, at the head of the accounts; a tap on the plan opens it. */
@Composable
internal fun AccountHero(name: String, about: String, state: AddonDashboardState?, onOpenPlan: () -> Unit) = Column(Modifier.padding(horizontal = GROUP_INSET)) {
    PlanCardPlain(shape = GroupShape) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppleAccountAvatar(size = 60.dp)
            Spacer(Modifier.width(15.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    name, color = MaterialTheme.colorScheme.onBackground, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (about.isNotBlank()) Text(about.inOrder(), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    if (state?.active == true) {
        val look = planLook(state.tier)
        val days = state.daysNow(System.currentTimeMillis() / 1_000)
        PlanPlate(look, padding = 18.dp, shape = GroupShape, onClick = onOpenPlan) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlanHeading(state.plan.ifBlank { stringResource(R.string.my_plan) }.inOrder(), look.ink, Modifier.weight(1f))
                Text("$days ${daysLeftWord(days)}", color = look.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp))
            }
            DaysBar(state, days, look, Modifier.padding(top = 12.dp))
            runsUntil(state)?.let { PlanSaying(it, look.soft, Modifier.padding(top = 10.dp)) }
        }
    } else {
        PlanCardPlain(shape = GroupShape, onClick = onOpenPlan) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    PlanHeading(stringResource(R.string.my_plan))
                    if (state != null) PlanSaying(stringResource(if (state.expiry > 0) R.string.plan_ended else R.string.plan_none))
                }
                Chevron()
            }
        }
    }
}

/** How the listener's Apple Music stands, in a word; null while nothing is known or no plan runs. */
@Composable
internal fun appleWord(state: AddonDashboardState?): String? = when {
    state == null || !state.active -> null
    state.tier == FULL_TIER -> stringResource(R.string.acc_apple_included)
    state.appleEndedAt > 0L -> stringResource(R.string.acc_apple_ended)
    state.appleLinked && state.reauthRequired -> stringResource(R.string.plan_sign_in_again)
    state.appleLinked -> stringResource(R.string.connected)
    else -> stringResource(R.string.not_connected)
}
