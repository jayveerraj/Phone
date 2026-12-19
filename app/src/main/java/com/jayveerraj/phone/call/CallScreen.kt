package com.jayveerraj.phone.call

import android.app.KeyguardManager
import android.telecom.CallAudioState
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jayveerraj.phone.R
import com.jayveerraj.phone.app
import com.jayveerraj.phone.data.CallHistory
import com.jayveerraj.phone.data.Messaging
import com.jayveerraj.phone.data.NumberKind
import com.jayveerraj.phone.data.Numbers
import com.jayveerraj.phone.data.Sims
import com.jayveerraj.phone.recording.CallRecorder
import com.jayveerraj.phone.recording.RecorderState
import com.jayveerraj.phone.telecom.CallManager
import com.jayveerraj.phone.telecom.CallUi
import com.jayveerraj.phone.telecom.Notifications
import com.jayveerraj.phone.telecom.Participant
import com.jayveerraj.phone.telecom.PhoneState
import com.jayveerraj.phone.ui.AnswerGreen
import com.jayveerraj.phone.ui.Avatar
import com.jayveerraj.phone.ui.HangUpRed
import com.jayveerraj.phone.ui.PhoneIcons
import com.jayveerraj.phone.ui.QuickReplySheet
import com.jayveerraj.phone.ui.RemindMeDialog
import com.jayveerraj.phone.ui.spamText
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

private val Background = Brush.verticalGradient(listOf(Color(0xFF0E1A14), Color(0xFF0B0F0D), Color(0xFF050706)))

