package com.jayveerraj.phone.ui

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jayveerraj.phone.R
import com.jayveerraj.phone.data.Contact
import com.jayveerraj.phone.data.Messaging
import com.jayveerraj.phone.data.Numbers
import com.jayveerraj.phone.reminder.CallReminder
import com.jayveerraj.phone.reminder.RemindIn
import com.jayveerraj.phone.reminder.Reminders

/** "3:45 PM" for today, "Tue 1:30 AM" otherwise. */
fun reminderTime(context: Context, at: Long): String {
    val flags = DateUtils.FORMAT_SHOW_TIME or
        if (DateUtils.isToday(at)) 0 else DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY
    return DateUtils.formatDateTime(context, at, flags)
}

/** When to be reminded to call back: in 15 minutes, 1 hour or 3 hours, each with the time it comes to. */
@Composable
fun RemindMeDialog(text: String, onPick: (RemindIn) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(PhoneIcons.Alarm, contentDescription = null) },
        title = { Text(stringResource(R.string.remind_me_title)) },
        text = {
            Column {
                Text(text, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                RemindIn.entries.forEach { choice ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(choice) }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(remindInLabel(choice)), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(
                            reminderTime(context, Reminders.dueAt(now, choice)),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

private fun remindInLabel(choice: RemindIn): Int = when (choice) {
    RemindIn.MINUTES_15 -> R.string.remind_in_15_minutes
    RemindIn.HOUR_1 -> R.string.remind_in_1_hour
    RemindIn.HOURS_3 -> R.string.remind_in_3_hours
}

/** The call back reminders still to come, at the top of Recents: call now, or cancel. */
@Composable
fun UpcomingReminders(
    reminders: List<CallReminder>,
    byNumber: Map<String, Contact>,
    onCall: (CallReminder) -> Unit,
    onCancel: (CallReminder) -> Unit,
) {
    if (reminders.isEmpty()) return
    val context = LocalContext.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Text(
            stringResource(R.string.reminders_upcoming),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
        )
        reminders.forEach { reminder ->
            val name = byNumber[Numbers.key(reminder.number)]?.name ?: reminder.name ?: Messaging.format(context, reminder.number)
            Row(
                Modifier.fillMaxWidth().clickable { onCall(reminder) }.padding(start = 16.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(PhoneIcons.Alarm, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        stringResource(R.string.reminder_at, reminderTime(context, reminder.at)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { onCall(reminder) }) {
                    Icon(Icons.Filled.Call, contentDescription = stringResource(R.string.call), tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = { onCancel(reminder) }) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cancel_reminder))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}
