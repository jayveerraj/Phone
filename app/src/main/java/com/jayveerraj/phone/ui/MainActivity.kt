package com.jayveerraj.phone.ui

import android.Manifest
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jayveerraj.phone.app
import com.jayveerraj.phone.reminder.CallReminder
import com.jayveerraj.phone.reminder.ReminderReceiver
import com.jayveerraj.phone.telecom.Notifications
import kotlinx.coroutines.flow.MutableStateFlow

/** What still keeps Phone from working fully, shown as cards on Home and in Settings. */
data class Setup(
    val defaultDialer: Boolean = true,
    val missingPermissions: List<String> = emptyList(),
    val notifications: Boolean = true,
    /** Android 14+: special access for the full call screen over the lock screen. */
    val fullScreen: Boolean = true,
) {
    val complete: Boolean get() = defaultDialer && missingPermissions.isEmpty() && notifications && fullScreen
}

enum class Screen { HOME, SETTINGS, BLOCKED, RECORDINGS, QUICK_REPLIES, SPEED_DIAL }

enum class Tab { FAVORITES, RECENTS, CONTACTS }

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    /** A number to open the dialpad with (from a tel: link or "Add call"); "" opens it empty. */
    val dialRequest = MutableStateFlow<String?>(null)
    val tabRequest = MutableStateFlow<Tab?>(null)
    /** A number to show the quick replies for (from a call back reminder's or missed call's *Message*). */
    val replyRequest = MutableStateFlow<String?>(null)
    /** Opens Recents with only the missed calls (from the missed-call notification). */
    val missedCallsRequest = MutableStateFlow(false)

    private var setup by mutableStateOf(Setup())
    private val stack = mutableStateListOf(Screen.HOME)

    private val roleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        updateSetup()
        if (Dialer.isDefault(this)) requestPermissions()
    }
    private val permissionRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        updateSetup()
        viewModel.refresh()
    }
    private val micRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        afterMic?.invoke(granted)
        afterMic = null
    }
    private var afterMic: ((Boolean) -> Unit)? = null
    private val spamWallRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        viewModel.refreshSpamWall()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent, fresh = savedInstanceState == null)
        updateSetup()
        // Alarms are gone after a force stop; opening Phone brings the call back reminders back.
        app.reminders.rescheduleAll()
        setContent {
            PhoneTheme {
                val screen = stack.last()
                BackHandler(enabled = stack.size > 1) { stack.removeAt(stack.lastIndex) }
                val open: (Screen) -> Unit = { stack.add(it) }
                val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
                when (screen) {
                    Screen.HOME -> HomeScreen(viewModel, setup, this, open)
                    Screen.SETTINGS -> SettingsScreen(viewModel, setup, this, open, back)
                    Screen.BLOCKED -> BlockedScreen(viewModel, this, back)
                    Screen.RECORDINGS -> RecordingsScreen(viewModel, back)
                    Screen.QUICK_REPLIES -> QuickRepliesScreen(back)
                    Screen.SPEED_DIAL -> SpeedDialScreen(viewModel, back)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent, fresh = true)
    }

    override fun onResume() {
        super.onResume()
        updateSetup()
        viewModel.refreshSpamWall()
    }

    /**
     * [fresh] is false when the activity is recreated (rotation) with the intent it was started
     * with; reminder and missed call actions then already happened and must not call or open the
     * replies again.
     */
    private fun handle(intent: Intent?, fresh: Boolean) {
        intent ?: return
        val screen = intent.getStringExtra(EXTRA_SCREEN)?.let { name -> Screen.entries.firstOrNull { it.name == name } }
        when {
            intent.action in numberActions -> {
                val replay = !fresh || (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
                val number = intent.getStringExtra(EXTRA_NUMBER)
                if (replay || number.isNullOrBlank()) return
                if (intent.action == ACTION_REMINDER_CALL || intent.action == ACTION_REMINDER_MESSAGE) {
                    Notifications.cancelReminder(this, intent.getLongExtra(EXTRA_REMINDER_ID, -1))
                } else {
                    viewModel.clearMissedCalls()
                }
                if (intent.action == ACTION_REMINDER_CALL || intent.action == ACTION_MISSED_CALL_BACK) {
                    Dialer.call(this, number)
                } else {
                    while (stack.size > 1) stack.removeAt(stack.lastIndex)
                    replyRequest.value = number
                }
            }
            intent.action == ACTION_MISSED_CALLS -> {
                if (!fresh) return
                while (stack.size > 1) stack.removeAt(stack.lastIndex)
                missedCallsRequest.value = true
            }
            screen != null -> {
                while (stack.size > 1) stack.removeAt(stack.lastIndex)
                if (screen != Screen.HOME) stack.add(screen)
            }
            intent.getBooleanExtra(EXTRA_DIALPAD, false) -> {
                while (stack.size > 1) stack.removeAt(stack.lastIndex)
                dialRequest.value = ""
            }
            intent.action == Intent.ACTION_DIAL || (intent.action == Intent.ACTION_VIEW && intent.data?.scheme == "tel") -> {
                while (stack.size > 1) stack.removeAt(stack.lastIndex)
                dialRequest.value = intent.data?.schemeSpecificPart.orEmpty()
            }
            intent.action == Intent.ACTION_VIEW && intent.type == "vnd.android.cursor.dir/calls" -> {
                while (stack.size > 1) stack.removeAt(stack.lastIndex)
                tabRequest.value = Tab.RECENTS
            }
        }
    }

    fun updateSetup() {
        val notifications = getSystemService(NotificationManager::class.java)
        setup = Setup(
            defaultDialer = Dialer.isDefault(this),
            missingPermissions = basePermissions().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED },
            notifications = notifications.areNotificationsEnabled(),
            fullScreen = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || notifications.canUseFullScreenIntent(),
        )
        app.missedCalls.syncReceiver()
    }

    fun requestDefaultDialer() {
        val roles = getSystemService(RoleManager::class.java)
        if (roles.isRoleAvailable(RoleManager.ROLE_DIALER) && !roles.isRoleHeld(RoleManager.ROLE_DIALER)) {
            roleRequest.launch(roles.createRequestRoleIntent(RoleManager.ROLE_DIALER))
        }
    }

    fun requestPermissions() {
        val missing = basePermissions().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) permissionRequest.launch(missing.toTypedArray())
    }

    fun requestMicrophone(done: (Boolean) -> Unit) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            done(true)
        } else {
            afterMic = done
            micRequest.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun openNotificationSettings() {
        Dialer.open(this, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    }

    fun openFullScreenSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Dialer.open(this, Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.fromParts("package", packageName, null)))
        }
    }

    fun connectSpamWall() {
        runCatching { spamWallRequest.launch(app.spamWall.requestAccessIntent()) }
    }

    private fun basePermissions(): List<String> = buildList {
        add(Manifest.permission.READ_CONTACTS)
        add(Manifest.permission.READ_CALL_LOG)
        add(Manifest.permission.WRITE_CALL_LOG)
        add(Manifest.permission.CALL_PHONE)
        add(Manifest.permission.READ_PHONE_STATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
    }

    companion object {
        const val ACTION_REMINDER_CALL = "com.jayveerraj.phone.action.REMINDER_CALL"
        const val ACTION_REMINDER_MESSAGE = "com.jayveerraj.phone.action.REMINDER_MESSAGE"
        const val ACTION_MISSED_CALL_BACK = "com.jayveerraj.phone.action.MISSED_CALL_BACK"
        const val ACTION_MISSED_MESSAGE = "com.jayveerraj.phone.action.MISSED_MESSAGE"
        private const val ACTION_MISSED_CALLS = "com.jayveerraj.phone.action.MISSED_CALLS"
        /** Actions that call or message [EXTRA_NUMBER]. */
        private val numberActions = setOf(ACTION_REMINDER_CALL, ACTION_REMINDER_MESSAGE, ACTION_MISSED_CALL_BACK, ACTION_MISSED_MESSAGE)
        private const val EXTRA_DIALPAD = "open_dialpad"
        private const val EXTRA_SCREEN = "open_screen"
        private const val EXTRA_NUMBER = "number"
        private const val EXTRA_REMINDER_ID = "reminder_id"

        fun dialpadIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_DIALPAD, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        /** Opens Phone on [screen], with Home below it for Back. */
        fun screenIntent(context: Context, screen: Screen): Intent = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_SCREEN, screen.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        /** A call back reminder's [ACTION_REMINDER_CALL] or [ACTION_REMINDER_MESSAGE], for its notification. */
        fun reminderIntent(context: Context, action: String, reminder: CallReminder): Intent = Intent(context, MainActivity::class.java)
            .setAction(action)
            // The data keeps the PendingIntents of different reminders apart.
            .setData(Uri.fromParts(ReminderReceiver.SCHEME, reminder.id.toString(), null))
            .putExtra(EXTRA_NUMBER, reminder.number)
            .putExtra(EXTRA_REMINDER_ID, reminder.id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        /** Recents with only the missed calls, for the missed-call notification. */
        fun missedCallsIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
            .setAction(ACTION_MISSED_CALLS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        /** The missed-call notification's [ACTION_MISSED_CALL_BACK] or [ACTION_MISSED_MESSAGE] for [number]. */
        fun missedCallIntent(context: Context, action: String, number: String): Intent = Intent(context, MainActivity::class.java)
            .setAction(action)
            .putExtra(EXTRA_NUMBER, number)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
