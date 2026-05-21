# Architecture Details

## Component Interaction

```
     User voice / touch
           │
     MainActivity  ────── MediaController (IPC) ────► PodcastMediaService
           │                                                  │
     AppPreferences                                     PlaybackManager
           │                                                  │
     PodcastRepository ◄── OkHttp/GraphQL ──────────► ExoPlayer
```

## Threading Model

| Thread | Owner | Responsibilities |
|---|---|---|
| Main | MainActivity, PodcastMediaService | UI updates, player commands |
| IO | PodcastRepository | Network calls via OkHttp |
| ExoPlayer internal | ExoPlayer | Decoding, buffering |

- `activityScope = CoroutineScope(Dispatchers.Main + SupervisorJob())` in MainActivity
- `serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())` in PodcastMediaService
- Both are cancelled in their respective `onDestroy`

## Shared State

`PodcastMediaService.companion object` holds mutable vars read by MainActivity:
- `currentEpisodes` — list of episodes for the current podcast
- `lastSearchResults` — results of most recent search
- `currentPodcastId`, `currentPodcastName`, `currentPodcastImageUrl`

These are always written from `serviceScope` (Main thread), so no synchronization is needed.

## MediaController Communication

MainActivity → Service via `sendCustomCommand(SessionCommand, Bundle)`.
All commands are fire-and-forget (async); results propagate back through shared state
or `Player.Listener` events on the controller.

## Android Auto

`PodcastMediaService` extends `MediaLibraryService`. The browse tree:
- `root`
  - `current_podcast` (only when episodes are loaded)
    - Individual episode items (up to 25)

Car UI calls `onGetLibraryRoot` → `onGetChildren("root")` → `onGetChildren("current_podcast")`.
