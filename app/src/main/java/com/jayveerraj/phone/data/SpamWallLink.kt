package com.jayveerraj.phone.data

import android.content.Context
import android.content.Intent
import com.jayveerraj.spamwall.client.SpamWallClient
import com.jayveerraj.spamwall.client.SpamWallVerdict
import com.jayveerraj.spamwall.rules.Channel
import com.jayveerraj.spamwall.rules.RuleAction
import com.jayveerraj.spamwall.rules.RuleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** What a SpamWall rule says about a number, kept only when it blocks or silences it. */
data class SpamLabel(val action: RuleAction, val label: String?)

/**
 * Phone's connection to SpamWall: approval state, spam labels for numbers and block rules.
 * Everything degrades to "nothing" when SpamWall is missing or hasn't approved Phone.
 */
class SpamWallLink(context: Context) {
    val client = SpamWallClient(context)
    private val appContext = context.applicationContext

    data class Status(val installed: Boolean = false, val approved: Boolean = false)

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    private class Cached(val label: SpamLabel?, val time: Long)
    private val labels = ConcurrentHashMap<String, Cached>()

    suspend fun refresh(): Status = withContext(Dispatchers.IO) {
        val installed = client.isInstalled()
        val next = Status(installed = installed, approved = installed && client.isApproved())
        if (next != _status.value) labels.clear()
        _status.value = next
        next
    }

    fun requestAccessIntent(): Intent = client.requestAccessIntent()

    fun openIntent(): Intent? = appContext.packageManager.getLaunchIntentForPackage(com.jayveerraj.spamwall.client.SpamWallContract.PACKAGE)

    /** SpamWall's verdict for an incoming call from [number]; null when there's none or it would ring. Blocking call. */
    fun labelFor(number: String?): SpamLabel? {
        if (number.isNullOrBlank() || !_status.value.approved) return null
        val key = Numbers.key(number)
        labels[key]?.takeIf { System.currentTimeMillis() - it.time < CACHE_MS }?.let { return it.label }
        val verdict = client.check(Channel.CALL, number) ?: return null
        val label = verdict.toLabel()
        labels[key] = Cached(label, System.currentTimeMillis())
        return label
    }

    /** The number in international form as SpamWall matches it, e.g. +919876543210. */
    fun international(number: String): String? = client.check(Channel.CALL, number)?.display

    /** Adds an "always block" rule for [number] to the user's SpamWall rules. Blocking call. */
    fun block(number: String, label: String): Boolean {
        val pattern = international(number) ?: return false
        val added = runCatching { client.addRule(pattern, RuleAction.BLOCK, label, RuleScope.BOTH) }.getOrNull() != null
        if (added) labels.remove(Numbers.key(number))
        return added
    }

    private fun SpamWallVerdict.toLabel(): SpamLabel? =
        if (action == RuleAction.ALLOW) null else SpamLabel(action, ruleLabel?.takeIf { it.isNotBlank() })

    private companion object {
        const val CACHE_MS = 10 * 60 * 1000L
    }
}
