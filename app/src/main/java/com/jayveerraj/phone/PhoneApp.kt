package com.jayveerraj.phone

import android.app.Application
import android.content.Context
import com.jayveerraj.phone.data.Blocker
import com.jayveerraj.phone.data.ContactsRepository
import com.jayveerraj.phone.data.RememberedSims
import com.jayveerraj.phone.data.Settings
import com.jayveerraj.phone.data.SpamWallLink
import com.jayveerraj.phone.missed.MissedCalls
import com.jayveerraj.phone.recording.AutoRecordTileService
import com.jayveerraj.phone.recording.RecordingIndex
import com.jayveerraj.phone.reminder.CallReminders
import com.jayveerraj.phone.telecom.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class PhoneApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings by lazy { Settings(this) }
    val contacts by lazy { ContactsRepository(this) }
    val spamWall by lazy { SpamWallLink(this) }
    val blocker by lazy { Blocker(this, spamWall) }
    val recordings by lazy { RecordingIndex(this) }
    val reminders by lazy { CallReminders(this) }
    val missedCalls by lazy { MissedCalls(this) }
    val rememberedSims by lazy { RememberedSims(this) }

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        missedCalls.syncReceiver()
        scope.launch {
            settings.state.map { it.autoRecord to it.recordCalls }.distinctUntilChanged().drop(1).collect {
                AutoRecordTileService.refresh(this@PhoneApp)
            }
        }
    }
}

val Context.app: PhoneApp get() = applicationContext as PhoneApp

object BuildConfigInfo {
    fun versionName(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
}
