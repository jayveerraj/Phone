package com.jayveerraj.phone.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jayveerraj.phone.BuildConfigInfo
import com.jayveerraj.phone.R
import com.jayveerraj.phone.app
import com.jayveerraj.phone.data.AnnounceCaller
import com.jayveerraj.phone.data.RecordCalls
import com.jayveerraj.phone.data.RecordSource

@Composable
fun SettingsScreen(viewModel: MainViewModel, setup: Setup, activity: MainActivity, open: (Screen) -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val spamWall by viewModel.spamWall.collectAsStateWithLifecycle()
    val store = context.app.settings

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) } },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            SetupCard(setup, activity)

            SectionHeader(stringResource(R.string.section_incoming))
            SwitchRow(
                stringResource(R.string.always_full_screen), stringResource(R.string.always_full_screen_text),
                settings.alwaysFullScreen,
            ) { value -> store.update { it.copy(alwaysFullScreen = value) } }
            SwitchRow(
                stringResource(R.string.network_name_for_contacts), stringResource(R.string.network_name_for_contacts_text),
                settings.networkNameForContacts,
            ) { value -> store.update { it.copy(networkNameForContacts = value) } }
            var announceDialog by remember { mutableStateOf(false) }
            NavRow(stringResource(R.string.announce_caller), announceLabel(settings.announceCaller)) { announceDialog = true }
            if (announceDialog) {
                AlertDialog(
                    onDismissRequest = { announceDialog = false },
                    title = { Text(stringResource(R.string.announce_caller)) },
                    text = {
                        Column {
                            Text(
                                stringResource(R.string.announce_caller_text),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                            AnnounceCaller.entries.forEach { choice ->
                                RadioRow(announceLabel(choice), settings.announceCaller == choice) {
                                    store.update { it.copy(announceCaller = choice) }
                                    announceDialog = false
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { announceDialog = false }) { Text(stringResource(R.string.close)) } },
                )
            }
            StatusRow(stringResource(R.string.default_phone_app), setup.defaultDialer) { activity.requestDefaultDialer() }
            StatusRow(stringResource(R.string.notifications), setup.notifications) { activity.openNotificationSettings() }
            StatusRow(stringResource(R.string.full_screen_access), setup.fullScreen) { activity.openFullScreenSettings() }

            SectionHeader(stringResource(R.string.section_recording))
            SwitchRow(
                stringResource(R.string.auto_record), stringResource(R.string.auto_record_text),
                settings.autoRecord,
            ) { value ->
                if (value) {
                    activity.requestMicrophone { granted -> if (granted) store.update { it.copy(autoRecord = true) } }
                } else {
                    store.update { it.copy(autoRecord = false) }
                }
            }
            if (settings.autoRecord) {
                RadioRow(stringResource(R.string.record_incoming), settings.recordCalls == RecordCalls.INCOMING) {
                    store.update { it.copy(recordCalls = RecordCalls.INCOMING) }
                }
                RadioRow(stringResource(R.string.record_all), settings.recordCalls == RecordCalls.ALL) {
                    store.update { it.copy(recordCalls = RecordCalls.ALL) }
                }
            }
            var sourceDialog by remember { mutableStateOf(false) }
            NavRow(stringResource(R.string.record_source), sourceLabel(settings.recordSource)) { sourceDialog = true }
            NavRow(stringResource(R.string.recordings), stringResource(R.string.recordings_text)) { open(Screen.RECORDINGS) }
            Text(
                stringResource(R.string.recording_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (sourceDialog) {
                AlertDialog(
                    onDismissRequest = { sourceDialog = false },
                    title = { Text(stringResource(R.string.record_source)) },
                    text = {
                        Column {
                            RecordSource.entries.forEach { source ->
                                RadioRow(sourceLabel(source), settings.recordSource == source) {
                                    store.update { it.copy(recordSource = source) }
                                    sourceDialog = false
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { sourceDialog = false }) { Text(stringResource(R.string.close)) } },
                )
            }

            SectionHeader(stringResource(R.string.section_messages))
            NavRow(stringResource(R.string.quick_replies), pluralStringResource(R.plurals.quick_replies_count, settings.quickReplies.size, settings.quickReplies.size)) {
                open(Screen.QUICK_REPLIES)
            }

            SectionHeader(stringResource(R.string.section_blocking))
            val (spamTitle, spamText) = when {
                !spamWall.installed -> stringResource(R.string.spamwall_missing) to stringResource(R.string.spamwall_missing_text)
                !spamWall.approved -> stringResource(R.string.spamwall_connect) to stringResource(R.string.spamwall_connect_text)
                else -> stringResource(R.string.spamwall_connected) to stringResource(R.string.spamwall_connected_text)
            }
            NavRow(spamTitle, spamText) {
                when {
                    !spamWall.installed -> Dialer.open(context, Intent(Intent.ACTION_VIEW, SPAMWALL_URL.toUri()))
                    !spamWall.approved -> activity.connectSpamWall()
                    else -> context.app.spamWall.openIntent()?.let { Dialer.open(context, it) }
                }
            }
            NavRow(stringResource(R.string.blocked_numbers), stringResource(R.string.blocked_numbers_text)) { open(Screen.BLOCKED) }

            SectionHeader(stringResource(R.string.section_dialpad))
            SwitchRow(stringResource(R.string.dialpad_tones), null, settings.dialpadTones) { value ->
                store.update { it.copy(dialpadTones = value) }
            }
            NavRow(
                stringResource(R.string.speed_dial),
                if (settings.speedDial.isEmpty()) stringResource(R.string.speed_dial_none)
                else pluralStringResource(R.plurals.speed_dial_count, settings.speedDial.size, settings.speedDial.size),
            ) { open(Screen.SPEED_DIAL) }

            SectionHeader(stringResource(R.string.section_about))
            NavRow(stringResource(R.string.app_name), stringResource(R.string.version, BuildConfigInfo.versionName(context))) {
                Dialer.open(context, Intent(Intent.ACTION_VIEW, SOURCE_URL.toUri()))
            }
            Text(
                stringResource(R.string.credits),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

private const val SPAMWALL_URL = "https://github.com/jayveerraj/SpamWall"
private const val SOURCE_URL = "https://github.com/jayveerraj/Phone"

@Composable
private fun announceLabel(choice: AnnounceCaller): String = stringResource(
    when (choice) {
        AnnounceCaller.NEVER -> R.string.announce_never
        AnnounceCaller.ALWAYS -> R.string.announce_always
        AnnounceCaller.HEADPHONES -> R.string.announce_headphones
    }
)

@Composable
private fun sourceLabel(source: RecordSource): String = stringResource(
    when (source) {
        RecordSource.MIC -> R.string.source_mic
        RecordSource.VOICE_RECOGNITION -> R.string.source_voice_recognition
        RecordSource.VOICE_COMMUNICATION -> R.string.source_voice_communication
        RecordSource.CAMCORDER -> R.string.source_camcorder
    }
)

@Composable
private fun SwitchRow(title: String, text: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch, onValueChange = onChange).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            text?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Spacer(Modifier.width(16.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun RadioRow(title: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun NavRow(title: String, text: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            text?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StatusRow(title: String, ok: Boolean, onFix: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (ok) {
            Text(stringResource(R.string.status_ok), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        } else {
            Button(onClick = onFix) { Text(stringResource(R.string.fix)) }
        }
    }
}

@Composable
fun QuickRepliesScreen(back: () -> Unit) {
    val context = LocalContext.current
    val defaultReplies = stringArrayResource(R.array.default_quick_replies).toList()
    val store = context.app.settings
    val settings by store.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Int?>(null) }
    var text by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.quick_replies)) },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { text = ""; editing = -1 },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.add_reply)) },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                Text(
                    stringResource(R.string.quick_replies_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            itemsIndexed(settings.quickReplies) { index, reply ->
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(reply, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = { text = reply; editing = index }) { Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.edit)) }
                    IconButton(onClick = { store.update { s -> s.copy(quickReplies = s.quickReplies.filterIndexed { i, _ -> i != index }) } }) {
                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete))
                    }
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
            item {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = {
                        store.update { it.copy(quickReplies = defaultReplies) }
                    }) { Text(stringResource(R.string.reset_replies)) }
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }

    editing?.let { index ->
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(if (index < 0) R.string.add_reply else R.string.edit_reply)) },
            text = { OutlinedTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(enabled = text.isNotBlank(), onClick = {
                    val value = text.trim()
                    store.update { s ->
                        val list = s.quickReplies.toMutableList()
                        if (index < 0) list.add(value) else list[index] = value
                        s.copy(quickReplies = list)
                    }
                    editing = null
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}