@Composable
fun CallScreen(actions: CallActions, onEnded: () -> Unit) {
    val state by CallManager.state.collectAsStateWithLifecycle()
    val recorder by CallRecorder.state.collectAsStateWithLifecycle()
    var last by remember { mutableStateOf<CallUi?>(null) }
    val primary = state.primary?.takeIf { !it.ended }
    SideEffect { if (primary != null) last = primary }

    LaunchedEffect(state.hasCalls) {
        if (!state.hasCalls) {
            delay(1_200)
            onEnded()
        }
    }

    val shown = primary ?: last
    var managing by rememberSaveable { mutableStateOf(false) }
    val conference = primary?.takeIf { it.conference && !it.ringing && !it.choosingSim }
    // Closes the participants once the call on top is no longer a conference: split, ended, swapped, call waiting.
    LaunchedEffect(conference != null) { if (conference == null) managing = false }
    Box(Modifier.fillMaxSize().background(Background).safeDrawingPadding()) {
        if (shown == null) return@Box
        val ended = primary == null
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            state.secondary?.takeIf { !ended && !it.ended }?.let { HeldCallBar(it, state) }
            if (managing && conference != null) {
                ConferencePanel(conference, onClose = { managing = false }, modifier = Modifier.weight(1f))
                Spacer(Modifier.height(16.dp))
                RoundAction(PhoneIcons.CallEnd, stringResource(R.string.conference_end_for_everyone), HangUpRed, size = 76.dp) {
                    CallManager.hangUp(conference.call)
                }
            } else {
                Spacer(Modifier.height(32.dp))
                CallerHeader(shown, ended, recorder)
                if (conference != null) ManageButton { managing = true }
                Spacer(Modifier.weight(1f))
                when {
                    ended -> Spacer(Modifier.height(120.dp))
                    shown.ringing -> IncomingControls(shown, waiting = state.calls.any { it.call != shown.call && !it.ended }, actions = actions)
                    shown.choosingSim -> SimChooser(shown)
                    else -> OngoingControls(shown, state, recorder, actions)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun CallerHeader(call: CallUi, ended: Boolean, recorder: RecorderState) {
    val context = LocalContext.current
    val settings by context.app.settings.state.collectAsStateWithLifecycle()
    val name = Notifications.displayName(context, call)
    val sims = remember { Sims.list(context) }
    val faded = Color.White.copy(alpha = 0.6f)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 24.dp)) {
        Avatar(name = if (call.caller != null) name else null, photo = call.caller?.photo, size = 112.dp)
        Spacer(Modifier.height(20.dp))
        Text(
            name, style = MaterialTheme.typography.headlineMedium, color = Color.White,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        val detail = when {
            call.conference -> call.conferenceSize.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.conference_people, it, it) }
            call.caller != null -> listOf(call.caller.label, Messaging.format(context, call.number.orEmpty())).filter { it.isNotBlank() }.joinToString(" · ")
            call.networkName != null && !call.hidden -> Messaging.format(context, call.number.orEmpty())
            else -> null
        }
        detail?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(top = 4.dp)) }
        if (call.caller != null && call.networkName != null && settings.networkNameForContacts) {
            Text(
                call.networkName, style = MaterialTheme.typography.bodySmall, color = faded,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (sims.size > 1) {
            sims.firstOrNull { it.handle == call.account }?.let { sim ->
                Text(sim.label, style = MaterialTheme.typography.labelLarge, color = faded, modifier = Modifier.padding(top = 4.dp))
            }
        }
        call.spam?.let { spam ->
            Surface(color = HangUpRed.copy(alpha = 0.18f), contentColor = Color(0xFFFFB4A9), shape = CircleShape, modifier = Modifier.padding(top = 12.dp)) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(PhoneIcons.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(spamText(spam), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        call.kind?.let { NumberKindChip(it) }
        if (call.incoming && !call.conference) {
            call.history?.let { Text(historyText(it), style = MaterialTheme.typography.bodySmall, color = faded, modifier = Modifier.padding(top = 8.dp)) }
        }
        Spacer(Modifier.height(12.dp))
        Text(statusText(call, ended), style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.85f))
        if (!ended && !call.ringing) RecordingChip(recorder)
    }
}

/** 140 and international callers get a warning colour; 1600 (regulated financial services) a calm one. */
@Composable
private fun NumberKindChip(kind: NumberKind) {
    val warning = kind !is NumberKind.FinancialService
    val text = when (kind) {
        NumberKind.Telemarketer -> stringResource(R.string.kind_telemarketer)
        NumberKind.FinancialService -> stringResource(R.string.kind_financial_service)
        is NumberKind.International -> kind.country
            ?.let { runCatching { Locale.Builder().setRegion(it).build().displayCountry }.getOrNull()?.takeIf(String::isNotBlank) }
            ?.let { stringResource(R.string.kind_international_from, it) }
            ?: stringResource(R.string.kind_international)
    }
    Surface(
        color = if (warning) Color(0x33FFB300) else Color(0x2E4CAF50),
        contentColor = if (warning) Color(0xFFFFD54F) else Color(0xFFA5D6A7),
        shape = CircleShape, modifier = Modifier.padding(top = 12.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
    }
}

@Composable
private fun historyText(history: CallHistory): String {
    if (history.count == 0) return stringResource(R.string.no_previous_calls)
    val ago = DateUtils.getRelativeTimeSpanString(history.last, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
    return pluralStringResource(R.plurals.previous_calls, history.count, history.count, ago)
}

@Composable
private fun statusText(call: CallUi, ended: Boolean): String = when {
    ended -> call.disconnectLabel ?: stringResource(R.string.status_ended)
    call.ringing -> stringResource(R.string.status_incoming)
    call.choosingSim -> stringResource(R.string.choose_sim)
    call.dialing -> stringResource(R.string.status_dialing)
    call.onHold -> stringResource(R.string.status_on_hold)
    call.active && call.connectedAt > 0 -> elapsed(call.connectedAt)
    else -> stringResource(R.string.status_ongoing)
}

@Composable
private fun elapsed(since: Long): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(since) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    return Numbers.duration((now - since) / 1000)
}

@Composable
private fun RecordingChip(recorder: RecorderState) {
    when (recorder) {
        is RecorderState.Recording -> {
            val pulse = rememberInfiniteTransition(label = "rec")
            val alpha by pulse.animateFloat(1f, 0.3f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "rec-alpha")
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).alpha(alpha).background(HangUpRed, CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.recording_since, elapsed(recorder.startedAt)),
                        style = MaterialTheme.typography.labelLarge, color = Color.White,
                    )
                }
                if (recorder.silenced) {
                    Text(
                        stringResource(R.string.recording_silenced),
                        style = MaterialTheme.typography.bodySmall, color = Color(0xFFFFD27A),
                        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp, start = 24.dp, end = 24.dp),
                    )
                }
            }
        }
        is RecorderState.Failed -> Text(
            stringResource(
                when (recorder.reason) {
                    RecorderState.Reason.PERMISSION -> R.string.recording_failed_permission
                    RecorderState.Reason.BACKGROUND -> R.string.recording_failed_background
                    RecorderState.Reason.ERROR -> R.string.recording_failed
                }
            ),
            style = MaterialTheme.typography.bodySmall, color = Color(0xFFFFD27A),
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp, start = 24.dp, end = 24.dp),
        )
        RecorderState.Idle -> Unit
    }
}

