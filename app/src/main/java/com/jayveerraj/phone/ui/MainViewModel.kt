package com.jayveerraj.phone.ui

import android.app.Application
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jayveerraj.phone.PhoneApp
import com.jayveerraj.phone.data.Blocker
import com.jayveerraj.phone.data.CallLogRepository
import com.jayveerraj.phone.data.Contact
import com.jayveerraj.phone.data.Numbers
import com.jayveerraj.phone.data.RecentGroup
import com.jayveerraj.phone.data.Recents
import com.jayveerraj.phone.data.Sim
import com.jayveerraj.phone.data.Sims
import com.jayveerraj.phone.data.SpamLabel
import com.jayveerraj.phone.reminder.CallReminder
import com.jayveerraj.phone.reminder.RemindIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PhoneApp
    private val callLog = CallLogRepository(application)

    val settings = app.settings.state
    val spamWall = app.spamWall.status
    val recordings = app.recordings.items
    val reminders = app.reminders.items

    /** Reminds to call [number] back after [after]; returns when. */
    fun remind(number: String, name: String?, after: RemindIn): Long = app.reminders.add(number, name, after).at

    fun cancelReminder(reminder: CallReminder) = app.reminders.remove(reminder.id)

    /** Marks the missed calls read and removes their notification. In the app's scope: leaving Phone mustn't stop it halfway. */
    fun clearMissedCalls() {
        app.scope.launch { app.missedCalls.clear() }
    }

    private val _recents = MutableStateFlow<List<RecentGroup>>(emptyList())
    val recents: StateFlow<List<RecentGroup>> = _recents.asStateFlow()

    private val _contacts = MutableStateFlow<List<Contact>>(emptyList())
    val contacts: StateFlow<List<Contact>> = _contacts.asStateFlow()

    /** Contacts by [Numbers.key] of each of their numbers, to name the calls in Recents. */
    private val _byNumber = MutableStateFlow<Map<String, Contact>>(emptyMap())
    val byNumber: StateFlow<Map<String, Contact>> = _byNumber.asStateFlow()

    /** SpamWall's labels for numbers in Recents that aren't contacts. */
    private val _spam = MutableStateFlow<Map<String, SpamLabel>>(emptyMap())
    val spam: StateFlow<Map<String, SpamLabel>> = _spam.asStateFlow()

    private val _sims = MutableStateFlow<List<Sim>>(emptyList())
    val sims: StateFlow<List<Sim>> = _sims.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private var reload: Job? = null
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refreshSoon()
    }

    init {
        val resolver = application.contentResolver
        runCatching { resolver.registerContentObserver(CallLog.Calls.CONTENT_URI, true, observer) }
        runCatching { resolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, observer) }
        refresh()
    }

    override fun onCleared() {
        getApplication<Application>().contentResolver.unregisterContentObserver(observer)
    }

    private fun refreshSoon() {
        reload?.cancel()
        reload = viewModelScope.launch {
            delay(400)
            load()
        }
    }

    fun refresh() {
        reload?.cancel()
        reload = viewModelScope.launch { load() }
    }

    private suspend fun load() {
        app.contacts.clearCache()
        val contacts = app.contacts.all()
        val byNumber = HashMap<String, Contact>()
        contacts.forEach { contact -> contact.numbers.forEach { byNumber.putIfAbsent(Numbers.key(it.number), contact) } }
        val entries = callLog.load()
        val groups = Recents.group(entries) { a, b -> sameDay(a, b) }
        _contacts.value = contacts
        _byNumber.value = byNumber
        _recents.value = groups
        _sims.value = withContext(Dispatchers.IO) { Sims.list(app) }
        _loaded.value = true
        app.recordings.prune()
        loadSpamLabels(groups, byNumber)
    }

    private suspend fun loadSpamLabels(groups: List<RecentGroup>, byNumber: Map<String, Contact>) {
        if (!app.spamWall.refresh().approved) {
            _spam.value = emptyMap()
            return
        }
        val unknown = groups.asSequence()
            .map { it.latest.number }
            .filter { it.isNotBlank() && Numbers.key(it) !in byNumber }
            .distinctBy { Numbers.key(it) }
            .take(150)
            .toList()
        val labels = withContext(Dispatchers.IO) {
            unknown.mapNotNull { number -> app.spamWall.labelFor(number)?.let { Numbers.key(number) to it } }.toMap()
        }
        _spam.value = labels
    }

    private fun sameDay(a: Long, b: Long): Boolean {
        val dayA = java.util.Calendar.getInstance().apply { timeInMillis = a }
        val dayB = java.util.Calendar.getInstance().apply { timeInMillis = b }
        return dayA.get(java.util.Calendar.YEAR) == dayB.get(java.util.Calendar.YEAR) &&
            dayA.get(java.util.Calendar.DAY_OF_YEAR) == dayB.get(java.util.Calendar.DAY_OF_YEAR)
    }

    fun delete(group: RecentGroup) {
        viewModelScope.launch {
            callLog.delete(group.entries.map { it.id })
            load()
        }
    }

    fun clearCallLog() {
        viewModelScope.launch {
            callLog.clearAll()
            load()
        }
    }

    fun block(number: String, done: (Blocker.Result) -> Unit) {
        viewModelScope.launch {
            val result = app.blocker.block(number)
            done(result)
            loadSpamLabels(_recents.value, _byNumber.value)
        }
    }

    fun refreshSpamWall() {
        viewModelScope.launch {
            app.spamWall.refresh()
            loadSpamLabels(_recents.value, _byNumber.value)
        }
    }
}
