package com.nyxplayer.app.security

import android.content.Context

object NativeSecretsProvider {
    init {
        runCatching {
            System.loadLibrary("nyxsecrets")
        }
    }

    external fun verifyIntegrity(context: Context): Boolean
    external fun getTmdbApiKey(): String
    external fun getFanartApiKey(): String
    external fun getTelegramApiId(): String
    external fun getTelegramApiHash(): String
    external fun getTelegramBotToken(): String
    external fun getTelegramLegacyBotToken(): String
    external fun getTelegramAllowedUserId(): String
}
