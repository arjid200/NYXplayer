import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val secretsPropertiesFile = rootProject.file("secrets.properties")
val secretsProperties = Properties().apply {
    if (secretsPropertiesFile.exists()) {
        secretsPropertiesFile.inputStream().use(::load)
    }
}

fun xorEncodeToCArray(secret: String, baseMask: Int): String {
    if (secret.isEmpty()) return "0x00"
    return secret.toByteArray(Charsets.UTF_8)
        .mapIndexed { idx, b ->
            val mask = (baseMask + idx * 17) and 0xFF
            val enc = (b.toInt() and 0xFF) xor mask
            "0x" + enc.toString(16).padStart(2, '0')
        }
        .joinToString(",")
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use(::load)
    }
}

fun gitVersionCode(): Int {
    return runCatching {
        providers.exec {
            commandLine("git", "rev-list", "--count", "HEAD")
        }.standardOutput.asText.get().trim().toInt()
    }.getOrDefault(1).coerceAtLeast(1)
}

fun gitVersionName(): String {
    return runCatching {
        val raw = providers.exec {
            commandLine("git", "describe", "--tags", "--always")
        }.standardOutput.asText.get().trim()
        raw.removePrefix("v").ifBlank { "1.0.0" }
    }.getOrDefault("1.0.0")
}

android {
    namespace = "com.nyxplayer.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.nyxplayer.app"
        minSdk = 24
        targetSdk = 34
        multiDexEnabled = true
        versionCode = gitVersionCode().coerceAtLeast(1)
        versionName = "1.0.0"

        ndk {
            abiFilters += listOf("armeabi-v7a", "arm64-v8a")
        }

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        fun readSecret(key: String): String =
            (secretsProperties.getProperty(key) ?: System.getenv(key)).orEmpty().trim()

        val tmdbSecret = readSecret("TMDB_API_KEY")
        val fanartSecret = readSecret("FANART_API_KEY")
        val tgApiIdSecret = readSecret("TELEGRAM_API_ID")
        val tgApiHashSecret = readSecret("TELEGRAM_API_HASH")
        val tgBotTokenSecret = readSecret("TELEGRAM_BOT_TOKEN")
        val tgLegacyBotTokenSecret = readSecret("TELEGRAM_LEGACY_BOT_TOKEN")
        val tgAllowedUserIdSecret = readSecret("TELEGRAM_ALLOWED_USER_ID")
        val releaseCertSha256 = (keystoreProperties.getProperty("releaseCertSha256")
            ?: System.getenv("NYX_RELEASE_CERT_SHA256")).orEmpty()
            .replace(":", "")
            .replace(" ", "")
            .trim()
            .uppercase()
        val xorMask = 0x5A
        externalNativeBuild {
            cmake {
                arguments(
                    "-DNYX_XOR_MASK=$xorMask",
                    "-DNYX_TMDB_LEN=${tmdbSecret.toByteArray(Charsets.UTF_8).size}",
                    "-DNYX_FANART_LEN=${fanartSecret.toByteArray(Charsets.UTF_8).size}",
                    "-DNYX_TMDB_BYTES=${xorEncodeToCArray(tmdbSecret, xorMask)}",
                    "-DNYX_FANART_BYTES=${xorEncodeToCArray(fanartSecret, xorMask)}",
                    "-DNYX_TG_API_ID_LEN=${tgApiIdSecret.toByteArray(Charsets.UTF_8).size}",
                    "-DNYX_TG_API_HASH_LEN=${tgApiHashSecret.toByteArray(Charsets.UTF_8).size}",
                    "-DNYX_TG_BOT_TOKEN_LEN=${tgBotTokenSecret.toByteArray(Charsets.UTF_8).size}",
                    "-DNYX_TG_LEGACY_BOT_TOKEN_LEN=${tgLegacyBotTokenSecret.toByteArray(Charsets.UTF_8).size}",
                    "-DNYX_TG_ALLOWED_USER_ID_LEN=${tgAllowedUserIdSecret.toByteArray(Charsets.UTF_8).size}",
                    "-DNYX_TG_API_ID_BYTES=${xorEncodeToCArray(tgApiIdSecret, xorMask)}",
                    "-DNYX_TG_API_HASH_BYTES=${xorEncodeToCArray(tgApiHashSecret, xorMask)}",
                    "-DNYX_TG_BOT_TOKEN_BYTES=${xorEncodeToCArray(tgBotTokenSecret, xorMask)}",
                    "-DNYX_TG_LEGACY_BOT_TOKEN_BYTES=${xorEncodeToCArray(tgLegacyBotTokenSecret, xorMask)}",
                    "-DNYX_TG_ALLOWED_USER_ID_BYTES=${xorEncodeToCArray(tgAllowedUserIdSecret, xorMask)}",
                    "-DNYX_IS_RELEASE=0",
                    "-DNYX_RELEASE_CERT_SHA256=$releaseCertSha256"
                )
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    signingConfigs {
        create("release") {
            val storePath = keystoreProperties.getProperty("storeFile")
                ?: System.getenv("NYX_KEYSTORE_PATH")
            val storePwd = keystoreProperties.getProperty("storePassword")
                ?: System.getenv("NYX_KEYSTORE_PASSWORD")
            val keyAliasVal = keystoreProperties.getProperty("keyAlias")
                ?: System.getenv("NYX_KEY_ALIAS")
            val keyPwd = keystoreProperties.getProperty("keyPassword")
                ?: System.getenv("NYX_KEY_PASSWORD")
            if (!storePath.isNullOrBlank() && !storePwd.isNullOrBlank() &&
                !keyAliasVal.isNullOrBlank() && !keyPwd.isNullOrBlank()
            ) {
                storeFile = rootProject.file(storePath)
                storePassword = storePwd
                keyAlias = keyAliasVal
                keyPassword = keyPwd
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            isJniDebuggable = false
            externalNativeBuild {
                cmake {
                    arguments("-DNYX_IS_RELEASE=1")
                }
            }
            val relSigning = signingConfigs.getByName("release")
            signingConfig = if (relSigning.storeFile != null) {
                relSigning
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    // Generate a single universal APK containing all ABIs (arm64-v8a, armeabi-v7a, x86_64, x86).
    splits {
        abi {
            isEnable = false
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:4.12.0")

    // Prebuilt TDLib (no C++ source compilation)
    implementation(libs.tdlib.core)
    implementation(libs.tdlib.ktx)

    // Media3 1.8.0 (minSdk 21/22 compatible) + NextLib FFmpeg video & audio decoders
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.datasource)
    implementation("io.github.anilbeesetti:nextlib-media3ext:1.8.0-0.9.0") {
        exclude(group = "androidx.media3")
        exclude(group = "androidx.annotation")
    }

    // Background & persistence & encryption
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.tink.android)
    implementation(libs.kotlinx.coroutines.android)
    implementation("androidx.tvprovider:tvprovider:1.0.0")

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
