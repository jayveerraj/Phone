package com.jayveerraj.phone

import android.app.Application
import android.content.Context
import com.jayveerraj.phone.data.Blocker
import com.jayveerraj.phone.data.ContactsRepository
import com.jayveerraj.phone.data.Settings
import com.jayveerraj.phone.data.SpamWallLink
import com.jayveerraj.phone.recording.RecordingIndex
import com.jayveerraj.phone.telecom.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class PhoneApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings by lazy { Settings(this) }
    val contacts by lazy { ContactsRepository(this) }
    val spamWall by lazy { SpamWallLink(this) }
    val blocker by lazy { Blocker(this, spamWall) }
    val recordings by lazy { RecordingIndex(this) }

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
    }
}

val Context.app: PhoneApp get() = applicationContext as PhoneApp

object BuildConfigInfo {
    fun versionName(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
}
