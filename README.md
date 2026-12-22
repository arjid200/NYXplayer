# NyxPlayer (Google TV / Android TV)

A Telegram-backed media player for Google TV, Android TV, and Android devices built with Jetpack Compose, Media3 (ExoPlayer + NextLib FFmpeg), and TDLib.

## API Keys & Configuration

Copy `secrets.properties.example` to `secrets.properties` (which is gitignored) and add your own keys before building:

```properties
TMDB_API_KEY=your_tmdb_api_key
FANART_API_KEY=your_fanart_api_key_optional
TELEGRAM_API_ID=
TELEGRAM_API_HASH=
TELEGRAM_BOT_TOKEN=
TELEGRAM_LEGACY_BOT_TOKEN=
TELEGRAM_ALLOWED_USER_ID=
```

### Required & Optional APIs
- **TMDB API Key (`TMDB_API_KEY`) — Recommended / Required for artwork:** Fetches movie/series posters, backdrops, metadata, and IMDb IDs. Get a free key at [themoviedb.org/settings/api](https://www.themoviedb.org/settings/api).
- **Fanart.tv API Key (`FANART_API_KEY`) — Optional:** Fetches stylized ClearLogos for the hero and detail screens. Get a free key at [fanart.tv/get-an-api-key](https://fanart.tv/get-an-api-key/).
- **Telegram (`TELEGRAM_*`) — Optional at build time:** You can bake your Telegram `API_ID`, `API_HASH`, `BOT_TOKEN`, and `ALLOWED_USER_ID` into `secrets.properties` (XOR-encoded into native `libnyxsecrets.so`), or leave them blank and enter them in the app's Setup screen.
- **Online Subtitles (No key required):** Uses `sub.wyzie.ru`, `opensubtitles-v3.strem.io`, and `v3-cinemeta.strem.io` automatically without any API key.

## Building

```bash
./gradlew assembleDebug
# or for an R8-optimized release build:
./gradlew assembleRelease
```
