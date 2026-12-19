package com.jayveerraj.phone.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.widget.Toast
import com.jayveerraj.phone.R
import com.jayveerraj.phone.app
import com.jayveerraj.phone.data.Sims

/** Starting calls and handing numbers to other apps. */
object Dialer {
    fun isDefault(context: Context): Boolean =
        context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_DIALER) == true

    /**
     * Places a call through Telecom, on [account] when given, otherwise on the SIM remembered for
     * [number] (or the default SIM or a SIM prompt). [useRemembered] is false when the caller
     * already chose, like the dialpad's *Default SIM*.
     */
    @SuppressLint("MissingPermission")
    fun call(context: Context, number: String, account: PhoneAccountHandle? = null, useRemembered: Boolean = true) {
        if (number.isBlank()) return
        val uri = Uri.fromParts("tel", number, null)
        if (context.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            open(context, Intent(Intent.ACTION_DIAL, uri))
            return
        }
        val sim = account ?: if (useRemembered) context.app.rememberedSims.forNumber(number, Sims.list(context)) else null
        val extras = Bundle()
        if (sim != null) extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, sim)
        runCatching { context.getSystemService(TelecomManager::class.java).placeCall(uri, extras) }
            .onFailure { Toast.makeText(context, R.string.call_failed, Toast.LENGTH_SHORT).show() }
    }

    /**
     * Calls voicemail, on [account] when given. Returns false, after saying so, when no SIM has a
     * voicemail number (Telecom couldn't place the call anyway).
     */
    @SuppressLint("MissingPermission")
    fun callVoicemail(context: Context, account: PhoneAccountHandle? = null): Boolean {
        val telecom = context.getSystemService(TelecomManager::class.java)
        if (context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            val accounts = account?.let(::listOf) ?: runCatching { telecom.callCapablePhoneAccounts }.getOrDefault(emptyList())
            val hasNumber = accounts.any { handle -> runCatching { telecom.getVoiceMailNumber(handle) }.getOrNull()?.isNotBlank() == true }
            if (!hasNumber) {
                Toast.makeText(context, R.string.no_voicemail_number, Toast.LENGTH_LONG).show()
                return false
            }
        }
        val extras = Bundle()
        if (account != null) extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, account)
        return runCatching { telecom.placeCall(Uri.fromParts(PhoneAccount.SCHEME_VOICEMAIL, "", null), extras) }
            .onFailure { Toast.makeText(context, R.string.call_failed, Toast.LENGTH_SHORT).show() }
            .isSuccess
    }

    fun addContactIntent(number: String): Intent =
        Intent(ContactsContract.Intents.Insert.ACTION).apply {
            type = ContactsContract.RawContacts.CONTENT_TYPE
            putExtra(ContactsContract.Intents.Insert.PHONE, number)
        }

    fun open(context: Context, intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.no_app_found, Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(context, R.string.no_app_found, Toast.LENGTH_SHORT).show()
        }
    }
}
