#include <jni.h>
#include <string>
#include <cstdint>
#include <cstring>
#include <atomic>

#ifndef NYX_XOR_MASK
#define NYX_XOR_MASK 0x5A
#endif

#ifndef NYX_TMDB_LEN
#define NYX_TMDB_LEN 0
#endif

#ifndef NYX_FANART_LEN
#define NYX_FANART_LEN 0
#endif

#ifndef NYX_TG_API_ID_LEN
#define NYX_TG_API_ID_LEN 0
#endif

#ifndef NYX_TG_API_HASH_LEN
#define NYX_TG_API_HASH_LEN 0
#endif

#ifndef NYX_TG_BOT_TOKEN_LEN
#define NYX_TG_BOT_TOKEN_LEN 0
#endif

#ifndef NYX_TG_LEGACY_BOT_TOKEN_LEN
#define NYX_TG_LEGACY_BOT_TOKEN_LEN 0
#endif

#ifndef NYX_TG_ALLOWED_USER_ID_LEN
#define NYX_TG_ALLOWED_USER_ID_LEN 0
#endif

#ifndef NYX_IS_RELEASE
#define NYX_IS_RELEASE 0
#endif

#ifndef NYX_RELEASE_CERT_SHA256
#define NYX_RELEASE_CERT_SHA256 ""
#endif

namespace {

std::atomic<int> gIntegrityState{-1}; // -1 = unchecked, 0 = failed, 1 = passed

bool constantTimeEquals(const std::string& a, const std::string& b) {
    if (a.size() != b.size() || a.empty()) {
        return false;
    }
    uint8_t diff = 0;
    for (size_t i = 0; i < a.size(); ++i) {
        diff |= static_cast<uint8_t>(a[i] ^ b[i]);
    }
    return diff == 0;
}

jobject getApplicationContext(JNIEnv* env) {
    jclass activityThreadClass = env->FindClass("android/app/ActivityThread");
    if (!activityThreadClass || env->ExceptionCheck()) {
        env->ExceptionClear();
        return nullptr;
    }
    jmethodID currentAppMethod = env->GetStaticMethodID(
            activityThreadClass,
            "currentApplication",
            "()Landroid/app/Application;"
    );
    if (!currentAppMethod || env->ExceptionCheck()) {
        env->ExceptionClear();
        env->DeleteLocalRef(activityThreadClass);
        return nullptr;
    }
    jobject appObj = env->CallStaticObjectMethod(activityThreadClass, currentAppMethod);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        appObj = nullptr;
    }
    env->DeleteLocalRef(activityThreadClass);
    return appObj;
}

bool verifyContextIntegrity(JNIEnv* env, jobject context) {
#if NYX_IS_RELEASE == 0
    (void) env;
    (void) context;
    return true;
#else
    if (!context) {
        return false;
    }
    jclass guardClass = env->FindClass("com/nyxplayer/app/security/SecurityGuard");
    if (!guardClass || env->ExceptionCheck()) {
        env->ExceptionClear();
        return false;
    }

    jmethodID isDebugMethod = env->GetStaticMethodID(
            guardClass,
            "isAppDebuggable",
            "(Landroid/content/Context;)Z"
    );
    if (!isDebugMethod || env->ExceptionCheck()) {
        env->ExceptionClear();
        env->DeleteLocalRef(guardClass);
        return false;
    }

    jboolean isDebuggable = env->CallStaticBooleanMethod(guardClass, isDebugMethod, context);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        env->DeleteLocalRef(guardClass);
        return false;
    }
    if (isDebuggable == JNI_TRUE) {
        env->DeleteLocalRef(guardClass);
        return false;
    }

    const std::string expectedSha(NYX_RELEASE_CERT_SHA256);
    if (!expectedSha.empty()) {
        jmethodID shaMethod = env->GetStaticMethodID(
                guardClass,
                "getSigningCertSha256Hex",
                "(Landroid/content/Context;)Ljava/lang/String;"
        );
        if (!shaMethod || env->ExceptionCheck()) {
            env->ExceptionClear();
            env->DeleteLocalRef(guardClass);
            return false;
        }
        auto actualShaObj = static_cast<jstring>(
                env->CallStaticObjectMethod(guardClass, shaMethod, context)
        );
        if (env->ExceptionCheck() || !actualShaObj) {
            env->ExceptionClear();
            env->DeleteLocalRef(guardClass);
            return false;
        }
        const char* chars = env->GetStringUTFChars(actualShaObj, nullptr);
        std::string actualSha = chars ? std::string(chars) : "";
        if (chars) {
            env->ReleaseStringUTFChars(actualShaObj, chars);
        }
        env->DeleteLocalRef(actualShaObj);
        env->DeleteLocalRef(guardClass);
        return constantTimeEquals(actualSha, expectedSha);
    }

    env->DeleteLocalRef(guardClass);
    return true;
