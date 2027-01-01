package com.nyxplayer.app.data

import android.content.Context
import android.os.Build
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import com.nyxplayer.app.security.NativeSecretsProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.StringReader
import java.io.StringWriter
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Properties

enum class AuthMode { BOT, PHONE }

private val Context.credentialsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "nyx_encrypted_credentials"
)

data class UserCredentials(
    val apiId: Int,
    val apiHash: String,
    val botToken: String = "",
    val allowedUserId: Long = 0L,
    val secondaryAllowedUserIds: Set<Long> = emptySet(),
    val authMode: AuthMode = AuthMode.BOT,
    val phoneNumber: String = ""
) {
    val isLockedToUser: Boolean
        get() = allowedUserId > 0L || secondaryAllowedUserIds.isNotEmpty()

    fun isUserAuthorized(senderUserId: Long): Boolean {
        if (!isLockedToUser) return true
        if (senderUserId <= 0L) return false
        return senderUserId == allowedUserId || senderUserId in secondaryAllowedUserIds
    }
}

enum class SubtitleBgStyle {
    TRANSPARENT,
    FROSTED_GLASS,
    LIQUID_GLASS,
    SOLID_DARK
}

enum class SubtitlePriority {
    EMBEDDED_FIRST,
    ONLINE_FIRST
}

data class SubtitleAppearancePrefs(
    val fontSizeSp: Float = 20f,
    val textColor: Long = 0xFFFFFFFFL,
    val bgAlpha: Float = 0.58f,
    val bgStyle: SubtitleBgStyle = SubtitleBgStyle.FROSTED_GLASS,
    val bottomPaddingDp: Float = 36f,
    val autoSelectEmbeddedSubtitles: Boolean = true,
    val autoDownloadOnlineSubtitles: Boolean = false,
    val autoSyncSubtitles: Boolean = true,
    val subtitleSourcePriority: SubtitlePriority = SubtitlePriority.EMBEDDED_FIRST,
    val preferredSubtitleLanguage: String = "en"
)

sealed interface CredentialsLoadState {
    data object Loading : CredentialsLoadState
    data object Missing : CredentialsLoadState
    data class Loaded(val credentials: UserCredentials) : CredentialsLoadState
}

class CredentialsRepository(context: Context) {

    private val appContext = context.applicationContext

