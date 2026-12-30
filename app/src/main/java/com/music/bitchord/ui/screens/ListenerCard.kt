package com.music.bitchord.ui.screens

import com.music.bitchord.ui.motion.titleFrom
import com.music.bitchord.ui.motion.rememberTitleWords
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.R
import com.music.bitchord.data.apple.AddonDashboardState
import com.music.bitchord.ui.components.AccountPictureLight
import com.music.bitchord.ui.components.AppleAccountAvatar
import com.music.bitchord.ui.components.FaceFlight
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.inOrder
import com.music.bitchord.words.stringResource

/** Which part of the card has its page open beside the list. */
internal enum class ListenerPart { WHO, PLAN }

/**
 * Whoever listens, at the head of Settings, as the player shows a song: the light of their own picture behind it, the picture,
 * the name, and under it the plan as a line that has run so far, with the days on its left and its end on its right. It was a
 * ticket, and before that a picture over three tiles (2026-12-30, the user: "replace that ticket design").
 *
 * The upper part opens Accounts, the lower My plan. On a phone's side the two lie beside each other ([wide]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ListenerCard(
    name: String,
    plan: AddonDashboardState?,
    /** Null on the page of the accounts itself, where the name stands with [about] under it. */
    onAccounts: (() -> Unit)?,
    onPlan: () -> Unit,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
    chosen: ListenerPart? = null,
    about: String = "",
) {
    val scheme = MaterialTheme.colorScheme
    val night = isNight()
    val look = plan?.takeIf { it.active }?.let { planLook(it.tier) }
    val words = scheme.onBackground
    val tint = when {
        look == null -> scheme.onSurfaceVariant
        night -> look.plate
        else -> look.soft
    }
    val quiet = lerp(words, tint, 0.5f).copy(alpha = 0.84f)
    val floor = if (night) Color(0xFF0D0D0F) else Color.White
    val ground = Brush.linearGradient(
        if (look == null) listOf(lerp(floor, words, if (night) 0.16f else 0.08f), lerp(floor, words, if (night) 0.09f else 0.05f))
        else listOf(lerp(floor, look.plate, if (night) 0.46f else 0.62f), lerp(floor, look.plate, if (night) 0.15f else 0.26f)),
    )

    @Composable
    fun part(which: ListenerPart, place: Modifier, onClick: (() -> Unit)?, content: @Composable () -> Unit) {
        val mark by animateColorAsState(words.copy(alpha = if (chosen == which) 0.12f else 0f), tween(180), label = "cardMark")
        Column(
            verticalArrangement = Arrangement.Center,
            modifier = place
                .drawBehind { drawRect(mark) }
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .padding(start = 16.dp, end = 12.dp, top = if (which == ListenerPart.WHO || wide) 14.dp else 7.dp, bottom = if (which == ListenerPart.WHO && !wide) 7.dp else 14.dp),
        ) { content() }
    }

    /** Where a part leads, at its end. */
    @Composable
    fun leads(to: String?) {
        // Nobody is signed in or no plan runs, and the line says its own name already.
        if (to == null) Spacer(Modifier.width(10.dp)) else {
            val at = rememberTitleWords()
            Text(to, color = quiet, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 1, modifier = Modifier.padding(start = 10.dp).titleFrom(at), onTextLayout = at.read)
        }
        Icon(BitChordIcons.ChevronRight, contentDescription = null, tint = quiet, modifier = Modifier.size(18.dp))
    }

    val accounts = stringResource(R.string.accounts)
    val myPlan = stringResource(R.string.my_plan)
    val who: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppleAccountAvatar(size = 54.dp, modifier = if (onAccounts == null) Modifier else with(FaceFlight) { Modifier.faceHead() })
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                val at = rememberTitleWords()
                Text(
                    name, color = words, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp,
                    maxLines = if (onAccounts == null) 2 else 1, overflow = TextOverflow.Ellipsis,
                    modifier = if (name == accounts && onAccounts != null) Modifier.titleFrom(at) else Modifier, onTextLayout = at.read,
                )
                if (about.isNotBlank()) Text(about.inOrder(), color = quiet, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (onAccounts != null) leads(accounts.takeIf { it != name })
        }
    }
    val runs: @Composable () -> Unit = {
        val days = if (look == null) 0 else plan.daysNow(System.currentTimeMillis() / 1_000)
        val kind = (if (look != null) plan?.plan.orEmpty() else plan?.let { stringResource(if (it.expiry > 0) R.string.plan_ended else R.string.plan_none) }.orEmpty()).ifBlank { myPlan }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val at = rememberTitleWords()
            Text(
                text = kind.inOrder(),
                color = words, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f).then(if (kind == myPlan) Modifier.titleFrom(at) else Modifier), onTextLayout = at.read,
            )
            leads(myPlan.takeIf { it != kind })
        }
        if (look != null) {
            TimeLine(plan.partLeft(days), words, Modifier.padding(top = 9.dp, bottom = 6.dp, end = 4.dp))
            FlowRow(Modifier.fillMaxWidth().padding(end = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("$days ${daysLeftWord(days)}", color = quiet, fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(end = 10.dp))
                Text(runsUntil(plan).orEmpty().trimEnd('.', '\u3002', '\u0964'), color = quiet, fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
            }
        }
    }

    Box(modifier.fillMaxWidth().clip(SHAPE).background(ground)) {
        AccountPictureLight(Modifier.matchParentSize(), strength = if (night) 0.42f else 0.26f)
        Box(Modifier.matchParentSize().border(0.5.dp, tint.copy(alpha = if (night) 0.24f else 0.28f), SHAPE))
        if (wide) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            part(ListenerPart.WHO, Modifier.weight(1f).fillMaxHeight(), onAccounts, who)
            part(ListenerPart.PLAN, Modifier.weight(1.2f).fillMaxHeight(), onPlan, runs)
        } else Column(Modifier.fillMaxWidth()) {
            part(ListenerPart.WHO, Modifier.fillMaxWidth(), onAccounts, who)
            part(ListenerPart.PLAN, Modifier.fillMaxWidth(), onPlan, runs)
        }
    }
}

/** The plan's time as the player draws a song's, full as far as there are days [left]. */
@Composable
private fun TimeLine(left: Float, ink: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().height(6.dp).clearAndSetSemantics {}) {
        val round = CornerRadius(size.height / 2)
        drawRoundRect(ink.copy(alpha = 0.22f), cornerRadius = round)
        val part = Size((size.width * left).coerceIn(size.height, size.width), size.height)
        drawRoundRect(ink.copy(alpha = 0.92f), Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - part.width else 0f, 0f), part, round)
    }
}

private val SHAPE = RoundedCornerShape(22.dp)
