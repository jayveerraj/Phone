package com.jayveerraj.phone.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jayveerraj.phone.R
import com.jayveerraj.phone.app
import com.jayveerraj.phone.data.BlockedNumber
import com.jayveerraj.phone.data.Messaging
import kotlinx.coroutines.launch

@Composable
fun BlockedScreen(viewModel: MainViewModel, activity: MainActivity, back: () -> Unit) {
    val context = LocalContext.current
    val blocker = context.app.blocker
    val spamWall by viewModel.spamWall.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var blocked by remember { mutableStateOf<List<BlockedNumber>?>(null) }
    var input by remember { mutableStateOf("") }
    LaunchedEffect(version) { blocked = blocker.systemList() }
    val canBlock = Dialer.isDefault(context)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.blocked_numbers)) },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) } },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        stringResource(if (spamWall.approved) R.string.blocked_intro_spamwall else R.string.blocked_intro),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (spamWall.approved) {
                        OutlinedButton(
                            onClick = { context.app.spamWall.openIntent()?.let { Dialer.open(context, it) } },
                            modifier = Modifier.padding(top = 8.dp),
                        ) {
                            Icon(PhoneIcons.Shield, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.open_spamwall))
                        }
                    }
                }
            }
            if (!canBlock) {
                item {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Text(stringResource(R.string.blocked_needs_default), style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = { activity.requestDefaultDialer() }, modifier = Modifier.padding(top = 8.dp)) {
                            Text(stringResource(R.string.setup_default_button))
                        }
                    }
                }
                return@LazyColumn
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = { Text(stringResource(R.string.add_blocked_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(enabled = input.isNotBlank(), onClick = {
                        val number = input.trim()
                        input = ""
                        scope.launch {
                            blocker.addManually(number)
                            version++
                        }
                    }) { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.block)) }
                }
            }
            val list = blocked.orEmpty()
            if (blocked != null && list.isEmpty()) {
                item { EmptyState(PhoneIcons.Block, stringResource(R.string.blocked_empty_title), stringResource(R.string.blocked_empty_text)) }
            }
            items(list, key = { it.id }) { entry ->
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(PhoneIcons.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(16.dp))
                    Text(Messaging.format(context, entry.number), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        scope.launch {
                            blocker.unblock(entry.number)
                            version++
                        }
                    }) { Text(stringResource(R.string.unblock)) }
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}