    private val aead: Aead by lazy {
        AeadConfig.register()
        val keysetHandle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                AndroidKeysetManager.Builder()
                    .withSharedPref(appContext, KEYSET_NAME, TINK_PREF_FILE)
                    .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
                    .withMasterKeyUri(MASTER_KEY_URI)
                    .build()
                    .keysetHandle
            }.getOrElse {
                AndroidKeysetManager.Builder()
                    .withSharedPref(appContext, KEYSET_NAME, TINK_PREF_FILE)
                    .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
                    .build()
                    .keysetHandle
            }
        } else {
            AndroidKeysetManager.Builder()
                .withSharedPref(appContext, KEYSET_NAME, TINK_PREF_FILE)
                .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
                .build()
                .keysetHandle
        }
        keysetHandle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    suspend fun seedPersonalCredentialsIfMissing() {
        val apiId = runCatching { NativeSecretsProvider.getTelegramApiId().trim().toIntOrNull() ?: 0 }
            .getOrDefault(0)
        val apiHash = runCatching { NativeSecretsProvider.getTelegramApiHash().trim() }
            .getOrDefault("")
        val botToken = runCatching { NativeSecretsProvider.getTelegramBotToken().trim() }
            .getOrDefault("")
        val legacyBotToken = runCatching { NativeSecretsProvider.getTelegramLegacyBotToken().trim() }
            .getOrDefault("")
        val allowedUserId = runCatching { NativeSecretsProvider.getTelegramAllowedUserId().trim().toLongOrNull() ?: 0L }
            .getOrDefault(0L)

        if (apiId <= 0 || apiHash.isBlank() || botToken.isBlank()) {
            return
        }

        val prefs = appContext.credentialsDataStore.data.firstOrNull()
        val existing = prefs?.get(KEY_CREDENTIALS_BLOB)
        val decoded = existing?.takeIf { it.isNotBlank() }?.let { decryptCredentials(it) }
        if (decoded == null) {
            saveCredentials(
                UserCredentials(
                    apiId = apiId,
                    apiHash = apiHash,
                    botToken = botToken,
                    allowedUserId = allowedUserId,
                    authMode = AuthMode.BOT
                )
            )
        } else if (
            legacyBotToken.isNotBlank() &&
            decoded.authMode == AuthMode.BOT &&
            decoded.botToken == legacyBotToken
        ) {
            saveCredentials(decoded.copy(botToken = botToken))
        }
    }

    val credentialsFlow: Flow<UserCredentials?> = appContext.credentialsDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val encoded = preferences[KEY_CREDENTIALS_BLOB] ?: return@map null
            decryptCredentials(encoded)
        }

    val credentialsLoadStateFlow: Flow<CredentialsLoadState> = credentialsFlow.map { creds ->
        if (creds != null) {
            CredentialsLoadState.Loaded(creds)
        } else {
            CredentialsLoadState.Missing
        }
    }

    val batteryBannerDismissedFlow: Flow<Boolean> = appContext.credentialsDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            preferences[KEY_BATTERY_BANNER_DISMISSED] ?: false
        }

    suspend fun setBatteryBannerDismissed(dismissed: Boolean) {
        appContext.credentialsDataStore.edit { preferences ->
            preferences[KEY_BATTERY_BANNER_DISMISSED] = dismissed
        }
    }

    val libraryFolderUriFlow: Flow<String?> = appContext.credentialsDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            preferences[KEY_LIBRARY_FOLDER_URI]?.takeIf { it.isNotBlank() }
        }

    suspend fun setLibraryFolderUri(uriString: String?) {
        appContext.credentialsDataStore.edit { preferences ->
            if (uriString.isNullOrBlank()) {
                preferences.remove(KEY_LIBRARY_FOLDER_URI)
            } else {
                preferences[KEY_LIBRARY_FOLDER_URI] = uriString
            }
        }
    }

    val autoClearWatchedStreamsFlow: Flow<Boolean> = appContext.credentialsDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            preferences[KEY_AUTO_CLEAR_WATCHED_STREAMS] ?: true
        }

    suspend fun setAutoClearWatchedStreams(enabled: Boolean) {
        appContext.credentialsDataStore.edit { preferences ->
            preferences[KEY_AUTO_CLEAR_WATCHED_STREAMS] = enabled
        }
    }

    val subtitleAppearanceFlow: Flow<SubtitleAppearancePrefs> = appContext.credentialsDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val style = preferences[KEY_SUBTITLE_BG_STYLE]?.let { raw ->
                runCatching { SubtitleBgStyle.valueOf(raw) }.getOrNull()
            } ?: SubtitleBgStyle.FROSTED_GLASS
            val prefLang = preferences[KEY_PREFERRED_SUBTITLE_LANG]?.takeIf {
                it == "en" || it == "ml" || it == "hi"
            } ?: "en"
            val priority = preferences[KEY_SUBTITLE_SOURCE_PRIORITY]?.let { raw ->
                runCatching { SubtitlePriority.valueOf(raw) }.getOrNull()
            } ?: SubtitlePriority.EMBEDDED_FIRST
            SubtitleAppearancePrefs(
                fontSizeSp = (preferences[KEY_SUBTITLE_FONT_SIZE_SP] ?: 20f).coerceIn(12f, 40f),
                textColor = preferences[KEY_SUBTITLE_TEXT_COLOR] ?: 0xFFFFFFFFL,
                bgAlpha = (preferences[KEY_SUBTITLE_BG_ALPHA] ?: 0.58f).coerceIn(0f, 1f),
                bgStyle = style,
                bottomPaddingDp = (preferences[KEY_SUBTITLE_BOTTOM_PADDING_DP] ?: 36f).coerceIn(12f, 140f),
                autoSelectEmbeddedSubtitles = preferences[KEY_AUTO_SELECT_EMBEDDED_SUBTITLES] ?: true,
                autoDownloadOnlineSubtitles = preferences[KEY_AUTO_DOWNLOAD_ONLINE_SUBTITLES] ?: false,
                autoSyncSubtitles = preferences[KEY_AUTO_SYNC_SUBTITLES] ?: true,
                subtitleSourcePriority = priority,
                preferredSubtitleLanguage = prefLang
            )
        }

    suspend fun setSubtitleBottomPaddingDp(dp: Float) {
        appContext.credentialsDataStore.edit { preferences ->
            preferences[KEY_SUBTITLE_BOTTOM_PADDING_DP] = dp.coerceIn(12f, 140f)
        }
    }

    suspend fun resetSubtitleAppearanceDefaults() {
        appContext.credentialsDataStore.edit { preferences ->
            preferences[KEY_SUBTITLE_FONT_SIZE_SP] = 20f
            preferences[KEY_SUBTITLE_TEXT_COLOR] = 0xFFFFFFFFL
            preferences[KEY_SUBTITLE_BG_STYLE] = SubtitleBgStyle.FROSTED_GLASS.name
            preferences[KEY_SUBTITLE_BG_ALPHA] = 0.58f
            preferences[KEY_SUBTITLE_BOTTOM_PADDING_DP] = 36f
        }
    }

    suspend fun setAutoSelectEmbeddedSubtitles(enabled: Boolean) {
        appContext.credentialsDataStore.edit { preferences ->
            preferences[KEY_AUTO_SELECT_EMBEDDED_SUBTITLES] = enabled
        }
    }

    suspend fun setAutoDownloadOnlineSubtitles(enabled: Boolean) {
        appContext.credentialsDataStore.edit { preferences ->
            preferences[KEY_AUTO_DOWNLOAD_ONLINE_SUBTITLES] = enabled
        }
    }

    suspend fun setAutoSyncSubtitles(enabled: Boolean) {
        appContext.credentialsDataStore.edit { preferences ->
            preferences[KEY_AUTO_SYNC_SUBTITLES] = enabled
        }
    }

    suspend fun setSubtitleSourcePriority(priority: SubtitlePriority) {
        appContext.credentialsDataStore.edit { preferences ->
            preferences[KEY_SUBTITLE_SOURCE_PRIORITY] = priority.name
        }
    }

    suspend fun setPreferredSubtitleLanguage(langCode: String) {
        val normalized = when (langCode.lowercase()) {
            "ml", "mal" -> "ml"
            "hi", "hin" -> "hi"
            else -> "en"
        }
        appContext.credentialsDataStore.edit { preferences ->
            preferences[KEY_PREFERRED_SUBTITLE_LANG] = normalized
        }
    }

    suspend fun setSubtitleBgStyle(style: SubtitleBgStyle) {
        appContext.credentialsDataStore.edit { preferences ->
            preferences[KEY_SUBTITLE_BG_STYLE] = style.name
            preferences[KEY_SUBTITLE_BG_ALPHA] = when (style) {
                SubtitleBgStyle.TRANSPARENT -> 0.0f
                SubtitleBgStyle.FROSTED_GLASS -> 0.58f
                SubtitleBgStyle.LIQUID_GLASS -> 0.52f
                SubtitleBgStyle.SOLID_DARK -> 0.84f
            }
        }
    }

    suspend fun setSubtitleFontSizeSp(sizeSp: Float) {
        appContext.credentialsDataStore.edit { preferences ->
            preferences[KEY_SUBTITLE_FONT_SIZE_SP] = sizeSp.coerceIn(12f, 40f)
        }
    }

    suspend fun setSubtitleTextColor(colorArgb: Long) {
        appContext.credentialsDataStore.edit { preferences ->
            preferences[KEY_SUBTITLE_TEXT_COLOR] = colorArgb
        }
    }

    suspend fun setSubtitleBgAlpha(alpha: Float) {
        appContext.credentialsDataStore.edit { preferences ->
            preferences[KEY_SUBTITLE_BG_ALPHA] = alpha.coerceIn(0f, 1f)
        }
    }

    val favoriteKeysFlow: Flow<Set<String>> = appContext.credentialsDataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> prefs[KEY_FAVORITE_KEYS] ?: emptySet() }

    suspend fun toggleFavorite(key: String) {
        appContext.credentialsDataStore.edit { prefs ->
            val current = prefs[KEY_FAVORITE_KEYS] ?: emptySet()
            prefs[KEY_FAVORITE_KEYS] = if (key in current) current - key else current + key
        }
    }

    val watchedKeysFlow: Flow<Set<String>> = appContext.credentialsDataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> prefs[KEY_WATCHED_KEYS] ?: emptySet() }

    suspend fun toggleWatched(key: String) {
        appContext.credentialsDataStore.edit { prefs ->
            val current = prefs[KEY_WATCHED_KEYS] ?: emptySet()
            prefs[KEY_WATCHED_KEYS] = if (key in current) current - key else current + key
        }
    }

    suspend fun setWatched(key: String, watched: Boolean) {
        appContext.credentialsDataStore.edit { prefs ->
            val current = prefs[KEY_WATCHED_KEYS] ?: emptySet()
            prefs[KEY_WATCHED_KEYS] = if (watched) current + key else current - key
        }
    }

    val liquidGlassEnabledFlow: Flow<Boolean> = appContext.credentialsDataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> prefs[KEY_LIQUID_GLASS_ENABLED] ?: false }

    suspend fun setLiquidGlassEnabled(enabled: Boolean) {
        appContext.credentialsDataStore.edit { prefs ->
            prefs[KEY_LIQUID_GLASS_ENABLED] = enabled
        }
    }

    suspend fun saveCredentials(credentials: UserCredentials) {
        val encoded = withContext(Dispatchers.IO) {
            val plaintext = serializeCredentials(credentials).toByteArray(Charsets.UTF_8)
            val ciphertext = aead.encrypt(plaintext, ASSOCIATED_DATA)
            Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        }
        appContext.credentialsDataStore.edit { preferences ->
            preferences[KEY_CREDENTIALS_BLOB] = encoded
        }
    }

    suspend fun clearCredentials() {
        appContext.credentialsDataStore.edit { preferences ->
            preferences.remove(KEY_CREDENTIALS_BLOB)
        }
    }

    suspend fun getOrCreateTdlibDbKey(): ByteArray = withContext(Dispatchers.IO) {
        var existingEncoded: String? = null
        appContext.credentialsDataStore.edit { prefs ->
            existingEncoded = prefs[KEY_TDLIB_DB_KEY]
        }
        existingEncoded?.let { encoded ->
            runCatching {
                val cipher = Base64.decode(encoded, Base64.NO_WRAP)
                val plain = aead.decrypt(cipher, DB_KEY_ASSOCIATED_DATA)
                if (plain.size == 32) return@withContext plain
            }
        }
        val rawKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val encrypted = Base64.encodeToString(aead.encrypt(rawKey, DB_KEY_ASSOCIATED_DATA), Base64.NO_WRAP)
        appContext.credentialsDataStore.edit { prefs ->
            prefs[KEY_TDLIB_DB_KEY] = encrypted
        }
        rawKey
    }

    private fun decryptCredentials(encoded: String): UserCredentials? {
        return try {
            val ciphertext = Base64.decode(encoded, Base64.NO_WRAP)
            val plaintext = aead.decrypt(ciphertext, ASSOCIATED_DATA)
            deserializeCredentials(plaintext.toString(Charsets.UTF_8))
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    companion object {
        private const val KEYSET_NAME = "nyx_credentials_keyset"
        private const val TINK_PREF_FILE = "nyx_tink_keyset_prefs"
        private const val MASTER_KEY_URI = "android-keystore://nyx_credentials_master_key"
        private val ASSOCIATED_DATA = "nyxplayer_credentials_v1".toByteArray(Charsets.UTF_8)
        private val DB_KEY_ASSOCIATED_DATA = "nyxplayer_tdlib_db_key_v1".toByteArray(Charsets.UTF_8)
        private val KEY_CREDENTIALS_BLOB = stringPreferencesKey("credentials_blob")
        private val KEY_TDLIB_DB_KEY = stringPreferencesKey("tdlib_db_key_blob")
        private val KEY_BATTERY_BANNER_DISMISSED = booleanPreferencesKey("battery_banner_dismissed")
        private val KEY_LIBRARY_FOLDER_URI = stringPreferencesKey("library_folder_uri")
        private val KEY_AUTO_CLEAR_WATCHED_STREAMS = booleanPreferencesKey("auto_clear_watched_streams")
        private val KEY_SUBTITLE_FONT_SIZE_SP = floatPreferencesKey("subtitle_font_size_sp")
        private val KEY_SUBTITLE_TEXT_COLOR = longPreferencesKey("subtitle_text_color")
        private val KEY_SUBTITLE_BG_ALPHA = floatPreferencesKey("subtitle_bg_alpha")
        private val KEY_SUBTITLE_BG_STYLE = stringPreferencesKey("subtitle_bg_style")
        private val KEY_SUBTITLE_BOTTOM_PADDING_DP = floatPreferencesKey("subtitle_bottom_padding_dp")
        private val KEY_AUTO_SELECT_EMBEDDED_SUBTITLES = booleanPreferencesKey("auto_select_embedded_subtitles")
        private val KEY_AUTO_DOWNLOAD_ONLINE_SUBTITLES = booleanPreferencesKey("auto_download_online_subtitles")
        private val KEY_AUTO_SYNC_SUBTITLES = booleanPreferencesKey("auto_sync_subtitles")
        private val KEY_SUBTITLE_SOURCE_PRIORITY = stringPreferencesKey("subtitle_source_priority")
        private val KEY_PREFERRED_SUBTITLE_LANG = stringPreferencesKey("preferred_subtitle_language")
        private val KEY_FAVORITE_KEYS = stringSetPreferencesKey("favorite_keys")
        private val KEY_WATCHED_KEYS = stringSetPreferencesKey("watched_keys")
        private val KEY_LIQUID_GLASS_ENABLED = booleanPreferencesKey("liquid_glass_enabled")

        internal fun serializeCredentials(credentials: UserCredentials): String {
            val props = Properties().apply {
                setProperty("apiId", credentials.apiId.toString())
                setProperty("apiHash", credentials.apiHash)
                setProperty("botToken", credentials.botToken)
                setProperty("allowedUserId", credentials.allowedUserId.toString())
                setProperty(
                    "secondaryAllowedUserIds",
                    credentials.secondaryAllowedUserIds.filter { it > 0L }.joinToString(",")
                )
                setProperty("authMode", credentials.authMode.name)
                setProperty("phoneNumber", credentials.phoneNumber)
            }
            return StringWriter().use { writer ->
                props.store(writer, null)
                writer.toString()
            }
        }

        internal fun deserializeCredentials(serialized: String): UserCredentials? {
            return try {
                val props = Properties().apply {
                    load(StringReader(serialized))
                }
                val apiId = props.getProperty("apiId")?.toIntOrNull() ?: 0
                val apiHash = props.getProperty("apiHash").orEmpty()
                val botToken = props.getProperty("botToken").orEmpty()
                val allowedUserId = props.getProperty("allowedUserId")?.toLongOrNull() ?: 0L
                val secondaryIds = props.getProperty("secondaryAllowedUserIds")
                    ?.split(',')
                    ?.mapNotNull { it.trim().toLongOrNull() }
                    ?.filter { it > 0L }
                    ?.toSet()
                    ?: emptySet()
                val authMode = runCatching {
                    AuthMode.valueOf(props.getProperty("authMode") ?: AuthMode.BOT.name)
                }.getOrDefault(AuthMode.BOT)
                val phoneNumber = props.getProperty("phoneNumber").orEmpty()
                val hasValidSecret = when (authMode) {
                    AuthMode.BOT -> botToken.isNotBlank()
                    AuthMode.PHONE -> phoneNumber.isNotBlank()
                }
                if (apiId <= 0 || apiHash.isBlank() || !hasValidSecret) {
                    null
                } else {
                    UserCredentials(
                        apiId = apiId,
                        apiHash = apiHash,
                        botToken = botToken,
                        allowedUserId = allowedUserId,
                        secondaryAllowedUserIds = secondaryIds,
                        authMode = authMode,
                        phoneNumber = phoneNumber
                    )
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}