@Composable
private fun HeldCallBar(call: CallUi, state: PhoneState) {
    val context = LocalContext.current
    Surface(
        color = Color.White.copy(alpha = 0.08f), contentColor = Color.White, shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clickable { CallManager.swap() },
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(PhoneIcons.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(Notifications.displayName(context, call), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(if (call.onHold) R.string.status_on_hold else R.string.status_ongoing),
                    style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f),
                )
            }
            if (call.onHold && state.primary?.ringing != true) {
                Text(stringResource(R.string.swap), style = MaterialTheme.typography.labelLarge, color = AnswerGreen)
            }
        }
    }
}

@Composable
private fun ManageButton(onClick: () -> Unit) {
    Surface(
        onClick = onClick, color = Color.White.copy(alpha = 0.12f), contentColor = Color.White, shape = CircleShape,
        modifier = Modifier.padding(top = 16.dp),
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(PhoneIcons.Group, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.manage_conference), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * The people in a conference, updated as they join and leave, each with *Private* and *End* where
 * the network allows them. Part of the call screen itself, not a dialog, so it works over the lock screen.
 */
@Composable
private fun ConferencePanel(call: CallUi, onClose: () -> Unit, modifier: Modifier = Modifier) {
    BackHandler(onBack = onClose)
    val faded = Color.White.copy(alpha = 0.7f)
    Column(modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = Color.White)
            }
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(stringResource(R.string.conference_call), style = MaterialTheme.typography.titleLarge, color = Color.White)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val dot = when {
                        call.onHold -> Color(0xFFFFD27A)
                        call.active -> AnswerGreen
                        else -> faded
                    }
                    Box(Modifier.size(8.dp).background(dot, CircleShape))
                    Spacer(Modifier.width(6.dp))
                    Text(conferenceStatus(call), style = MaterialTheme.typography.bodyMedium, color = faded)
                }
            }
        }
        if (call.participants.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.conference_participants_unavailable),
                    style = MaterialTheme.typography.bodyLarge, color = faded, textAlign = TextAlign.Center,
                )
            }
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                call.participants.forEach { ParticipantRow(it, onPrivate = onClose) }
            }
        }
    }
}

@Composable
private fun conferenceStatus(call: CallUi): String = when {
    call.onHold -> stringResource(R.string.status_on_hold)
    call.active && call.connectedAt > 0 -> stringResource(R.string.status_active_since, elapsed(call.connectedAt))
    call.active -> stringResource(R.string.status_active)
    else -> statusText(call, ended = false)
}

@Composable
private fun ParticipantRow(participant: Participant, onPrivate: () -> Unit) {
    val context = LocalContext.current
    val number = if (participant.hidden) null else Messaging.format(context, participant.number.orEmpty())
    val name = participant.caller?.name ?: participant.networkName ?: number ?: stringResource(R.string.unknown_caller)
    val detail = when {
        participant.leaving -> stringResource(R.string.status_leaving)
        participant.caller != null || participant.networkName != null -> number
        else -> null
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(name = if (participant.caller != null) name else null, photo = participant.caller?.photo)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            detail?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (participant.canSplit) {
            Spacer(Modifier.width(8.dp))
            PillButton(stringResource(R.string.conference_private), stringResource(R.string.conference_private_with, name), Color.White.copy(alpha = 0.14f)) {
                onPrivate()
                CallManager.splitFromConference(participant.call)
            }
        }
        if (participant.canDisconnect) {
            Spacer(Modifier.width(8.dp))
            PillButton(stringResource(R.string.conference_end), stringResource(R.string.conference_end_with, name), HangUpRed) {
                CallManager.disconnectFromConference(participant.call)
            }
        }
    }
}

