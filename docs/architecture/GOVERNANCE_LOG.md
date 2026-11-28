# Architecture Governance Log

## Baseline Metrics (Round 0)
- **Worktree**: `.worktrees/arch-governance` on branch `refactor/architecture-governance` (base commit `f090750`)
- **Production Kotlin files**: 22 files (`app/src/main/java/video/peach/android/`)
  - `ui/Screens.kt`: 877 lines
  - `player/PlaybackViewModel.kt`: 737 lines
  - `player/PlayerPanel.kt`: 337 lines
  - `ui/BusinessPanels.kt`: 307 lines
  - `AppViewModel.kt`: 260 lines
  - `MainActivity.kt`: 255 lines
  - `ui/Forms.kt`: 209 lines
  - `ui/Components.kt`: 191 lines
  - `data/PeachClient.kt`: 166 lines
  - `data/Protocol.kt`: 125 lines
- **Unit tests**: 7 test classes (`CatalogPagingTest`, `FollowProjectionTest`, `GestureMachineTest`, `PeachClientTest`, `PlaybackSeekResilienceTest`, `PresentationTest`, `RegressionFixesTest`)
- **Android Lint**: 0 errors (baseline run verified)

## Optimization Task Pool (任务池)

| Round | Scope | Status | Notes |
|---|---|---|---|
| Round 0 | Isolated worktree, baseline verification, architecture docs & ADRs | `done` | Baseline: 33 unit tests pass, lintDebug 0 errors |
| Round 1 | Data layer Single Source of Truth (`JsonRecords`, `ApiRoutes`, `Presentation`/`Labels`, `Artwork`, `CatalogPaging`, typed `Preferences`, `AppContainer`, `fixedSpeed` dual-writer fix) | `done` | Unified JSON/route/presentation/artwork/preference registries; eliminated `Protocol <-> Presentation` cycle & `fixedSpeed` dual write; added `DataSingleSourceTest` |
| Round 2 | Deep `PeachClient` (remove Retrofit/`PeachTransport`) & `CatalogRepository` extraction | `done` | Removed Retrofit & `converter-scalars`; added cancellable OkHttp + domain methods in `PeachClient`; extracted `CatalogRepository` + `CatalogCacheStore`; 44 unit tests pass, lint 0 issues |
| Round 3 | `player` decomposition (`StreamResolver`, `WatchSessionTracker`, `SubtitleManager`, `PlaybackPolicies`, `PlaybackGestureView`, `PlayerSheets`, `ui.common` extraction) | `done` | Extracted `ui.common` (`Theme`, `ImageLoading`, `Components` + `CollapsibleHeaderBox`); broke `player -> ui` cycle; slimmed `PlaybackViewModel` (<420 lines) & `PlayerPanel`; added `StreamResolverTest` (50 unit tests pass, lint 0 issues) |
| Round 4 | `ui.common` integration + `ui/Screens.kt` & `MainActivity.kt` decomposition + dead code cleanup | `done` | Extracted `AppState`/`AppActions`; decomposed `Screens.kt` into `ConnectionScreen`, `CatalogHeader`, `CatalogScreen`, `DetailScreen`, `Sheets`; decoupled `ui` from `root`/`player`; removed dead `showSections`, `FeatureSheet(group)`, `ActionDialog.invalid`, and double batch refresh (50 unit tests pass, lint 0 issues) |
| Round 5 | `ArchitectureGuardTest`, final verification, Release APK + Lint check | `in_progress` | Phase 2 |

## Pending Confirmations (待确认事项)
- None at Round 0. Any breaking or product-level questions encountered will be logged here.