#endif
}

bool ensureIntegrity(JNIEnv* env) {
    const int cached = gIntegrityState.load(std::memory_order_acquire);
    if (cached == 1) {
        return true;
    }
    if (cached == 0) {
        return false;
    }
#if NYX_IS_RELEASE == 0
    gIntegrityState.store(1, std::memory_order_release);
    return true;
#else
    jobject appCtx = getApplicationContext(env);
    if (!appCtx) {
        return false;
    }
    const bool ok = verifyContextIntegrity(env, appCtx);
    env->DeleteLocalRef(appCtx);
    gIntegrityState.store(ok ? 1 : 0, std::memory_order_release);
    return ok;
#endif
}

std::string decodeXorBytes(const uint8_t* data, size_t len, uint8_t baseMask) {
    if (len == 0) {
        return "";
    }
    std::string out;
    out.resize(len);
    for (size_t i = 0; i < len; ++i) {
        const uint8_t mask = static_cast<uint8_t>((baseMask + (i * 17u)) & 0xFFu);
        out[i] = static_cast<char>(data[i] ^ mask);
    }
    return out;
}

} // namespace

extern "C" {

__attribute__((visibility("default")))
JNIEXPORT jboolean JNICALL
Java_com_nyxplayer_app_security_NativeSecretsProvider_verifyIntegrity(
        JNIEnv* env,
        jobject /* thiz */,
        jobject context) {
    const bool ok = verifyContextIntegrity(env, context);
    gIntegrityState.store(ok ? 1 : 0, std::memory_order_release);
    return ok ? JNI_TRUE : JNI_FALSE;
}

__attribute__((visibility("default")))
JNIEXPORT jstring JNICALL
Java_com_nyxplayer_app_security_NativeSecretsProvider_getTmdbApiKey(
        JNIEnv* env,
        jobject /* thiz */) {
    if (!ensureIntegrity(env)) {
        return env->NewStringUTF("");
    }
#if NYX_TMDB_LEN > 0 && defined(NYX_TMDB_BYTES)
    const uint8_t bytes[] = { NYX_TMDB_BYTES };
    const std::string key = decodeXorBytes(bytes, static_cast<size_t>(NYX_TMDB_LEN), static_cast<uint8_t>(NYX_XOR_MASK));
    return env->NewStringUTF(key.c_str());
#else
    return env->NewStringUTF("");
#endif
}

__attribute__((visibility("default")))
JNIEXPORT jstring JNICALL
Java_com_nyxplayer_app_security_NativeSecretsProvider_getFanartApiKey(
        JNIEnv* env,
        jobject /* thiz */) {
    if (!ensureIntegrity(env)) {
        return env->NewStringUTF("");
    }
#if NYX_FANART_LEN > 0 && defined(NYX_FANART_BYTES)
    const uint8_t bytes[] = { NYX_FANART_BYTES };
    const std::string key = decodeXorBytes(bytes, static_cast<size_t>(NYX_FANART_LEN), static_cast<uint8_t>(NYX_XOR_MASK));
    return env->NewStringUTF(key.c_str());
#else
    return env->NewStringUTF("");
#endif
}

__attribute__((visibility("default")))
JNIEXPORT jstring JNICALL
Java_com_nyxplayer_app_security_NativeSecretsProvider_getTelegramApiId(
        JNIEnv* env,
        jobject /* thiz */) {
    if (!ensureIntegrity(env)) {
        return env->NewStringUTF("");
    }
#if NYX_TG_API_ID_LEN > 0 && defined(NYX_TG_API_ID_BYTES)
    const uint8_t bytes[] = { NYX_TG_API_ID_BYTES };
    const std::string val = decodeXorBytes(bytes, static_cast<size_t>(NYX_TG_API_ID_LEN), static_cast<uint8_t>(NYX_XOR_MASK));
    return env->NewStringUTF(val.c_str());
#else
    return env->NewStringUTF("");
#endif
}

__attribute__((visibility("default")))
JNIEXPORT jstring JNICALL
Java_com_nyxplayer_app_security_NativeSecretsProvider_getTelegramApiHash(
        JNIEnv* env,
        jobject /* thiz */) {
    if (!ensureIntegrity(env)) {
        return env->NewStringUTF("");
    }
#if NYX_TG_API_HASH_LEN > 0 && defined(NYX_TG_API_HASH_BYTES)
    const uint8_t bytes[] = { NYX_TG_API_HASH_BYTES };
    const std::string val = decodeXorBytes(bytes, static_cast<size_t>(NYX_TG_API_HASH_LEN), static_cast<uint8_t>(NYX_XOR_MASK));
    return env->NewStringUTF(val.c_str());
#else
    return env->NewStringUTF("");
#endif
}

__attribute__((visibility("default")))
JNIEXPORT jstring JNICALL
Java_com_nyxplayer_app_security_NativeSecretsProvider_getTelegramBotToken(
        JNIEnv* env,
        jobject /* thiz */) {
    if (!ensureIntegrity(env)) {
        return env->NewStringUTF("");
    }
#if NYX_TG_BOT_TOKEN_LEN > 0 && defined(NYX_TG_BOT_TOKEN_BYTES)
    const uint8_t bytes[] = { NYX_TG_BOT_TOKEN_BYTES };
    const std::string val = decodeXorBytes(bytes, static_cast<size_t>(NYX_TG_BOT_TOKEN_LEN), static_cast<uint8_t>(NYX_XOR_MASK));
    return env->NewStringUTF(val.c_str());
#else
    return env->NewStringUTF("");
#endif
}

__attribute__((visibility("default")))
JNIEXPORT jstring JNICALL
Java_com_nyxplayer_app_security_NativeSecretsProvider_getTelegramLegacyBotToken(
        JNIEnv* env,
        jobject /* thiz */) {
    if (!ensureIntegrity(env)) {
        return env->NewStringUTF("");
    }
#if NYX_TG_LEGACY_BOT_TOKEN_LEN > 0 && defined(NYX_TG_LEGACY_BOT_TOKEN_BYTES)
    const uint8_t bytes[] = { NYX_TG_LEGACY_BOT_TOKEN_BYTES };
    const std::string val = decodeXorBytes(bytes, static_cast<size_t>(NYX_TG_LEGACY_BOT_TOKEN_LEN), static_cast<uint8_t>(NYX_XOR_MASK));
    return env->NewStringUTF(val.c_str());
#else
    return env->NewStringUTF("");
#endif
}

__attribute__((visibility("default")))
JNIEXPORT jstring JNICALL
Java_com_nyxplayer_app_security_NativeSecretsProvider_getTelegramAllowedUserId(
        JNIEnv* env,
        jobject /* thiz */) {
    if (!ensureIntegrity(env)) {
        return env->NewStringUTF("");
    }
#if NYX_TG_ALLOWED_USER_ID_LEN > 0 && defined(NYX_TG_ALLOWED_USER_ID_BYTES)
    const uint8_t bytes[] = { NYX_TG_ALLOWED_USER_ID_BYTES };
    const std::string val = decodeXorBytes(bytes, static_cast<size_t>(NYX_TG_ALLOWED_USER_ID_LEN), static_cast<uint8_t>(NYX_XOR_MASK));
    return env->NewStringUTF(val.c_str());
#else
    return env->NewStringUTF("");
#endif
}

} // extern "C"