@Composable
private fun PillButton(label: String, description: String, color: Color, onClick: () -> Unit) {
    Surface(onClick = onClick, color = color, contentColor = Color.White, shape = CircleShape) {
        Text(
            label, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.clearAndSetSemantics { contentDescription = description }.padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun IncomingControls(call: CallUi, waiting: Boolean, actions: CallActions) {
    val context = LocalContext.current
    val keyguard = remember { context.getSystemService(KeyguardManager::class.java) }
    var showReplies by rememberSaveable { mutableStateOf(false) }
    var confirmBlock by rememberSaveable { mutableStateOf(false) }
    var showRemind by rememberSaveable { mutableStateOf(false) }
    val replies by context.app.settings.state.collectAsStateWithLifecycle()

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
            if (!call.hidden) SmallAction(PhoneIcons.Sms, stringResource(R.string.message)) { showReplies = true }
            if (!call.hidden) SmallAction(PhoneIcons.Alarm, stringResource(R.string.remind_me)) { showRemind = true }
            SmallAction(PhoneIcons.Silence, stringResource(R.string.silence)) { actions.silence() }
            if (!call.hidden) SmallAction(PhoneIcons.Block, stringResource(R.string.block)) { confirmBlock = true }
        }
        Spacer(Modifier.height(32.dp))
        when {
            waiting -> Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                RoundAction(PhoneIcons.CallEnd, stringResource(R.string.decline), HangUpRed) { CallManager.decline(call.call) }
                RoundAction(PhoneIcons.Pause, stringResource(R.string.hold_and_answer), AnswerGreen) { CallManager.answer(call.call) }
                RoundAction(PhoneIcons.Swap, stringResource(R.string.end_and_answer), AnswerGreen) { CallManager.endAndAnswer(call.call) }
            }
            // Like an iPhone: a slider while locked (no answering from a pocket), buttons otherwise.
            keyguard.isKeyguardLocked -> {
                SlideToAnswer(onAnswer = { CallManager.answer(call.call) }, onDecline = { CallManager.decline(call.call) })
                Spacer(Modifier.height(20.dp))
                TextButton(onClick = { CallManager.decline(call.call) }) {
                    Text(stringResource(R.string.decline), color = Color.White.copy(alpha = 0.8f))
                }
            }
            else -> Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                RoundAction(PhoneIcons.CallEnd, stringResource(R.string.decline), HangUpRed) { CallManager.decline(call.call) }
                RoundAction(Icons.Filled.Call, stringResource(R.string.answer), AnswerGreen, pulse = true) {
                    CallManager.answer(call.call)
                }
            }
        }
    }

    if (showReplies) {
        QuickReplySheet(
            replies = replies.quickReplies,
            whatsApp = actions.hasWhatsApp(),
            onSms = { showReplies = false; actions.replySms(call, it) },
            onWhatsApp = { showReplies = false; actions.replyWhatsApp(call, it) },
            onDismiss = { showReplies = false },
        )
    }
    if (showRemind) {
        RemindMeDialog(
            text = stringResource(R.string.remind_me_call_text, Notifications.displayName(context, call)),
            onPick = { after -> showRemind = false; actions.remind(call, after) },
            onDismiss = { showRemind = false },
        )
    }
    if (confirmBlock) {
        AlertDialog(
            onDismissRequest = { confirmBlock = false },
            title = { Text(stringResource(R.string.block_caller_title)) },
            text = { Text(stringResource(R.string.block_caller_text, Notifications.displayName(context, call))) },
            confirmButton = {
                TextButton(onClick = { confirmBlock = false; actions.block(call) }) { Text(stringResource(R.string.block)) }
            },
            dismissButton = { TextButton(onClick = { confirmBlock = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

/** Drag the green handle to the end to answer. */
@Composable
private fun SlideToAnswer(onAnswer: () -> Unit, onDecline: () -> Unit) {
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    val answerLabel = stringResource(R.string.answer)
    val declineLabel = stringResource(R.string.decline)
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(76.dp)
            .background(Color.White.copy(alpha = 0.12f), CircleShape)
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(answerLabel) { onAnswer(); true },
                    CustomAccessibilityAction(declineLabel) { onDecline(); true },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val density = LocalDensity.current
        val thumb = 64.dp
        val max = with(density) { (maxWidth - thumb - 12.dp).toPx() }
        Text(
            stringResource(R.string.slide_to_answer),
            color = Color.White.copy(alpha = (1f - offset.value / max).coerceIn(0f, 1f) * 0.85f),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(start = thumb),
        )
        Box(
            Modifier
                .padding(6.dp)
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .size(thumb)
                .background(AnswerGreen, CircleShape)
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta -> scope.launch { offset.snapTo((offset.value + delta).coerceIn(0f, max)) } },
                    onDragStopped = {
                        if (offset.value > max * 0.8f) {
                            offset.animateTo(max)
                            onAnswer()
                        } else {
                            offset.animateTo(0f)
                        }
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Call, contentDescription = null, tint = Color.White)
        }
    }
}

@Composable
private fun OngoingControls(call: CallUi, state: PhoneState, recorder: RecorderState, actions: CallActions) {
    var keypad by rememberSaveable { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        AnimatedContent(keypad, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "keypad") { showKeypad ->
            if (showKeypad) {
                InCallKeypad(onDigit = { CallManager.playDtmf(call.call, it) }, onHide = { keypad = false })
            } else {
                ControlGrid(call, state, recorder, actions, onKeypad = { keypad = true })
            }
        }
        Spacer(Modifier.height(28.dp))
        RoundAction(PhoneIcons.CallEnd, stringResource(R.string.end_call), HangUpRed, size = 76.dp) { CallManager.hangUp(call.call) }
    }
}

@Composable
private fun ControlGrid(call: CallUi, state: PhoneState, recorder: RecorderState, actions: CallActions, onKeypad: () -> Unit) {
    val two = state.secondary?.takeIf { !it.ended } != null
    val recording = recorder is RecorderState.Recording
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
            ToggleAction(
                if (state.muted) PhoneIcons.MicOff else PhoneIcons.Mic, stringResource(R.string.mute), state.muted,
            ) { CallManager.setMuted(!state.muted) }
            ToggleAction(PhoneIcons.Dialpad, stringResource(R.string.keypad), false, onClick = onKeypad)
            AudioRouteAction(state)
        }
        Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
            if (two) {
                ToggleAction(PhoneIcons.Swap, stringResource(R.string.swap), false) { CallManager.swap() }
                ToggleAction(PhoneIcons.Merge, stringResource(R.string.merge), false, enabled = call.canMergeConference) { CallManager.merge(call.call) }
            } else {
                ToggleAction(PhoneIcons.Pause, stringResource(R.string.hold), call.onHold, enabled = call.canHold || call.onHold) {
                    CallManager.toggleHold(call.call)
                }
                ToggleAction(PhoneIcons.PersonAdd, stringResource(R.string.add_call), false, enabled = call.active) { actions.addCall() }
            }
            ToggleAction(
                if (recording) PhoneIcons.Stop else PhoneIcons.Record,
                stringResource(if (recording) R.string.stop_recording else R.string.record),
                recording, activeColor = HangUpRed, enabled = call.active || recording,
            ) { actions.toggleRecording(call) }
        }
    }
}

