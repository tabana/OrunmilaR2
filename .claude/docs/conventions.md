# Coding Conventions Detail

## Logging

Always use tag `"OrunmilaR2_DEBUG"`:
```kotlin
Log.d("OrunmilaR2_DEBUG", "message")
Log.e("OrunmilaR2_DEBUG", "error message", exception)
```

Use `private const val TAG = "OrunmilaR2_DEBUG"` in each class.

## Coroutine Scopes

Each long-lived component owns a scope:
```kotlin
private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
// Cancel in onDestroy / onCleared
```

Network calls in Repository use `withContext(Dispatchers.IO)`.

## Preferences

All SharedPreferences access goes through `AppPreferences`:
```kotlin
prefs.lastPodcastUuid = "abc123"   // ✓
context.getSharedPreferences(...)  // ✗
```

## Adapters

Use `DiffUtil` via `ListAdapter`:
```kotlin
class MyAdapter : ListAdapter<Item, VH>(DiffCallback()) {
    private class DiffCallback : DiffUtil.ItemCallback<Item>() { ... }
}
```
Never call `notifyDataSetChanged()`.

## Service Commands

Custom session commands use fully-qualified action strings to avoid collisions:
```kotlin
const val CMD_SEARCH = "com.tabana.OrunmilaR2.CMD_SEARCH"
```

## Dependency Versions

All versions in `gradle/libs.versions.toml`. Never specify inline versions in `build.gradle.kts`.

## API Credentials

`PodcastRepository` has placeholder strings `YOUR_USER_ID` / `YOUR_API_KEY`.
Before shipping: read from `local.properties` via `BuildConfig` fields defined in `app/build.gradle.kts`.
