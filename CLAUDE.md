# OrunmilaR2 – Claude Code Guide

Android podcast player with voice control and Android Auto support. Single-module Kotlin app backed by the [Taddy GraphQL API](https://api.taddy.org).

## Tech Stack

| Layer | Technology |
|---|---|
| Language | Kotlin 2.3.20 |
| Build | Android Gradle Plugin 9.1.1 |
| Media | androidx.media3 (ExoPlayer) 1.10.0 |
| Networking | OkHttp 5.3.2 |
| Serialization | kotlinx.serialization-json 1.10.0 |
| Images | Glide 4.16.0 |
| Async | Kotlin Coroutines 1.8.0 |
| UI | Material 1.13.0, ConstraintLayout 2.2.1 |
| SDK | compileSdk 36 / minSdk 26 / targetSdk 34 |

All dependency versions live in **`gradle/libs.versions.toml`** — update there, not in build files.

## Project Structure

```
app/src/main/java/com/tabana/OrunmilaR2/
├── model/               # Pure data classes: Podcast, Episode
├── network/             # Taddy DTO / GraphQL request-response types
├── MainActivity.kt      # UI activity + voice-command orchestration (~1260 lines)
├── PodcastMediaService.kt  # MediaSessionService, ExoPlayer host (~560 lines)
├── PlaybackManager.kt   # Thin ExoPlayer wrapper + CommandCallback interface
├── PodcastRepository.kt # Data layer: Taddy API client, singleton `object`
├── AppPreferences.kt    # SharedPreferences wrapper (last podcast/episode/position)
├── EpisodesAdapter.kt   # RecyclerView adapter with header and DiffUtil
└── DisambiguationAdapter.kt  # Adapter for search disambiguation list
```

`devcontext/taddy-api-docs.md` — Taddy GraphQL query reference (keep updated).

## First-Time Setup

Before the project will build, two manual steps are required:

1. **Generate the Gradle wrapper JAR** — the binary `gradle/wrapper/gradle-wrapper.jar` is not committed. Run:
   ```bash
   gradle wrapper --gradle-version 9.2.0
   ```
   Or open the project in Android Studio; it will generate the wrapper automatically on first import.

2. **Add Taddy API credentials** — `PodcastRepository.kt` contains placeholder strings. Replace them with your real credentials from [taddy.org](https://taddy.org):
   ```kotlin
   private const val X_USER_ID = "YOUR_USER_ID"  // ← replace
   private const val X_API_KEY = "YOUR_API_KEY"  // ← replace
   ```
   Do **not** commit real keys. The long-term fix is to read them from `local.properties` via `BuildConfig` fields.

## Build & Run Commands

```bash
./gradlew assembleDebug          # Build debug APK
./gradlew installDebug           # Build + install on connected device
./gradlew test                   # Unit tests
./gradlew connectedAndroidTest   # Instrumented tests (needs device/emulator)
./gradlew lint                   # Lint
./gradlew clean                  # Wipe build outputs
```

## Architecture Overview

```
MainActivity  ←──── MediaController ────→  PodcastMediaService
     │                                           │
     │                                     PlaybackManager
     │                                           │
PodcastRepository  ←── OkHttp/GraphQL ──→  TaddyDto (DTOs)
     │
AppPreferences (persist last playback state)
```

- **Service** (`PodcastMediaService`) owns the `ExoPlayer` instance and runs as a foreground service. It holds shared state in a `companion object` (`currentEpisodes`, `lastSearchResults`, `currentPodcastId`).
- **Activity** communicates with the service via `MediaController` custom commands (see `SessionCommand` constants in `PodcastMediaService`).
- **Repository** is a Kotlin `object` singleton; all network calls run on `Dispatchers.IO`.

→ [Architecture details](.claude/docs/architecture.md)

## Coding Conventions

- **Kotlin idioms**: `data class` for models, `object` for singletons, `?.let {}` for null safety, `withContext(Dispatchers.IO)` for network.
- **Naming**: `PascalCase` classes · `camelCase` functions/properties · `UPPER_SNAKE_CASE` constants.
- **Logging**: always use tag `"OrunmilaR2_DEBUG"` — `Log.d("OrunmilaR2_DEBUG", ...)`.
- **Coroutines**: each long-lived component creates its own `CoroutineScope(Dispatchers.Main + SupervisorJob())` and cancels it on destroy.
- **Adapters**: use `DiffUtil.Callback` for list updates — do not call `notifyDataSetChanged()`.
- **Preferences**: go through `AppPreferences`, never access `SharedPreferences` directly.
- **Comments**: only when the *why* is non-obvious; no redundant what-comments.

→ [Conventions details](.claude/docs/conventions.md)

## Workflow Rules

1. **Dependency versions** — change only in `gradle/libs.versions.toml`, never inline in `build.gradle.kts`.
2. **API credentials** — Taddy `X-USER-ID` / `X-API-KEY` are currently hardcoded in `PodcastRepository.kt`. Do not commit real keys; extract to local `local.properties` or environment before any production release.
3. **Shared service state** — prefer adding state to `PodcastMediaService.companion object` over creating new globals; keep the activity as a pure UI consumer.
4. **Tests** — only placeholder tests exist today; new logic should include unit tests in `app/src/test/`.
5. **Branches** — work on feature branches, PR into `master`. Current working branch: `claude-analysis`.
6. **No single-module breakup needed yet** — the project is intentionally a single `:app` module; don't split without discussion.