@Composable
private fun AudioRouteAction(state: PhoneState) {
    val mask = state.audio?.supportedRouteMask ?: (CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER)
    val hasExternal = mask and (CallAudioState.ROUTE_BLUETOOTH or CallAudioState.ROUTE_WIRED_HEADSET) != 0
    var menu by remember { mutableStateOf(false) }
    val route = state.route
    val icon = when (route) {
        CallAudioState.ROUTE_BLUETOOTH -> PhoneIcons.Bluetooth
        CallAudioState.ROUTE_WIRED_HEADSET -> PhoneIcons.Headset
        else -> PhoneIcons.Speaker
    }
    Box {
        ToggleAction(icon, stringResource(if (hasExternal) R.string.audio else R.string.speaker), route == CallAudioState.ROUTE_SPEAKER || (hasExternal && route != CallAudioState.ROUTE_EARPIECE)) {
            if (hasExternal) {
                menu = true
            } else {
                CallManager.setRoute(if (route == CallAudioState.ROUTE_SPEAKER) CallAudioState.ROUTE_WIRED_OR_EARPIECE else CallAudioState.ROUTE_SPEAKER)
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            listOf(
                Triple(CallAudioState.ROUTE_EARPIECE, R.string.route_phone, PhoneIcons.Earpiece),
                Triple(CallAudioState.ROUTE_WIRED_HEADSET, R.string.route_headset, PhoneIcons.Headset),
                Triple(CallAudioState.ROUTE_SPEAKER, R.string.speaker, PhoneIcons.Speaker),
                Triple(CallAudioState.ROUTE_BLUETOOTH, R.string.route_bluetooth, PhoneIcons.Bluetooth),
            ).filter { mask and it.first != 0 }.forEach { (value, label, routeIcon) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    leadingIcon = { Icon(routeIcon, contentDescription = null) },
                    trailingIcon = { if (route == value) Icon(Icons.Filled.Check, contentDescription = null) },
                    onClick = { menu = false; CallManager.setRoute(value) },
                )
            }
        }
    }
}

