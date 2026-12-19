package com.jayveerraj.phone.ui

import android.content.ClipboardManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.telecom.PhoneAccountHandle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jayveerraj.phone.R
import com.jayveerraj.phone.app
import com.jayveerraj.phone.data.Contact
import com.jayveerraj.phone.data.KeyLongPress
import com.jayveerraj.phone.data.Messaging
import com.jayveerraj.phone.data.Numbers
import com.jayveerraj.phone.data.RememberedSims
import com.jayveerraj.phone.data.SpeedDials

private val keys = listOf(
    '1' to "", '2' to "ABC", '3' to "DEF",
    '4' to "GHI", '5' to "JKL", '6' to "MNO",
    '7' to "PQRS", '8' to "TUV", '9' to "WXYZ",
    '*' to "", '0' to "+", '#' to "",
)

private val tones = mapOf(
    '0' to ToneGenerator.TONE_DTMF_0, '1' to ToneGenerator.TONE_DTMF_1, '2' to ToneGenerator.TONE_DTMF_2,
    '3' to ToneGenerator.TONE_DTMF_3, '4' to ToneGenerator.TONE_DTMF_4, '5' to ToneGenerator.TONE_DTMF_5,
    '6' to ToneGenerator.TONE_DTMF_6, '7' to ToneGenerator.TONE_DTMF_7, '8' to ToneGenerator.TONE_DTMF_8,
    '9' to ToneGenerator.TONE_DTMF_9, '*' to ToneGenerator.TONE_DTMF_S, '#' to ToneGenerator.TONE_DTMF_P,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DialpadPanel(
    viewModel: MainViewModel,
    initial: String,
    onClose: () -> Unit,
    /** The number and the SIM to call it on, chosen or remembered; null is the default SIM. */
    onCall: (String, PhoneAccountHandle?) -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val sims by viewModel.sims.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var number by rememberSaveable(initial) { mutableStateOf(Numbers.dialable(initial)) }
    val remembered by context.app.rememberedSims.choices.collectAsStateWithLifecycle()
    // Until a chip is tapped, the dialpad uses the SIM remembered for the number it calls.
    var simPicked by remember { mutableStateOf(false) }
    var pickedSim by remember { mutableStateOf<PhoneAccountHandle?>(null) }
    // Null until the checkbox is tapped: then it shows whether the typed number has a remembered SIM.
    var rememberTapped by remember(number.isEmpty()) { mutableStateOf<Boolean?>(null) }
    fun simFor(n: String): PhoneAccountHandle? = if (simPicked) pickedSim else RememberedSims.find(remembered, n, sims)
    val sim = simFor(number)
    val canRemember = sims.size > 1 && Numbers.key(number).isNotEmpty()
    val rememberChecked = canRemember && (rememberTapped ?: (RememberedSims.find(remembered, number, sims) != null))
    val toneGenerator = remember { runCatching { ToneGenerator(AudioManager.STREAM_DTMF, 70) }.getOrNull() }
    DisposableEffect(Unit) { onDispose { toneGenerator?.release() } }
    BackHandler(onBack = onClose)

    val matches = remember(contacts, number) {
        contacts.mapNotNull { c -> Numbers.dialpadMatch(number, c.name, c.numbers.map { it.number })?.let { c to it } }
            .sortedWith(compareByDescending<Pair<Contact, Int>> { it.second }.thenBy { it.first.name })
            .take(30)
            .map { it.first }
    }

    fun press(key: Char) {
        number += key
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (settings.dialpadTones) tones[key]?.let { toneGenerator?.startTone(it, 120) }
    }

    var assignKey by rememberSaveable { mutableStateOf<Int?>(null) }
    var pickKey by rememberSaveable { mutableStateOf<Int?>(null) }

    /** Calls [n] (what's typed, or a matching contact's number), remembering the SIM when the checkbox says so. */
    fun call(n: String) {
        val account = simFor(n)
        if (canRemember) {
            when {
                rememberChecked -> context.app.rememberedSims.set(n, account)
                rememberTapped == false -> context.app.rememberedSims.set(n, null)
            }
        }
        onCall(n, account)
    }

    fun longPress(key: Char) {
        when (val action = SpeedDials.longPress(key, number, settings.speedDial)) {
            KeyLongPress.Press -> press(key)
            is KeyLongPress.Type -> number += action.text
            KeyLongPress.Voicemail -> if (Dialer.callVoicemail(context, sim)) onClose()
            is KeyLongPress.Call -> onCall(action.entry.number, simFor(action.entry.number))
            is KeyLongPress.Assign -> assignKey = action.key
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.close)) }
                Text(stringResource(R.string.dialpad), style = MaterialTheme.typography.titleLarge)
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(matches, key = { it.id }) { contact ->
                    val match = contact.numbers.firstOrNull { n -> n.number.filter { it.isDigit() }.contains(number.filter { it.isDigit() }) }
                        ?: contact.defaultNumber
                    Row(
                        Modifier.fillMaxWidth().clickable { match?.let { call(it.number) } }.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(contact.name, contact.photo, size = 40.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(contact.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            match?.let {
                                Text("${it.label} · ${it.number}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Icon(Icons.Filled.Call, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            if (number.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AssistChip(onClick = { Dialer.open(context, Dialer.addContactIntent(number)) }, label = { Text(stringResource(R.string.add_contact)) },
                        leadingIcon = { Icon(PhoneIcons.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp)) })
                    AssistChip(onClick = { Dialer.open(context, Messaging.smsIntent(number)) }, label = { Text(stringResource(R.string.message)) },
                        leadingIcon = { Icon(PhoneIcons.Sms, contentDescription = null, modifier = Modifier.size(18.dp)) })
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(48.dp))
                Text(
                    Messaging.format(context, number).ifEmpty { number },
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.StartEllipsis,
                    modifier = Modifier.weight(1f).combinedClickable(
                        onClick = {},
                        onLongClick = {
                            val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
                            val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                            Numbers.dialable(text).takeIf { it.isNotEmpty() }?.let { number = it }
                        },
                    ),
                )
                if (number.isNotEmpty()) {
                    Box(
                        Modifier.size(48.dp).combinedClickable(
                            onClick = { number = number.dropLast(1) },
                            onLongClick = { number = "" },
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(PhoneIcons.Backspace, contentDescription = stringResource(R.string.backspace))
                    }
                } else {
                    Spacer(Modifier.width(48.dp))
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                keys.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        row.forEach { (key, letters) ->
                            val digit = key.digitToIntOrNull()
                            val speedDial = digit?.let { settings.speedDial[it] }
                            val longClickLabel = when {
                                number.isNotEmpty() || digit == null -> null
                                digit == 1 -> stringResource(R.string.call_voicemail)
                                speedDial != null -> stringResource(R.string.speed_dial_call, speedDial.name ?: speedDial.number)
                                digit in SpeedDials.keys -> stringResource(R.string.speed_dial_key, digit)
                                else -> null
                            }
                            Box(
                                Modifier
                                    .size(76.dp)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
                                    .combinedClickable(
                                        onClick = { press(key) },
                                        onLongClickLabel = longClickLabel,
                                        onLongClick = if (key == '*' || key == '#') null else ({ longPress(key) }),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(key.toString(), fontSize = 30.sp, style = MaterialTheme.typography.headlineMedium)
                                    if (key == '1') {
                                        Icon(
                                            PhoneIcons.Voicemail, contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp),
                                        )
                                    } else if (letters.isNotEmpty()) {
                                        Text(letters, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                if (speedDial != null) {
                                    Box(
                                        Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp).size(5.dp)
                                            .background(MaterialTheme.colorScheme.primary, CircleShape),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (sims.size > 1) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    FilterChip(selected = sim == null, onClick = { simPicked = true; pickedSim = null }, label = { Text(stringResource(R.string.sim_default)) })
                    sims.forEach { s ->
                        FilterChip(selected = sim == s.handle, onClick = { simPicked = true; pickedSim = s.handle }, label = { Text(s.label) })
                    }
                }
                // Always there (disabled while nothing is typed), so the keys don't move on the first digit.
                Row(
                    Modifier.align(Alignment.CenterHorizontally)
                        .toggleable(value = rememberChecked, enabled = canRemember, role = Role.Checkbox, onValueChange = { rememberTapped = it })
                        .padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = rememberChecked, onCheckedChange = null, enabled = canRemember, modifier = Modifier.padding(12.dp))
                    Text(
                        stringResource(R.string.remember_sim_for_number), style = MaterialTheme.typography.bodyMedium,
                        color = if (canRemember) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                    )
                }
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(72.dp).background(AnswerGreen, CircleShape).clickable(enabled = number.isNotEmpty()) {
                        call(number)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Call, contentDescription = stringResource(R.string.call), tint = Color.White, modifier = Modifier.size(32.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    assignKey?.let { key ->
        AlertDialog(
            onDismissRequest = { assignKey = null },
            title = { Text(stringResource(R.string.speed_dial_assign_title, key)) },
            text = { Text(stringResource(R.string.speed_dial_assign_text, key)) },
            confirmButton = {
                TextButton(onClick = { assignKey = null; pickKey = key }) { Text(stringResource(R.string.assign)) }
            },
            dismissButton = { TextButton(onClick = { assignKey = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
    pickKey?.let { key ->
        SpeedDialPicker(
            key = key,
            viewModel = viewModel,
            onPick = { entry ->
                context.app.settings.update { it.copy(speedDial = it.speedDial + (key to entry)) }
                pickKey = null
            },
            onDismiss = { pickKey = null },
        )
    }
}
