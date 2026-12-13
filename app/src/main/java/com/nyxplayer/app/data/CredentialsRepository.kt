package com.nyxplayer.app.data

import android.content.Context
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.StringReader
import java.io.StringWriter
import java.security.GeneralSecurityException
import java.util.Properties

private val Context.credentialsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "nyx_encrypted_credentials"
)

data class UserCredentials(
    val apiId: Int,
    val apiHash: String,
    val botToken: String,
    val allowedUserId: Long = 0L,
    val secondaryAllowedUserIds: Set<Long> = emptySet(),
    val fanartApiKey: String = "",
    val tmdbApiKey: String = ""
) {
    val isLockedToUser: Boolean
        get() = allowedUserId > 0L || secondaryAllowedUserIds.isNotEmpty()

    fun isUserAuthorized(senderUserId: Long): Boolean {
        if (!isLockedToUser) return true
        if (senderUserId <= 0L) return false
        return senderUserId == allowedUserId || senderUserId in secondaryAllowedUserIds
    }
}

sealed interface CredentialsLoadState {
    data object Loading : CredentialsLoadState
    data object Missing : CredentialsLoadState
    data class Loaded(val credentials: UserCredentials) : CredentialsLoadState
}

class CredentialsRepository(context: Context) {

    private val appContext = context.applicationContext

    private val aead: Aead by lazy {
        AeadConfig.register()
        AndroidKeysetManager.Builder()
            .withSharedPref(appContext, KEYSET_NAME, TINK_PREF_FILE)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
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
        private val KEY_CREDENTIALS_BLOB = stringPreferencesKey("credentials_blob")
        private val KEY_BATTERY_BANNER_DISMISSED = booleanPreferencesKey("battery_banner_dismissed")
        private val KEY_LIBRARY_FOLDER_URI = stringPreferencesKey("library_folder_uri")
        private val KEY_AUTO_CLEAR_WATCHED_STREAMS = booleanPreferencesKey("auto_clear_watched_streams")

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
                setProperty("fanartApiKey", credentials.fanartApiKey)
                setProperty("tmdbApiKey", credentials.tmdbApiKey)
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
                val fanartApiKey = props.getProperty("fanartApiKey").orEmpty()
                val tmdbApiKey = props.getProperty("tmdbApiKey").orEmpty()
                if (apiId <= 0 || apiHash.isBlank() || botToken.isBlank()) {
                    null
                } else {
                    UserCredentials(
                        apiId = apiId,
                        apiHash = apiHash,
                        botToken = botToken,
                        allowedUserId = allowedUserId,
                        secondaryAllowedUserIds = secondaryIds,
                        fanartApiKey = fanartApiKey,
                        tmdbApiKey = tmdbApiKey
                    )
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}
