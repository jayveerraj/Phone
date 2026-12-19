package com.jayveerraj.phone.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.provider.CallLog.Calls
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jayveerraj.phone.R
import com.jayveerraj.phone.data.CallEntry
import com.jayveerraj.phone.data.CallLogRepository
import com.jayveerraj.phone.data.Contact
import com.jayveerraj.phone.data.Messaging
import com.jayveerraj.phone.data.Numbers
import com.jayveerraj.phone.data.RecentGroup
import com.jayveerraj.phone.recording.Recording
import com.jayveerraj.phone.recording.forCall

@Composable
fun RecentsTab(viewModel: MainViewModel, block: (String) -> Unit, missedOnly: Boolean, onMissedOnly: (Boolean) -> Unit) {
    val context = LocalContext.current
    val recents by viewModel.recents.collectAsStateWithLifecycle()
    val byNumber by viewModel.byNumber.collectAsStateWithLifecycle()
    val spam by viewModel.spam.collectAsStateWithLifecycle()
    val sims by viewModel.sims.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val reminders by viewModel.reminders.collectAsStateWithLifecycle()
    val player = rememberRecordingPlayer()

    var expanded by rememberSaveable { mutableStateOf<Long?>(null) }
    var replyTo by remember { mutableStateOf<String?>(null) }
    var confirmBlock by remember { mutableStateOf<String?>(null) }
    /** The number and name to set a call back reminder for. */
    var remindFor by remember { mutableStateOf<Pair<String, String?>?>(null) }

    // Seeing Recents counts as having seen the missed calls, like in other phone apps.
    LifecycleResumeEffect(Unit) {
        viewModel.clearMissedCalls()
        onPauseOrDispose { }
    }

    if (!loaded) return
    if (!CallLogRepository(context).hasPermission()) {
        EmptyState(PhoneIcons.History, stringResource(R.string.recents_permission_title), stringResource(R.string.recents_permission_text))
        return
    }
    val shown = if (missedOnly) recents.filter { group -> group.entries.any { it.type == Calls.MISSED_TYPE } } else recents

    Column {
        UpcomingReminders(
            reminders = reminders,
            byNumber = byNumber,
            onCall = { reminder ->
                viewModel.cancelReminder(reminder)
                Dialer.call(context, reminder.number)
            },
            onCancel = viewModel::cancelReminder,
        )
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !missedOnly, onClick = { onMissedOnly(false) }, label = { Text(stringResource(R.string.filter_all)) })
            FilterChip(selected = missedOnly, onClick = { onMissedOnly(true) }, label = { Text(stringResource(R.string.filter_missed)) })
        }
        if (shown.isEmpty()) {
            EmptyState(PhoneIcons.History, stringResource(R.string.recents_empty_title), stringResource(R.string.recents_empty_text))
            return@Column
        }
        LazyColumn(Modifier.fillMaxWidth()) {
            items(shown, key = { it.key }) { group ->
                val number = group.latest.number
                val contact = byNumber[Numbers.key(number)]
                val recording = remember(group, recordings) {
                    group.entries.firstNotNullOfOrNull { recordings.forCall(it.number, it.date, it.durationSeconds) }
                }
                RecentRow(
                    group = group,
                    contact = contact,
                    spam = spam[Numbers.key(number)]?.let { spamText(it) },
                    simLabel = if (sims.size > 1) sims.firstOrNull { it.handle.id == group.latest.accountId }?.label else null,
                    expanded = expanded == group.key,
                    recording = recording,
                    playing = recording != null && player.playing == recording.uri,
                    onToggle = { expanded = if (expanded == group.key) null else group.key },
                    onCall = { Dialer.call(context, number) },
                    onMessage = { replyTo = number },
                    onRemind = { remindFor = number to (contact?.name ?: group.latest.cachedName) },
                    onContact = {
                        if (contact != null) Dialer.open(context, Intent(Intent.ACTION_VIEW, contact.uri))
                        else Dialer.open(context, Dialer.addContactIntent(number))
                    },
                    onBlock = { confirmBlock = number },
                    onCopy = {
                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(number, number))
                        Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
                    },
                    onDelete = { viewModel.delete(group) },
                    onPlay = { recording?.let { player.toggle(it.uri) } },
                )
            }
        }
    }

    replyTo?.let { number ->
        ReplyToNumberSheet(number, settings.quickReplies, onDismiss = { replyTo = null })
    }
    remindFor?.let { (number, name) ->
        val resources = LocalResources.current
        RemindMeDialog(
            text = stringResource(R.string.remind_me_text, name ?: Messaging.format(context, number)),
            onPick = { after ->
                remindFor = null
                val at = viewModel.remind(number, name, after)
                Toast.makeText(context, resources.getString(R.string.reminder_set, reminderTime(context, at)), Toast.LENGTH_SHORT).show()
            },
            onDismiss = { remindFor = null },
        )
    }
    confirmBlock?.let { number ->
        BlockDialog(Messaging.format(context, number), onConfirm = { confirmBlock = null; block(number) }, onDismiss = { confirmBlock = null })
    }
}

