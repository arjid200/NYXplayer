<div align="center">
  <img src="nyxplayer_logo.svg" alt="NyxPlayer Logo" width="96" height="96" />
  <h1>NyxPlayer for Google TV & Android TV</h1>
  <p><strong>A sleek, Telegram-backed media player built with Jetpack Compose, Media3 (ExoPlayer + FFmpeg), and TDLib.</strong></p>

  <p>
    <img src="https://img.shields.io/badge/Platform-Google%20TV%20%7C%20Android%20TV-3DDC84?style=flat-square&logo=android" alt="Platform" />
    <img src="https://img.shields.io/badge/Kotlin-2.1.20-7F52FF?style=flat-square&logo=kotlin" alt="Kotlin" />
    <img src="https://img.shields.io/badge/Media3-1.8.0%20%2B%20FFmpeg-0078D4?style=flat-square" alt="Media3" />
    <img src="https://img.shields.io/badge/Min%20SDK-24%20(Android%207.0)-informational?style=flat-square" alt="Min SDK" />
  </p>
</div>

---

## 📲 Download & Install (Android Phone & Google TV)

You don't need Android Studio or Gradle to use NyxPlayer—download the pre-built APK directly from **[GitHub Releases](https://github.com/arjid200/NYXplayer/releases/latest)**:

- **Android Phones / Tablets (Android 7.0+):** Download `NyxPlayer-v1.0.0.apk`, tap to install, and enter your Telegram `API_ID`, `API_HASH`, and Bot Token (or Phone) on the Setup screen.
- **Google TV / Android TV:** Sideload `NyxPlayer-v1.0.0.apk` via Downloader or `adb install -r NyxPlayer-v1.0.0.apk`.

*(Note: The public Release APK contains **no** pre-baked personal credentials. If you want TMDB posters/Fanart ClearLogos or pre-baked keys, build from source with `secrets.properties`.)*

---

## ✨ Features

- **📺 Google TV & Android TV First UI**
  - Leanback-enabled (`LEANBACK_LAUNCHER`) interface with smooth D-pad navigation, spring focus animations, and debounced tab switching across **Home**, **Movies**, **TV Shows**, **Library**, **Search**, and **Settings**.
  - Hero showcase with backdrop vignettes, ClearLogos, and **Continue Watching** progress tracking.
  - Automatic movie & series grouping (`MediaGroupingEngine`) that organizes episodes into seasons and folders.
- **⚡ Direct Telegram Streaming & Chunked Downloads**
  - Powered by **TDLib** (`tdlib-android`)—forward or send videos directly to your Telegram bot and stream them without waiting for a full download.
  - Supports **Bot Token** and **Phone** authentication modes, with optional **User ID Lock** (`TELEGRAM_ALLOWED_USER_ID`) so only your Telegram account can push media to your TV.
  - Background foreground-service downloads (`ChunkDownloadManager` + `DownloadForegroundService`) and local library scanning (`LocalLibraryManager`).
- **🎬 Media3 + FFmpeg Playback & Subtitles**
  - Built on **AndroidX Media3 1.8.0** + **NextLib FFmpeg** (`nextlib-media3ext`) for broad codec support and automatic software decoder fallback when hardware decoders hit unsupported profiles.
  - Embedded and online subtitle support (via `sub.wyzie.ru`, `opensubtitles-v3.strem.io`, and `v3-cinemeta.strem.io`) with customizable appearance and `SubtitleSyncEngine` (`TeeAudioProcessor`).
- **🎨 Rich Artwork & DNS-over-HTTPS**
  - Automatic posters, backdrops, and episode stills via **TMDB**, plus stylized ClearLogos via **Fanart.tv**.
  - Built-in DNS-over-HTTPS (`OkHttp DoH` via Cloudflare & Google DNS) for reliable metadata and artwork fetching.
- **🔐 Hardened Credential Storage**
  - API keys and optional Telegram credentials can be XOR-encoded at build time into a native C++ shared library (`libnyxsecrets.so` via CMake) and persisted locally with **Google Tink** (`AES256_GCM`) encrypted DataStore.

