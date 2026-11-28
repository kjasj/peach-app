# Peach Android Architecture Map

## 1. Current vs Target Dependency DAG

### Baseline (Round 0) vs Current (Round 2) Dependency Graph
At baseline (Round 0), the four packages formed a 3-way circular dependency (`root <-> ui <-> player`) plus an intra-`data` cycle:
- `root (video.peach.android)` -> `{data, ui, player}` (`MainActivity`, `AppViewModel`, `PeachApplication`)
- `ui (video.peach.android.ui)` -> `{root, data, player}` (`Screens.kt` imports `AppViewModel`, `ScreenState`, `PlaybackViewModel`; `BusinessPanels.kt` imports `AppViewModel`)
- `player (video.peach.android.player)` -> `{root, data, ui}` (`PlaybackViewModel` depended on `PeachApplication`; `PlayerPanel.kt` imports `ui.*`; `TimelinePreview.kt` imports `LocalPeachImages`)
- Intra-`data` cycle: `Protocol.kt (Labels)` <-> `Presentation.kt (Presentation)`

Completed through Round 4 (Target Acyclic DAG Achieved):
- `data` (`ApiRoutes`, `AppContainer`, `AppNavigation`, `AppState`, `Artwork`, `CatalogPaging`, `CatalogRepository`, `ContentFiles`, `JsonRecords`, `MediaErrors`, `PeachClient`, `Presentation`, `Protocol`, `Storage`): 0 imports of `ui`, `ui.common`, `player`, or `root`; 0 intra-package cycles (`Labels` -> `Presentation` one-way).
- `ui.common` (`Components`, `ImageLoading`, `Theme`): depends only on `data`.
- `player` (`GestureMachine`, `PlaybackGestureView`, `PlaybackPolicies`, `PlaybackViewModel`, `PlayerPanel`, `PlayerSheets`, `StreamResolver`, `SubtitleManager`, `TimelinePreview`, `WatchSessionTracker`): depends only on `data` and `ui.common`.
- `ui` (`BusinessPanels`, `CatalogHeader`, `CatalogScreen`, `ConnectionScreen`, `CoverCrop`, `DetailScreen`, `Forms`, `Gallery`, `NavigationMenu`, `Sheets`): depends only on `data` and `ui.common` (plus `R`/`BuildConfig`), with 0 imports of `player` or root classes.
- `root` (`PeachApplication`, `AppViewModel`, `MainActivity`): wires `data`, `ui`, `ui.common`, and `player` cleanly at the composition/lifecycle boundary.

### Target Layered DAG
Strictly acyclic dependency hierarchy:
```
root (video.peach.android)
  ├── ui (video.peach.android.ui)
  └── player (video.peach.android.player)
        └── ui.common (video.peach.android.ui.common)
              └── data (video.peach.android.data)
```
Rules:
1. `data` must never depend on `root`, `ui`, `ui.common`, or `player`.
2. `ui.common` depends only on `data` (and Android/Compose UI primitives).
3. `ui` and `player` must never depend on `root` (`AppViewModel`, `PeachApplication`, `MainActivity`) or on each other.
4. `root` wires `data`, `ui`, and `player` together at the application boundary.

## 2. State Ownership Map

| State Domain | Owner (Baseline) | Issues / Entropy | Target Owner |
|---|---|---|---|
| Connection profiles & app settings (`theme`, `boost`, `fixedSpeed`, `active`) | `Preferences` (`DataStore`) + `AppViewModel.state` | Stringly-typed `get`/`put`; dual `fixedSpeed` writer between `PlaybackViewModel.speed()` and `MainActivity` `LaunchedEffect` | Typed `Preferences` (`AppPreferences`, `PlaybackPreferences`); `PlaybackViewModel` owns `fixedSpeed` writes, `AppViewModel` only syncs in-memory state |
| Server session cookies | `SecretStore` (AndroidKeyStore AES-GCM + SharedPreferences) via `SessionCookies` | `AppViewModel.forget` clears `"cookies:$id"` directly while `PeachClient` also owns `SessionCookies.clear()` | `SecretStore` / `PeachClient` with explicit server cleanup |
| Page payload cache & playback resume positions | `PeachDatabase` (Room v1: `CacheRecord`, `PlaybackPosition`) | Cache key concatenation duplicated in `AppViewModel`; `forget()` clears `CacheRecord` but leaks `PlaybackPosition` | `CatalogRepository` owns `CacheRecord` + `cacheKey`; `forget()` clears both `CacheRecord` and `PlaybackPosition` |
| Navigation & catalog page state | `AppViewModel` (`ScreenState`, `history: ArrayDeque<ScreenState>`) | Monolithic `refresh()` mixing endpoint workarounds, JSON merging, caching, and polling | `AppViewModel` delegates data/caching to `CatalogRepository` and uses `ApiRoutes` for layout/polling classification |
| Playback & media session state | `PlaybackViewModel` (`PlayingState`, `ExoPlayer`, `MediaSession`, `GestureMachine`) | 737-line God ViewModel handling stream resolution, watch telemetry, subtitles, audio tracks, seek coalescing, recovery | `PlaybackViewModel` coordinates `StreamResolver`, `WatchSessionTracker`, `SubtitleManager`, `GestureMachine` |
| UI local ephemeral state | `Screens.kt` (877 lines), `PlayerPanel.kt`, `Forms.kt`, `BusinessPanels.kt` | `Screens.kt` mixes Connection, Catalog, Header, Batch Bar, FeatureSheet, RecordSheet, DetailScreen; duplicates collapsible header `Surface` | Feature-focused screen files (`ConnectionScreen`, `CatalogScreen`, `DetailScreen`, `RecordSheet`, `FeatureSheet`) + shared `ui.common` components |

