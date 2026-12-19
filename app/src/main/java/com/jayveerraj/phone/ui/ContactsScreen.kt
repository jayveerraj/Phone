package com.jayveerraj.phone.ui

import android.content.Intent
import android.provider.ContactsContract
import android.telecom.PhoneAccountHandle
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jayveerraj.phone.R
import com.jayveerraj.phone.app
import com.jayveerraj.phone.data.Contact
import com.jayveerraj.phone.data.Messaging
import com.jayveerraj.phone.data.Numbers
import com.jayveerraj.phone.data.RememberedSims
import com.jayveerraj.phone.data.Sim
import com.jayveerraj.phone.data.Sims

@Composable
fun ContactsTab(viewModel: MainViewModel, block: (String) -> Unit) {
    val context = LocalContext.current
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<Contact?>(null) }

    if (!loaded) return
    if (!context.app.contacts.hasPermission()) {
        EmptyState(PhoneIcons.Contacts, stringResource(R.string.contacts_permission_title), stringResource(R.string.contacts_permission_text))
        return
    }
    val shown = remember(contacts, query) { contacts.filter { c -> Numbers.textMatch(query, c.name, c.numbers.map { it.number }) } }

    Column {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(R.string.search_contacts)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.clear)) }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        LazyColumn(Modifier.fillMaxWidth()) {
            if (query.isBlank()) {
                item(key = "new") {
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            Dialer.open(context, Intent(ContactsContract.Intents.Insert.ACTION).setType(ContactsContract.RawContacts.CONTENT_TYPE))
                        }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalIconButton(onClick = {
                            Dialer.open(context, Intent(ContactsContract.Intents.Insert.ACTION).setType(ContactsContract.RawContacts.CONTENT_TYPE))
                        }) { Icon(PhoneIcons.PersonAdd, contentDescription = null) }
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.new_contact), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            if (shown.isEmpty()) {
                item(key = "empty") {
                    EmptyState(PhoneIcons.Contacts, stringResource(R.string.contacts_empty_title), stringResource(R.string.contacts_empty_text))
                }
            }
            var lastLetter: Char? = null
            shown.forEach { contact ->
                val letter = contact.name.firstOrNull()?.uppercaseChar()?.takeIf { it.isLetter() } ?: '#'
                if (query.isBlank() && letter != lastLetter) {
                    lastLetter = letter
                    item(key = "h-$letter-${contact.id}") { SectionHeader(letter.toString()) }
                }
                item(key = contact.id) {
                    ContactRow(contact, onClick = { selected = contact }, onCall = { contact.defaultNumber?.let { Dialer.call(context, it.number) } })
                }
            }
        }
    }

    selected?.let { contact -> ContactSheet(contact, block, onDismiss = { selected = null }) }
}

@Composable
private fun ContactRow(contact: Contact, onClick: () -> Unit, onCall: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(contact.name, contact.photo)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(contact.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            contact.defaultNumber?.let {
                Text(
                    listOf(it.label, it.number).filter { s -> s.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                )
            }
        }
        IconButton(onClick = onCall) {
            Icon(Icons.Filled.Call, contentDescription = stringResource(R.string.call), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FavoritesTab(viewModel: MainViewModel, block: (String) -> Unit) {
    val context = LocalContext.current
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<Contact?>(null) }
    val favorites = remember(contacts) { contacts.filter { it.starred } }

    if (!loaded) return
    if (favorites.isEmpty()) {
        EmptyState(Icons.Filled.Star, stringResource(R.string.favorites_empty_title), stringResource(R.string.favorites_empty_text))
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(favorites, key = { it.id }) { contact ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.combinedClickable(
                    onClick = { contact.defaultNumber?.let { Dialer.call(context, it.number) } },
                    onLongClick = { selected = contact },
                ).padding(8.dp),
            ) {
                Avatar(contact.name, contact.photo, size = 76.dp)
                Spacer(Modifier.height(8.dp))
                Text(
                    contact.name, style = MaterialTheme.typography.titleSmall, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                )
            }
        }
    }
    selected?.let { contact -> ContactSheet(contact, block, onDismiss = { selected = null }) }
}

@Composable
fun ContactSheet(contact: Contact, block: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val whatsApp = remember { Messaging.whatsAppPackage(context) != null }
    val sims = remember { Sims.list(context) }
    val remembered by context.app.rememberedSims.choices.collectAsStateWithLifecycle()
    var confirmBlock by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Avatar(contact.name, contact.photo, size = 88.dp)
            Text(contact.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 12.dp, start = 24.dp, end = 24.dp))
            Spacer(Modifier.height(12.dp))
            contact.numbers.forEach { number ->
                HorizontalDivider(Modifier.padding(horizontal = 24.dp))
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(Messaging.format(context, number.number), style = MaterialTheme.typography.titleMedium)
                        Text(number.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (sims.size > 1) SimForNumber(number.number, sims, RememberedSims.find(remembered, number.number, sims))
                    }
                    FilledTonalIconButton(onClick = { onDismiss(); Dialer.call(context, number.number) }) {
                        Icon(Icons.Filled.Call, contentDescription = stringResource(R.string.call))
                    }
                    FilledTonalIconButton(onClick = { Dialer.open(context, Messaging.smsIntent(number.number)) }) {
                        Icon(PhoneIcons.Sms, contentDescription = stringResource(R.string.send_sms))
                    }
                    if (whatsApp) {
                        FilledTonalIconButton(onClick = { Messaging.whatsAppIntent(context, number.number)?.let { Dialer.open(context, it) } }) {
                            Icon(PhoneIcons.Chat, contentDescription = stringResource(R.string.send_whatsapp))
                        }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 24.dp))
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { Dialer.open(context, Intent(Intent.ACTION_EDIT, contact.uri)) }) {
                    Icon(Icons.Filled.Edit, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.edit))
                }
                OutlinedButton(onClick = { confirmBlock = true }) {
                    Icon(PhoneIcons.Block, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.block))
                }
            }
        }
    }
    if (confirmBlock) {
        BlockDialog(contact.name, onConfirm = {
            confirmBlock = false
            onDismiss()
            contact.numbers.forEach { block(it.number) }
        }, onDismiss = { confirmBlock = false })
    }
}

/** The SIM calls to [number] go out on ([current], remembered, or the default SIM), and a menu to change it. */
@Composable
private fun SimForNumber(number: String, sims: List<Sim>, current: PhoneAccountHandle?) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val label = sims.firstOrNull { it.handle == current }?.let { stringResource(R.string.calls_on_sim, it.label) }
        ?: stringResource(R.string.sim_default)
    Box {
        Row(
            Modifier.clickable(onClickLabel = stringResource(R.string.choose_sim)) { menu = true }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.sim_default)) },
                trailingIcon = { if (current == null) Icon(Icons.Filled.Check, contentDescription = null) },
                onClick = { menu = false; context.app.rememberedSims.set(number, null) },
            )
            sims.forEach { sim ->
                DropdownMenuItem(
                    text = { Text(sim.label) },
                    trailingIcon = { if (current == sim.handle) Icon(Icons.Filled.Check, contentDescription = null) },
                    onClick = { menu = false; context.app.rememberedSims.set(number, sim.handle) },
                )
            }
        }
    }
}