---

## 🔑 API Keys & Configuration

Before building, copy `secrets.properties.example` to `secrets.properties` (which is gitignored) and fill in your keys:

```properties
# Copy this file to secrets.properties (which is gitignored)
TMDB_API_KEY=your_tmdb_api_key
FANART_API_KEY=your_fanart_api_key_optional

# Optional at build time — leave blank to enter in the app's Setup screen
TELEGRAM_API_ID=
TELEGRAM_API_HASH=
TELEGRAM_BOT_TOKEN=
TELEGRAM_LEGACY_BOT_TOKEN=
TELEGRAM_ALLOWED_USER_ID=
```

### API Breakdown

| Service | Key | Required? | Purpose |
| :--- | :--- | :--- | :--- |
| **TMDB** | `TMDB_API_KEY` | **Recommended** | Fetches movie/TV posters, backdrops, metadata, and IMDb IDs. Get a free key at [themoviedb.org/settings/api](https://www.themoviedb.org/settings/api). |
| **Fanart.tv** | `FANART_API_KEY` | Optional | Fetches stylized **ClearLogos** for the hero banner and detail pages. Get a key at [fanart.tv/get-an-api-key](https://fanart.tv/get-an-api-key/). |
| **Telegram** | `TELEGRAM_API_ID`, `TELEGRAM_API_HASH`, `TELEGRAM_BOT_TOKEN`, `TELEGRAM_ALLOWED_USER_ID` | Optional at build time | Create an app at [my.telegram.org](https://my.telegram.org) and a bot via `@BotFather`. You can either bake these into `secrets.properties` or enter them in the in-app Setup screen. |
| **Online Subtitles & DoH** | *None* | Keyless | Uses `sub.wyzie.ru`, `opensubtitles-v3.strem.io`, `v3-cinemeta.strem.io`, Cloudflare DoH, and Google DoH automatically. |

> **Tip:** If you use the same Telegram Bot Token on two devices simultaneously, Telegram only delivers each live update to one active client at a time. Create a separate bot via `@BotFather` for each TV if you want them running independently at the same time.

---

## 🛠️ Building & Installing

### Prerequisites
- **JDK 17**
- **Android SDK** (`compileSdk 36`, `minSdk 24`, `targetSdk 34`)
- **Android NDK & CMake 3.22.1** (for `src/main/cpp/CMakeLists.txt`)

### Build Commands

```bash
# Debug APK
./gradlew assembleDebug

# R8-optimized Release APK (recommended for TV performance)
./gradlew assembleRelease
```

### Install on Google TV via ADB

1. Enable **Developer Options → ADB Debugging** on your Google TV.
2. Connect and install:
   ```bash
   adb connect <YOUR_TV_IP>:5555
   adb install -r app/build/outputs/apk/release/app-release.apk
   # or for debug:
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

---

## 📁 Project Structure

```text
app/src/main/
├── cpp/                     # Native XOR-encoded secrets & integrity check (libnyxsecrets)
├── java/com/nyxplayer/app/
│   ├── data/                # Encrypted credentials (Tink) & catalog cache
│   ├── download/            # Chunked downloader & foreground service
│   ├── media/               # TMDB/Fanart enrichment & filename grouping engine
│   ├── player/              # TDLib streaming DataSource, subtitle repo & sync engine
│   ├── security/            # NativeSecretsProvider, SecurityGuard, MediaSecurityValidator
│   ├── storage/             # Local library scanner & stream cache manager
│   ├── tdlib/               # TDLib client lifecycle & update ingestion
│   ├── ui/                  # Shared Compose screens, PlayerScreen, SetupScreen
│   │   └── tv/              # Google TV / Android TV Leanback UI & focus components
│   └── util/                # DeviceProfile (RAM & TV capability detection)
└── res/                     # TV banner, adaptive icons, themes, network security config
```
