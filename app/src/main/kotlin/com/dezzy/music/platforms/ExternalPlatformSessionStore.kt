/**
 * Dezzy Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.dezzy.music.platforms

import android.content.Context
import android.webkit.CookieManager
import androidx.datastore.preferences.core.edit
import com.dezzy.music.constants.ExternalPlatformProfilesJsonKey
import com.dezzy.music.constants.ExternalPlatformTokensJsonKey
import com.dezzy.music.security.SessionCrypto
import com.dezzy.music.utils.dataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONObject
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Almacén cifrado por plataforma usando [SessionCrypto] (Android KeyStore AES-256-GCM).
 * Las cookies y tokens se cifran antes de persistir en DataStore y nunca se exponen a la UI.
 */
@Singleton
class ExternalPlatformSessionStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _accounts = MutableStateFlow(
        ExternalPlatform.entries.associateWith { ExternalAccountState(platform = it) },
    )
    val accounts: StateFlow<Map<ExternalPlatform, ExternalAccountState>> = _accounts.asStateFlow()

    init {
        scope.launch { reloadFromDisk() }
    }

    suspend fun reloadFromDisk() {
        val prefs = context.dataStore.data.first()
        val profilesJson = runCatching {
            prefs[ExternalPlatformProfilesJsonKey]?.takeIf { it.isNotBlank() }?.let(::JSONObject)
        }.getOrNull() ?: JSONObject()

        val tokensJson = runCatching {
            prefs[ExternalPlatformTokensJsonKey]?.takeIf { it.isNotBlank() }?.let(::JSONObject)
        }.getOrNull() ?: JSONObject()

        val updated = ExternalPlatform.entries.associateWith { platform ->
            val pObj = profilesJson.optJSONObject(platform.id)
            val hasEncToken = !tokensJson.optString(platform.id, "").isNullOrBlank()
            ExternalAccountState(
                platform = platform,
                connected = hasEncToken,
                enabled = pObj?.optBoolean("enabled", true) ?: true,
                useForSearch = pObj?.optBoolean("useForSearch", false) ?: false,
                username = pObj?.optString("username", "").orEmpty(),
                avatarUrl = pObj?.optString("avatarUrl", "").takeIf { !it.isNullOrBlank() },
                autoSync = pObj?.optBoolean("autoSync", true) ?: true,
                syncLikes = pObj?.optBoolean("syncLikes", true) ?: true,
                likedAsPlaylistOnly = pObj?.optBoolean("likedAsPlaylistOnly", true) ?: true,
                lastSyncedAtMs = pObj?.optLong("lastSyncedAtMs", 0L) ?: 0L,
                lastSummary = pObj?.optString("lastSummary", "").orEmpty(),
            )
        }
        _accounts.value = updated
    }

    suspend fun saveAuthenticatedSession(
        platform: ExternalPlatform,
        credentials: ExternalSessionCredentials,
        username: String,
        avatarUrl: String? = null,
    ) {
        val rawPayload = JSONObject().apply {
            put("p", credentials.primaryToken)
            if (credentials.secondaryToken.isNotBlank()) put("s", credentials.secondaryToken)
            if (credentials.clientId.isNotBlank()) put("c", credentials.clientId)
            if (credentials.userId.isNotBlank()) put("u", credentials.userId)
            if (credentials.countryCode.isNotBlank()) put("cc", credentials.countryCode)
        }.toString()

        val encrypted = SessionCrypto.encrypt(rawPayload)
        context.dataStore.edit { prefs ->
            val tokensJson = runCatching {
                prefs[ExternalPlatformTokensJsonKey]?.takeIf { it.isNotBlank() }?.let(::JSONObject)
            }.getOrNull() ?: JSONObject()
            tokensJson.put(platform.id, encrypted)
            prefs[ExternalPlatformTokensJsonKey] = tokensJson.toString()

            val profilesJson = runCatching {
                prefs[ExternalPlatformProfilesJsonKey]?.takeIf { it.isNotBlank() }?.let(::JSONObject)
            }.getOrNull() ?: JSONObject()
            val prev = profilesJson.optJSONObject(platform.id)
            val pObj = JSONObject().apply {
                put("username", username.ifBlank { platform.displayName })
                if (!avatarUrl.isNullOrBlank()) put("avatarUrl", avatarUrl)
                put("enabled", true)
                put("useForSearch", prev?.optBoolean("useForSearch", false) ?: false)
                put("autoSync", prev?.optBoolean("autoSync", true) ?: true)
                put("syncLikes", prev?.optBoolean("syncLikes", true) ?: true)
                put("likedAsPlaylistOnly", prev?.optBoolean("likedAsPlaylistOnly", true) ?: true)
                put("lastSyncedAtMs", prev?.optLong("lastSyncedAtMs", 0L) ?: 0L)
                put("lastSummary", prev?.optString("lastSummary", "").orEmpty())
            }
            profilesJson.put(platform.id, pObj)
            prefs[ExternalPlatformProfilesJsonKey] = profilesJson.toString()
        }
        reloadFromDisk()
    }

    suspend fun getDecryptedCredentials(platform: ExternalPlatform): ExternalSessionCredentials? {
        val prefs = context.dataStore.data.first()
        val tokensJson = runCatching {
            prefs[ExternalPlatformTokensJsonKey]?.takeIf { it.isNotBlank() }?.let(::JSONObject)
        }.getOrNull() ?: return null
        val cipher = tokensJson.optString(platform.id, "")
        if (cipher.isBlank()) return null

        val plain = SessionCrypto.decryptOrNull(cipher)
        if (plain == null) {
            Timber.w("SessionStore: error transitorio descifrando credenciales de ${platform.id}")
            return null
        }
        return runCatching {
            val obj = JSONObject(plain)
            val primary = obj.optString("p", "")
            if (primary.isBlank()) null
            else ExternalSessionCredentials(
                primaryToken = primary,
                secondaryToken = obj.optString("s", ""),
                clientId = obj.optString("c", ""),
                userId = obj.optString("u", ""),
                countryCode = obj.optString("cc", ""),
            )
        }.getOrNull()
    }

    private suspend fun updateProfileMeta(platform: ExternalPlatform, mutate: (JSONObject) -> Unit) {
        context.dataStore.edit { prefs ->
            val profilesJson = runCatching {
                prefs[ExternalPlatformProfilesJsonKey]?.takeIf { it.isNotBlank() }?.let(::JSONObject)
            }.getOrNull() ?: JSONObject()
            val prev = profilesJson.optJSONObject(platform.id) ?: JSONObject()
            mutate(prev)
            profilesJson.put(platform.id, prev)
            prefs[ExternalPlatformProfilesJsonKey] = profilesJson.toString()
        }
        reloadFromDisk()
    }

    suspend fun setEnabled(platform: ExternalPlatform, enabled: Boolean) =
        updateProfileMeta(platform) { it.put("enabled", enabled) }

    suspend fun setUseForSearch(platform: ExternalPlatform, enabled: Boolean) =
        updateProfileMeta(platform) { it.put("useForSearch", enabled) }

    suspend fun setAutoSync(platform: ExternalPlatform, enabled: Boolean) =
        updateProfileMeta(platform) { it.put("autoSync", enabled) }

    suspend fun setSyncLikes(platform: ExternalPlatform, enabled: Boolean) =
        updateProfileMeta(platform) { it.put("syncLikes", enabled) }

    suspend fun setLikedAsPlaylistOnly(platform: ExternalPlatform, playlistOnly: Boolean) =
        updateProfileMeta(platform) { it.put("likedAsPlaylistOnly", playlistOnly) }

    suspend fun updateSyncResult(platform: ExternalPlatform, username: String?, avatarUrl: String?, summary: String) =
        updateProfileMeta(platform) { prev ->
            if (!username.isNullOrBlank()) prev.put("username", username)
            if (!avatarUrl.isNullOrBlank()) prev.put("avatarUrl", avatarUrl)
            prev.put("lastSyncedAtMs", System.currentTimeMillis())
            prev.put("lastSummary", summary)
        }

    suspend fun logout(platform: ExternalPlatform) {
        context.dataStore.edit { prefs ->
            val tokensJson = runCatching {
                prefs[ExternalPlatformTokensJsonKey]?.takeIf { it.isNotBlank() }?.let(::JSONObject)
            }.getOrNull()
            if (tokensJson != null) {
                tokensJson.remove(platform.id)
                prefs[ExternalPlatformTokensJsonKey] = tokensJson.toString()
            }
            val profilesJson = runCatching {
                prefs[ExternalPlatformProfilesJsonKey]?.takeIf { it.isNotBlank() }?.let(::JSONObject)
            }.getOrNull()
            if (profilesJson != null) {
                profilesJson.remove(platform.id)
                prefs[ExternalPlatformProfilesJsonKey] = profilesJson.toString()
            }
        }
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
        reloadFromDisk()
    }
}
