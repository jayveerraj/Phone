package com.jayveerraj.phone.data

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.telecom.PhoneAccountHandle
import android.telephony.PhoneNumberUtils
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.net.toUri
import java.util.Locale

/** Quick replies and other messages to a caller, by SMS or WhatsApp. */
object Messaging {
    private val whatsAppPackages = listOf("com.whatsapp", "com.whatsapp.w4b")

    fun canSendSms(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    /**
     * Sends [text] to [number] by SMS right away, from the SIM [account] the call came in on when
     * known. Returns false without the SMS permission or when sending fails to start.
     */
    fun sendSms(context: Context, number: String, text: String, account: PhoneAccountHandle?): Boolean {
        if (!canSendSms(context) || number.isBlank() || text.isBlank()) return false
        return runCatching {
            val manager = smsManagerFor(context, account)
            val parts = manager.divideMessage(text)
            if (parts.size > 1) manager.sendMultipartTextMessage(number, null, parts, null, null)
            else manager.sendTextMessage(number, null, text, null, null)
            true
        }.getOrDefault(false)
    }

    private fun smsManagerFor(context: Context, account: PhoneAccountHandle?): SmsManager {
        val canReadPhone = context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        val subscriptionId = if (account != null && canReadPhone && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                context.getSystemService(TelephonyManager::class.java)?.getSubscriptionId(account)
            }.getOrNull() ?: SubscriptionManager.INVALID_SUBSCRIPTION_ID
        } else {
            SubscriptionManager.INVALID_SUBSCRIPTION_ID
        }
        val base = context.getSystemService(SmsManager::class.java)
        return when {
            subscriptionId != SubscriptionManager.INVALID_SUBSCRIPTION_ID && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                base.createForSubscriptionId(subscriptionId)
            subscriptionId != SubscriptionManager.INVALID_SUBSCRIPTION_ID ->
                @Suppress("DEPRECATION") SmsManager.getSmsManagerForSubscriptionId(subscriptionId)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> base
            else -> @Suppress("DEPRECATION") SmsManager.getDefault()
        }
    }

    /** Opens the messaging app with [text] ready to send to [number]. */
    fun smsIntent(number: String, text: String = ""): Intent =
        Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))
            .putExtra("sms_body", text)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun whatsAppPackage(context: Context): String? = whatsAppPackages.firstOrNull { pkg ->
        runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
    }

    /**
     * Opens a WhatsApp chat with [number] with [text] typed in; the user taps send. Null when
     * WhatsApp isn't installed or the number can't be put in international form.
     */
    fun whatsAppIntent(context: Context, number: String, text: String = ""): Intent? {
        val pkg = whatsAppPackage(context) ?: return null
        val digits = international(context, number)?.filter { it.isDigit() } ?: return null
        val uri = "https://api.whatsapp.com/send".toUri().buildUpon()
            .appendQueryParameter("phone", digits)
            .apply { if (text.isNotBlank()) appendQueryParameter("text", text) }
            .build()
        return Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** [number] in +E.164 form using the SIM's or network's country, or null. */
    fun international(context: Context, number: String): String? {
        if (number.trim().startsWith("+")) return number.filter { it.isDigit() || it == '+' }
        val country = countryIso(context)
        return PhoneNumberUtils.formatNumberToE164(number, country)
    }

    fun countryIso(context: Context): String {
        val telephony = context.getSystemService(TelephonyManager::class.java)
        val iso = telephony?.simCountryIso?.takeIf { it.isNotBlank() }
            ?: telephony?.networkCountryIso?.takeIf { it.isNotBlank() }
            ?: Locale.getDefault().country
        return iso.uppercase(Locale.ROOT)
    }

    /** "+91 98765 43210" style formatting for display; the input when it can't be formatted. */
    fun format(context: Context, number: String): String {
        if (number.isBlank()) return number
        return PhoneNumberUtils.formatNumber(number, countryIso(context)) ?: number
    }
}
