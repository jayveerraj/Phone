package com.jayveerraj.phone.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jayveerraj.phone.R
import com.jayveerraj.phone.call.CallActivity
import com.jayveerraj.phone.data.Blocker
import com.jayveerraj.phone.data.Numbers
import com.jayveerraj.phone.telecom.CallManager
import com.jayveerraj.phone.telecom.Notifications
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(viewModel: MainViewModel, setup: Setup, activity: MainActivity, open: (Screen) -> Unit) {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(Tab.RECENTS) }
    var missedOnly by rememberSaveable { mutableStateOf(false) }
    var dialpad by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val dialRequest by activity.dialRequest.collectAsStateWithLifecycle()
    val tabRequest by activity.tabRequest.collectAsStateWithLifecycle()
    val replyRequest by activity.replyRequest.collectAsStateWithLifecycle()
    val missedCallsRequest by activity.missedCallsRequest.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    LaunchedEffect(dialRequest) {
        dialRequest?.let {
            dialpad = it
            activity.dialRequest.value = null
        }
    }
    LaunchedEffect(tabRequest) {
        tabRequest?.let {
            tab = it
            activity.tabRequest.value = null
        }
    }
    LaunchedEffect(missedCallsRequest) {
        if (missedCallsRequest) {
            tab = Tab.RECENTS
            missedOnly = true
            dialpad = null
            activity.missedCallsRequest.value = false
        }
    }

    val blockMessages = mapOf(
        Blocker.Result.SPAMWALL to stringResource(R.string.blocked_spamwall),
        Blocker.Result.SYSTEM to stringResource(R.string.blocked_system),
        Blocker.Result.FAILED to stringResource(R.string.block_failed),
    )
    val block: (String) -> Unit = { number ->
        viewModel.block(number) { result -> scope.launch { snackbar.showSnackbar(blockMessages.getValue(result)) } }
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.app_name)) },
                    actions = {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more)) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.recordings)) }, onClick = { menu = false; open(Screen.RECORDINGS) })
                            DropdownMenuItem(text = { Text(stringResource(R.string.blocked_numbers)) }, onClick = { menu = false; open(Screen.BLOCKED) })
                            DropdownMenuItem(text = { Text(stringResource(R.string.settings)) }, onClick = { menu = false; open(Screen.SETTINGS) })
                        }
                    },
                )
            },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = tab == Tab.FAVORITES, onClick = { tab = Tab.FAVORITES },
                        icon = { Icon(Icons.Filled.Star, contentDescription = null) }, label = { Text(stringResource(R.string.tab_favorites)) },
                    )
                    NavigationBarItem(
                        selected = tab == Tab.RECENTS, onClick = { tab = Tab.RECENTS },
                        icon = { Icon(PhoneIcons.History, contentDescription = null) }, label = { Text(stringResource(R.string.tab_recents)) },
                    )
                    NavigationBarItem(
                        selected = tab == Tab.CONTACTS, onClick = { tab = Tab.CONTACTS },
                        icon = { Icon(PhoneIcons.Contacts, contentDescription = null) }, label = { Text(stringResource(R.string.tab_contacts)) },
                    )
                }
            },
            floatingActionButton = {
                FloatingActionButton(onClick = { dialpad = "" }) {
                    Icon(PhoneIcons.Dialpad, contentDescription = stringResource(R.string.dialpad))
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                OngoingCallBanner()
                SetupCard(setup, activity)
                Box(Modifier.weight(1f)) {
                    when (tab) {
                        Tab.FAVORITES -> FavoritesTab(viewModel, block)
                        Tab.RECENTS -> RecentsTab(viewModel, block, missedOnly, onMissedOnly = { missedOnly = it })
                        Tab.CONTACTS -> ContactsTab(viewModel, block)
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = dialpad != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            DialpadPanel(
                viewModel = viewModel,
                initial = dialpad.orEmpty(),
                onClose = { dialpad = null },
                onCall = { number, sim ->
                    dialpad = null
                    Dialer.call(context, number, sim, useRemembered = false)
                },
            )
        }
    }

    // From a call back reminder's Message button.
    replyRequest?.let { number ->
        ReplyToNumberSheet(number, settings.quickReplies, onDismiss = { activity.replyRequest.value = null })
    }
}

/** Shown while a call is going on, like the green pill on an iPhone: one tap back to the call. */
@Composable
private fun OngoingCallBanner() {
    val context = LocalContext.current
    val state by CallManager.state.collectAsStateWithLifecycle()
    val call = state.primary?.takeIf { state.hasCalls }
    AnimatedVisibility(call != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        val shown = call ?: return@AnimatedVisibility
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(shown.connectedAt) {
            while (true) {
                now = System.currentTimeMillis()
                delay(1_000)
            }
        }
        Surface(
            color = AnswerGreen, contentColor = Color.White, shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                .clickable { context.startActivity(CallActivity.intent(context)) },
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(Notifications.displayName(context, shown), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when {
                            shown.ringing -> stringResource(R.string.status_incoming)
                            shown.onHold -> stringResource(R.string.status_on_hold)
                            shown.active && shown.connectedAt > 0 -> Numbers.duration((now - shown.connectedAt) / 1000)
                            else -> stringResource(R.string.status_dialing)
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(stringResource(R.string.return_to_call), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun SetupCard(setup: Setup, activity: MainActivity, modifier: Modifier = Modifier) {
    if (setup.complete) return
    val (title, text, button, action) = when {
        !setup.defaultDialer -> listOf(
            stringResource(R.string.setup_default_title), stringResource(R.string.setup_default_text),
            stringResource(R.string.setup_default_button), "default",
        )
        setup.missingPermissions.isNotEmpty() -> listOf(
            stringResource(R.string.setup_permissions_title), stringResource(R.string.setup_permissions_text),
            stringResource(R.string.setup_permissions_button), "permissions",
        )
        !setup.notifications -> listOf(
            stringResource(R.string.setup_notifications_title), stringResource(R.string.setup_notifications_text),
            stringResource(R.string.open_settings), "notifications",
        )
        else -> listOf(
            stringResource(R.string.setup_full_screen_title), stringResource(R.string.setup_full_screen_text),
            stringResource(R.string.open_settings), "fullscreen",
        )
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = RoundedCornerShape(24.dp),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Call, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(22.dp))
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
                Button(onClick = {
                    when (action) {
                        "default" -> activity.requestDefaultDialer()
                        "permissions" -> activity.requestPermissions()
                        "notifications" -> activity.openNotificationSettings()
                        else -> activity.openFullScreenSettings()
                    }
                }) { Text(button) }
            }
        }
    }
}
