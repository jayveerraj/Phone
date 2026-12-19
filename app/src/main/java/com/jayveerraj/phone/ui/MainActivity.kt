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

enum class Screen { HOME, SETTINGS, BLOCKED, RECORDINGS, QUICK_REPLIES }

enum class Tab { FAVORITES, RECENTS, CONTACTS }

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    /** A number to open the dialpad with (from a tel: link or "Add call"); "" opens it empty. */
    val dialRequest = MutableStateFlow<String?>(null)
    val tabRequest = MutableStateFlow<Tab?>(null)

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
        handle(intent)
        updateSetup()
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
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        updateSetup()
        viewModel.refreshSpamWall()
    }

    private fun handle(intent: Intent?) {
        intent ?: return
        val screen = intent.getStringExtra(EXTRA_SCREEN)?.let { name -> Screen.entries.firstOrNull { it.name == name } }
        when {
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
        private const val EXTRA_DIALPAD = "open_dialpad"
        private const val EXTRA_SCREEN = "open_screen"

        fun dialpadIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_DIALPAD, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        /** Opens Phone on [screen], with Home below it for Back. */
        fun screenIntent(context: Context, screen: Screen): Intent = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_SCREEN, screen.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
