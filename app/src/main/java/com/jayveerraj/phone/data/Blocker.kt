package com.jayveerraj.phone.data

import android.content.ContentValues
import android.content.Context
import android.provider.BlockedNumberContract
import android.provider.BlockedNumberContract.BlockedNumbers
import com.jayveerraj.phone.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class BlockedNumber(val id: Long, val number: String)

/**
 * Blocks numbers. Every block goes into Android's own blocked numbers list, which Telecom checks
 * for every call, contacts included (only the default phone and SMS apps can change it). With
 * SpamWall connected, the number also becomes a SpamWall rule, so it shows up next to the user's
 * other rules and its messages are stopped in connected messaging apps too. A SpamWall rule alone
 * would not be enough: Android never asks a screening app about calls from contacts.
 */
class Blocker(private val context: Context, private val spamWall: SpamWallLink) {

    /** [SPAMWALL]: blocked and added to SpamWall's rules; [SYSTEM]: blocked by Android only. */
    enum class Result { SPAMWALL, SYSTEM, FAILED }

    suspend fun block(number: String): Result = withContext(Dispatchers.IO) {
        if (number.isBlank()) return@withContext Result.FAILED
        val system = addToSystemList(number)
        val rule = spamWall.refresh().approved && spamWall.block(number, context.getString(R.string.spamwall_rule_label))
        when {
            rule -> Result.SPAMWALL
            system -> Result.SYSTEM
            else -> Result.FAILED
        }
    }

    fun canUseSystemList(): Boolean = runCatching { BlockedNumberContract.canCurrentUserBlockNumbers(context) }.getOrDefault(false)

    private fun addToSystemList(number: String): Boolean = runCatching {
        val values = ContentValues().apply { put(BlockedNumbers.COLUMN_ORIGINAL_NUMBER, number) }
        context.contentResolver.insert(BlockedNumbers.CONTENT_URI, values) != null
    }.getOrDefault(false)

    suspend fun systemList(): List<BlockedNumber> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.query(
                BlockedNumbers.CONTENT_URI,
                arrayOf(BlockedNumbers.COLUMN_ID, BlockedNumbers.COLUMN_ORIGINAL_NUMBER),
                null, null, "${BlockedNumbers.COLUMN_ID} DESC",
            )?.use { c ->
                buildList { while (c.moveToNext()) add(BlockedNumber(c.getLong(0), c.getString(1).orEmpty())) }
            }
        }.getOrNull().orEmpty()
    }

    suspend fun isBlockedBySystem(number: String): Boolean = withContext(Dispatchers.IO) {
        runCatching { BlockedNumberContract.isBlocked(context, number) }.getOrDefault(false)
    }

    suspend fun unblock(number: String): Boolean = withContext(Dispatchers.IO) {
        runCatching { BlockedNumberContract.unblock(context, number) > 0 }.getOrDefault(false)
    }

    suspend fun addManually(number: String): Boolean = withContext(Dispatchers.IO) { addToSystemList(number) }
}