@Composable
fun BlockDialog(who: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.block_number_title)) },
        text = { Text(stringResource(R.string.block_number_text, who)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.block)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
private fun RecentRow(
    group: RecentGroup,
    contact: Contact?,
    spam: String?,
    simLabel: String?,
    expanded: Boolean,
    recording: Recording?,
    playing: Boolean,
    onToggle: () -> Unit,
    onCall: () -> Unit,
    onMessage: () -> Unit,
    onRemind: () -> Unit,
    onContact: () -> Unit,
    onBlock: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onPlay: () -> Unit,
) {
    val context = LocalContext.current
    val latest = group.latest
    val hidden = latest.number.isBlank() || latest.presentation != Calls.PRESENTATION_ALLOWED
    val name = when {
        hidden -> stringResource(R.string.unknown_caller)
        contact != null -> contact.name
        latest.cachedName != null -> latest.cachedName
        else -> Messaging.format(context, latest.number)
    }
    val missed = latest.type == Calls.MISSED_TYPE
    Column(Modifier.fillMaxWidth().clickable(onClick = onToggle)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(name = if (contact != null) contact.name else null, photo = contact?.photo)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (missed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (group.entries.size > 1) {
                        Text(" (${group.entries.size})", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    group.entries.take(3).forEach { entry ->
                        val (icon, tint) = typeIcon(entry)
                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    val parts = listOfNotNull(simLabel, relativeTime(latest.date))
                    Text(
                        parts.joinToString(" · "), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    )
                    if (recording != null) {
                        Spacer(Modifier.width(6.dp))
                        Icon(PhoneIcons.Mic, contentDescription = stringResource(R.string.recorded), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    }
                }
                spam?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!hidden) {
                IconButton(onClick = onCall) {
                    Icon(Icons.Filled.Call, contentDescription = stringResource(R.string.call), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        AnimatedVisibility(expanded) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 76.dp, end = 16.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (recording != null) {
                    Action(if (playing) PhoneIcons.Stop else Icons.Filled.PlayArrow, stringResource(if (playing) R.string.stop else R.string.play_recording), onPlay)
                }
                if (!hidden) {
                    Action(PhoneIcons.Sms, stringResource(R.string.message), onMessage)
                    Action(PhoneIcons.Alarm, stringResource(R.string.remind_me), onRemind)
                    Action(if (contact != null) Icons.Filled.Person else PhoneIcons.PersonAdd, stringResource(if (contact != null) R.string.view_contact else R.string.add_contact), onContact)
                    Action(PhoneIcons.Block, stringResource(R.string.block), onBlock)
                    Action(PhoneIcons.Copy, stringResource(R.string.copy_number), onCopy)
                }
                Action(Icons.Filled.Delete, stringResource(R.string.delete), onDelete)
            }
        }
    }
}

@Composable
private fun Action(icon: ImageVector, label: String, onClick: () -> Unit) {
    AssistChip(onClick = onClick, label = { Text(label) }, leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) })
}

@Composable
private fun typeIcon(entry: CallEntry): Pair<ImageVector, Color> {
    val colors = MaterialTheme.colorScheme
    return when (entry.type) {
        Calls.OUTGOING_TYPE -> PhoneIcons.CallMade to colors.primary
        Calls.MISSED_TYPE -> PhoneIcons.CallMissed to colors.error
        Calls.REJECTED_TYPE -> PhoneIcons.CallMissed to colors.onSurfaceVariant
        Calls.BLOCKED_TYPE -> PhoneIcons.Block to colors.error
        Calls.VOICEMAIL_TYPE -> PhoneIcons.Voicemail to colors.onSurfaceVariant
        else -> PhoneIcons.CallReceived to colors.tertiary
    }
}
