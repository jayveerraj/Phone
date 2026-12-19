package com.jayveerraj.phone.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jayveerraj.phone.R
import com.jayveerraj.phone.app
import com.jayveerraj.phone.data.Contact
import com.jayveerraj.phone.data.Messaging
import com.jayveerraj.phone.data.Numbers
import com.jayveerraj.phone.data.SpeedDialEntry
import com.jayveerraj.phone.data.SpeedDials

@Composable
fun SpeedDialScreen(viewModel: MainViewModel, back: () -> Unit) {
    val context = LocalContext.current
    val store = context.app.settings
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf<Int?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.speed_dial)) },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) } },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                Text(
                    stringResource(R.string.speed_dial_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            items(SpeedDials.keys.toList(), key = { it }) { key ->
                SpeedDialRow(
                    key = key,
                    entry = settings.speedDial[key],
                    onAssign = { picking = key },
                    onRemove = { store.update { it.copy(speedDial = it.speedDial - key) } },
                )
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    picking?.let { key ->
        SpeedDialPicker(
            key = key,
            viewModel = viewModel,
            onPick = { entry ->
                store.update { it.copy(speedDial = it.speedDial + (key to entry)) }
                picking = null
            },
            onDismiss = { picking = null },
        )
    }
}

@Composable
private fun SpeedDialRow(key: Int, entry: SpeedDialEntry?, onAssign: () -> Unit, onRemove: () -> Unit) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onAssign).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(key.toString(), style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            if (entry == null) {
                Text(stringResource(R.string.not_assigned), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val number = Messaging.format(context, entry.number)
                Text(entry.name ?: number, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (entry.name != null) {
                    Text(number, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
        if (entry == null) {
            TextButton(onClick = onAssign) { Text(stringResource(R.string.assign)) }
        } else {
            IconButton(onClick = onAssign) { Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.change)) }
            IconButton(onClick = onRemove) { Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.remove)) }
        }
    }
}

/**
 * Chooses who speed dial [key] calls: a contact (and which of its numbers, when it has several)
 * or a number typed into the search field.
 */
@Composable
fun SpeedDialPicker(key: Int, viewModel: MainViewModel, onPick: (SpeedDialEntry) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val contactsAllowed = remember { context.app.contacts.hasPermission() }
    var query by rememberSaveable { mutableStateOf("") }
    var chosen by remember { mutableStateOf<Contact?>(null) }
    val shown = remember(contacts, query) { contacts.filter { c -> Numbers.textMatch(query, c.name, c.numbers.map { it.number }) } }
    val typed = SpeedDials.typedNumber(query)

    fun pick(contact: Contact) {
        val only = contact.numbers.singleOrNull()
        if (only != null) onPick(SpeedDialEntry(only.number, contact.name)) else chosen = contact
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BackHandler(enabled = chosen != null) { chosen = null }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize()) {
                val contact = chosen
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                    IconButton(onClick = { if (contact != null) chosen = null else onDismiss() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                    Text(
                        if (contact != null) stringResource(R.string.choose_number) else stringResource(R.string.speed_dial_key, key),
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                if (contact != null) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(contact.name, contact.photo)
                        Spacer(Modifier.width(16.dp))
                        Text(contact.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                        items(contact.numbers, key = { it.number }) { number ->
                            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                            Column(
                                Modifier.fillMaxWidth().clickable { onPick(SpeedDialEntry(number.number, contact.name)) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                            ) {
                                Text(Messaging.format(context, number.number), style = MaterialTheme.typography.titleMedium)
                                Text(number.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text(stringResource(R.string.search_or_type_number)) },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.clear)) }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Search),
                        shape = MaterialTheme.shapes.extraLarge,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                        typed?.let { number ->
                            item(key = "typed") {
                                Row(
                                    Modifier.fillMaxWidth().clickable { onPick(SpeedDialEntry(number, null)) }.padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        Modifier.size(44.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(PhoneIcons.Dialpad, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                                    }
                                    Spacer(Modifier.width(16.dp))
                                    Text(
                                        stringResource(R.string.use_number, Messaging.format(context, number)),
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                }
                            }
                        }
                        if (!contactsAllowed) {
                            item(key = "hidden") {
                                Text(
                                    stringResource(R.string.speed_dial_contacts_hidden),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                        items(shown, key = { it.id }) { c ->
                            Row(
                                Modifier.fillMaxWidth().clickable { pick(c) }.padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Avatar(c.name, c.photo)
                                Spacer(Modifier.width(16.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(c.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    c.defaultNumber?.let {
                                        Text(
                                            listOf(it.label, it.number).filter { s -> s.isNotBlank() }.joinToString(" · "),
                                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