@Composable
private fun InCallKeypad(onDigit: (Char) -> Unit, onHide: () -> Unit) {
    var typed by rememberSaveable { mutableStateOf("") }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            typed.ifEmpty { " " }, style = MaterialTheme.typography.headlineSmall, color = Color.White,
            maxLines = 1, overflow = TextOverflow.StartEllipsis, modifier = Modifier.padding(bottom = 12.dp),
        )
        listOf("123", "456", "789", "*0#").forEach { row ->
            Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                row.forEach { key ->
                    Box(
                        Modifier.size(68.dp).background(Color.White.copy(alpha = 0.1f), CircleShape).clickable {
                            typed += key
                            onDigit(key)
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(key.toString(), style = MaterialTheme.typography.headlineSmall, color = Color.White)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        TextButton(onClick = onHide) { Text(stringResource(R.string.hide_keypad), color = Color.White) }
    }
}

@Composable
private fun SimChooser(call: CallUi) {
    val context = LocalContext.current
    val sims = remember { Sims.list(context) }
    val offered = remember(call) { CallManager.availableAccounts(call.call) }
    val choices = sims.filter { offered.isEmpty() || it.handle in offered }
    val number = call.number.takeIf { !call.hidden && Numbers.key(it).isNotEmpty() }
    var rememberSim by rememberSaveable { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        choices.forEach { sim ->
            Surface(
                color = Color.White.copy(alpha = 0.1f), contentColor = Color.White, shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).clickable {
                    if (rememberSim && number != null) context.app.rememberedSims.set(number, sim.handle)
                    // Not Android's "remember": that would make this SIM the default for every call.
                    CallManager.selectAccount(call.call, sim.handle, false)
                },
            ) {
                Text(sim.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(20.dp))
            }
        }
        if (number != null) {
            Row(
                Modifier.toggleable(value = rememberSim, role = Role.Checkbox, onValueChange = { rememberSim = it }).padding(end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = rememberSim, onCheckedChange = null, modifier = Modifier.padding(12.dp),
                    colors = CheckboxDefaults.colors(checkedColor = Color.White, uncheckedColor = Color.White.copy(alpha = 0.7f), checkmarkColor = Color.Black),
                )
                Text(stringResource(R.string.remember_sim_for_number), style = MaterialTheme.typography.bodyLarge, color = Color.White)
            }
        }
        Spacer(Modifier.height(20.dp))
        RoundAction(PhoneIcons.CallEnd, stringResource(R.string.cancel_call), HangUpRed) { CallManager.hangUp(call.call) }
    }
}

@Composable
private fun SmallAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick).padding(8.dp)) {
        Box(Modifier.size(52.dp).background(Color.White.copy(alpha = 0.12f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Color.White)
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun RoundAction(
    icon: ImageVector,
    label: String,
    color: Color,
    size: androidx.compose.ui.unit.Dp = 72.dp,
    pulse: Boolean = false,
    onClick: () -> Unit,
) {
    val scale = if (pulse) {
        val transition = rememberInfiniteTransition(label = "pulse")
        transition.animateFloat(1f, 1.08f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse-scale").value
    } else {
        1f
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(size * scale)
                .background(color, CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(32.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun ToggleAction(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeColor: Color = Color.White,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val container = if (active) activeColor else Color.White.copy(alpha = 0.12f)
    val content = if (active && activeColor == Color.White) Color.Black else Color.White
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(88.dp).alpha(if (enabled) 1f else 0.38f),
    ) {
        Box(
            Modifier.size(64.dp).background(container, CircleShape).clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = content)
        }
        Text(
            label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f),
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
        )
    }
}