## 3. Duplicate Implementation Inventory

1. **Record identity extraction (3x)**: `CatalogPaging.append`, `Screens.kt:catalogItemKey`, `Screens.kt:primaryRows` -> unify to `JSONObject.itemIdentity()` in `data/JsonRecords.kt`.
2. **UI label/translation dictionaries (2x + cycle)**: `Protocol.kt:Labels` and `Presentation.kt:Presentation` -> unify single-direction `Labels -> Presentation` in `data/Presentation.kt`.
3. **Hidden field sets (2x)**: `Presentation.hidden` and local `hidden` set in `Components.kt:RecordView` -> use `Presentation.hidden` only.
4. **Follow/online detection (5x)**: `PlaybackViewModel.isFollow`, `Screens.kt` (`location != "online"`, `optBoolean("_follow")`), `DetailScreen` -> unify to `JSONObject.isFollowRecord()` / `JSONObject.isLocalAsset()` in `data/JsonRecords.kt`.
5. **URL encoding (3x, 1 bug)**: `Artwork.kt` & `PeachClient.kt` replace `+` with `%20`, while `CoverCrop.kt` omits `.replace("+", "%20")` -> unify to `urlEncodeComponent()` in `data/JsonRecords.kt`.
6. **Cover transform cache key (2x)**: `CoverTransform.kt` and `Components.kt:PeachImage` -> unify to `Artwork.coverCacheKey(item)`.
7. **Artwork path resolution (2x)**: `Artwork.path` vs `Components.kt:imageOf` -> unify to `Artwork.imagePath(item)`.
8. **Bottom/navigation destinations (2x)**: `MainActivity.destinations` duplicates titles from `AppNavigation.primary` -> derive from `AppNavigation`.
9. **Post endpoint fallback (4x)**: `BusinessPanels.kt` repeats `vm.registry.post(...) ?: Endpoint(...)` -> `ProtocolRegistry.postOrFallback(...)`.
10. **Room cache key string construction (2x)**: `AppViewModel.refresh` write vs error fallback -> `CatalogRepository.cacheKey(...)`.
11. **POST error field check (2x)**: `PeachClient.post` and `AppViewModel.send` both check `result.has("error")` -> `PeachClient.post` is authoritative.
12. **External playback & stream cancel calls (2x each)**: `PlaybackViewModel` & `DetailScreen` (`/api/external-playback`), `PlaybackViewModel.openInternal` & `close` (`/api/stream-cancel`) -> `PeachClient.requestExternalPlaybackUrl` & `PeachClient.cancelStreamSession`.
13. **Subtitle upload size limit mismatch**: `PlayerPanel.kt` bounds file reads at 8 MiB while `PlaybackViewModel.importSubtitle` rejects > 4 MiB.
14. **Collapsible header `Surface` (2x)**: `Screens.kt` duplicates the collapsing `Surface` wrapper in both grid and list branches.
15. **Double refresh on batch action**: `CatalogScreen.runBatch` calls `vm.refresh()` inside `vm.send` callback even though `AppViewModel.send` already refreshes when `item == null`.

## 4. Dead Code & Shallow Layer Inventory

- `PeachTransport` + `Retrofit` + unused `converter-scalars` dependency + ProGuard keep rule (`PeachClient.kt`, `app/build.gradle.kts`, `app/proguard-rules.pro`) — shallow wrapper around 2 generic `@GET`/`@POST` `@Url` methods.
- `Screens.kt`: `showSections` state & `FeatureSheet` modal inside `CatalogScreen` (never toggled to `true`); `FeatureSheet(group)` parameter is unused; `ActionDialog.invalid` variable is never assigned a non-null error.
- `Components.kt`: unused `import androidx.compose.material.icons.automirrored.rounded.ArrowForward`.
- `PlaybackViewModel.kt`: duplicate `if (currentGeneration != generation) return@launch` on consecutive lines (400–402).
- `tools/package_debug.py`: backward-compatibility redirect script (preserve only if external scripts invoke it; evaluate after inspection).
