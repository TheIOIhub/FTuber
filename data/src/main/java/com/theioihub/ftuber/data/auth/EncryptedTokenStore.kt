package com.theioihub.ftuber.data.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.theioihub.ftuber.domain.model.Account
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Token persistence seam: the in-memory implementation used in tests lives in test code. */
interface TokenStore {
    suspend fun load(): StoredTokens?

    suspend fun save(
        tokens: StoredTokens,
        account: Account?,
    )

    suspend fun clear()
}

data class StoredTokens(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMillis: Long,
    /** Restored from `account_json` so a cold start can emit the known identity. */
    val account: Account? = null,
)

/** Keeps user tokens only in EncryptedSharedPreferences on the device — never in logs or git. */
class EncryptedTokenStore(
    context: Context,
) : TokenStore {
    private val preferences: SharedPreferences =
        EncryptedSharedPreferences.create(
            context.applicationContext,
            PREFERENCES_NAME,
            MasterKey.Builder(context.applicationContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )

    override suspend fun load(): StoredTokens? =
        withContext(Dispatchers.IO) {
            val accessToken =
                preferences.getString(KEY_ACCESS_TOKEN, null) ?: return@withContext null
            StoredTokens(
                accessToken = accessToken,
                refreshToken = preferences.getString(KEY_REFRESH_TOKEN, null).orEmpty(),
                expiresAtMillis = preferences.getLong(KEY_EXPIRES_AT, 0L),
                account = decodeAccount(preferences.getString(KEY_ACCOUNT_JSON, null)),
            )
        }

    override suspend fun save(
        tokens: StoredTokens,
        account: Account?,
    ) = withContext(Dispatchers.IO) {
        val identity = account ?: tokens.account
        preferences.edit()
            .putString(KEY_ACCESS_TOKEN, tokens.accessToken)
            .putString(KEY_REFRESH_TOKEN, tokens.refreshToken)
            .putLong(KEY_EXPIRES_AT, tokens.expiresAtMillis)
            .putString(KEY_ACCOUNT_JSON, identity?.let(::encodeAccount))
            .apply()
    }

    override suspend fun clear() =
        withContext(Dispatchers.IO) {
            preferences.edit().clear().apply()
        }

    private fun encodeAccount(account: Account): String =
        JSONObject()
            .put("name", account.name ?: JSONObject.NULL)
            .put("email", account.email ?: JSONObject.NULL)
            .put("avatar_url", account.avatarUrl ?: JSONObject.NULL)
            .toString()

    private fun decodeAccount(raw: String?): Account? {
        if (raw.isNullOrEmpty()) return null
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        return Account(
            name = json.opt("name") as? String,
            email = json.opt("email") as? String,
            avatarUrl = json.opt("avatar_url") as? String,
        )
    }

    private companion object {
        const val PREFERENCES_NAME = "ftuber_account"
        const val KEY_ACCESS_TOKEN = "access_token"
        const val KEY_REFRESH_TOKEN = "refresh_token"
        const val KEY_EXPIRES_AT = "expires_at"
        const val KEY_ACCOUNT_JSON = "account_json"
    }
}
