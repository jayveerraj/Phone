package com.jayveerraj.phone.ui

import android.content.res.Resources
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jayveerraj.phone.R
import com.jayveerraj.phone.data.Messaging
import com.jayveerraj.phone.data.SpamLabel
import com.jayveerraj.spamwall.rules.RuleAction

/**
 * Short replies to a caller. Each can go by SMS (sent right away) or WhatsApp (opens the chat
 * with the text typed in; WhatsApp has no way to send without a tap).
 */
@Composable
fun QuickReplySheet(
    replies: List<String>,
    whatsApp: Boolean,
    onSms: (String) -> Unit,
    onWhatsApp: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var custom by rememberSaveable { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(
                stringResource(R.string.quick_replies), style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            replies.forEach { reply ->
                ReplyRow(reply, whatsApp, onSms, onWhatsApp)
                HorizontalDivider(Modifier.padding(horizontal = 24.dp))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = custom,
                    onValueChange = { custom = it },
                    placeholder = { Text(stringResource(R.string.write_reply)) },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                FilledTonalIconButton(onClick = { onSms(custom) }, enabled = custom.isNotBlank()) {
                    Icon(PhoneIcons.Sms, contentDescription = stringResource(R.string.send_sms))
                }
                if (whatsApp) {
                    FilledTonalIconButton(onClick = { onWhatsApp(custom) }, enabled = custom.isNotBlank()) {
                        Icon(PhoneIcons.Chat, contentDescription = stringResource(R.string.send_whatsapp))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * Quick replies to [number] outside a call (Recents, a call back reminder): SMS opens the
 * messaging app with the reply typed in, WhatsApp the chat.
 */
@Composable
fun ReplyToNumberSheet(number: String, replies: List<String>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    QuickReplySheet(
        replies = replies,
        whatsApp = Messaging.whatsAppPackage(context) != null,
        onSms = { text -> onDismiss(); Dialer.open(context, Messaging.smsIntent(number, text)) },
        onWhatsApp = { text ->
            onDismiss()
            Messaging.whatsAppIntent(context, number, text)?.let { Dialer.open(context, it) }
        },
        onDismiss = onDismiss,
    )
}

@Composable
private fun ReplyRow(reply: String, whatsApp: Boolean, onSms: (String) -> Unit, onWhatsApp: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onSms(reply) }.padding(start = 24.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(reply, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        FilledTonalIconButton(onClick = { onSms(reply) }) {
            Icon(PhoneIcons.Sms, contentDescription = stringResource(R.string.send_sms))
        }
        if (whatsApp) {
            FilledTonalIconButton(onClick = { onWhatsApp(reply) }) {
                Icon(PhoneIcons.Chat, contentDescription = stringResource(R.string.send_whatsapp))
            }
        }
    }
}

/** "Blocked by SpamWall: Telemarketing series" style text. */
@Composable
fun spamText(label: SpamLabel): String = spamText(LocalResources.current, label)

fun spamText(resources: Resources, label: SpamLabel): String {
    val base = resources.getString(if (label.action == RuleAction.BLOCK) R.string.spam_blocked else R.string.spam_silenced)
    return label.label?.let { resources.getString(R.string.spam_with_label, base, it) } ?: base
}
