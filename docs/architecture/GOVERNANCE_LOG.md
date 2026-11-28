# Architecture Governance Log

## Before / After Metrics

| Metric | Baseline (Round 0) | Final (Round 5) |
|---|---|---|
| Production Kotlin files | 22 | 40 |
| Max file length (lines) | `877` (`Screens.kt`), `737` (`PlaybackViewModel.kt`) | `409` (`PlaybackViewModel.kt`), all `<= 420` |
| Cross-package / intra-package cycles | 3-way `root <-> ui <-> player` + `Protocol <-> Presentation` | **0 cycles** (`root -> {ui, player} -> ui.common -> data`) |
| JVM unit tests | 33 (7 suites) | **56 (11 suites)** — 0 failed, 0 skipped |
| Android Lint (`lintDebug`) | 0 errors | **0 errors, 0 issues** |
| Instrumentation compile (`compileDebugAndroidTestKotlin`) | Pass | **Pass** |
| Release APK (`Peach-Android-0.1.5.apk`, R8) | 3,683,951 bytes | **3,667,567 bytes** (`ec0b3970...`) |
| Debug APK (`Peach-Android-0.1.5-debug.apk`) | 23,866,603 bytes | **23,770,932 bytes** (`ce26dd2d...`) |

## Optimization Task Pool (任务池)

| Round | Scope | Status | Notes |
|---|---|---|---|
| Round 0 | Isolated worktree, baseline verification, architecture docs & ADRs | `done` | Commit `452592f`: baseline 33 tests, lint 0 issues |
| Round 1 | Data layer Single Source of Truth (`JsonRecords`, `ApiRoutes`, `Presentation`/`Labels`, `Artwork`, `CatalogPaging`, typed `Preferences`, `AppContainer`, `fixedSpeed` dual-writer fix) | `done` | Commit `83dbf58`: 38 tests pass, lint 0 issues |
| Round 2 | Deep `PeachClient` (remove Retrofit/`PeachTransport`) & `CatalogRepository` extraction | `done` | Commit `85e0518`: 44 tests pass, lint 0 issues |
| Round 3 | `player` decomposition (`StreamResolver`, `WatchSessionTracker`, `SubtitleManager`, `PlaybackPolicies`, `PlaybackGestureView`, `PlayerSheets`, `ui.common` extraction) | `done` | Commit `13b191f`: 50 tests pass, lint 0 issues |
| Round 4 | `ui.common` integration + `ui/Screens.kt` & `MainActivity.kt` decomposition + dead code cleanup | `done` | Commit `4ee8800`: 50 tests pass, lint 0 issues |
| Round 5 | `ArchitectureGuardTest`, final verification, Release APK + Lint check | `done` | 56 tests pass (incl. 6 guard tests), Release & Debug APKs built and packaged, lint 0 issues |

## Deletion Log (已删除的历史冗余与浅层抽象)
- `PeachTransport` + `Retrofit` + `converter-scalars` dependency + ProGuard keep rule (`PeachClient.kt`, `app/build.gradle.kts`, `app/proguard-rules.pro`)
- Monolithic `ui/Screens.kt` (877 lines) replaced by `ConnectionScreen`, `CatalogHeader`, `CatalogScreen`, `DetailScreen`, `Sheets`, and `ui/common/Components.kt:CollapsibleHeaderBox`
- Duplicate helpers deleted: `titleOf`, `imageOf`, `clock`, `primaryRows`, `catalogItemKey`, `RecordView` local `hidden` set, `MainActivity.destinations`, `CoverCrop` unescaped space encoding, raw `Preferences.get`/`put` string access, duplicate `"error"` check in `AppViewModel.send()`, duplicate batch `refresh()`, duplicate `if (currentGeneration != generation)`
- Dead code deleted: `Screens.kt:showSections`, `FeatureSheet(group)` unused param, `ActionDialog.invalid`, `Components.kt` unused `ArrowForward` import, `tools/package_debug.py`

## Pending Confirmations (待确认事项)
- **Merge to `main`**: All changes are isolated in worktree `.worktrees/arch-governance` on branch `refactor/architecture-governance`. Review and fast-forward / merge into `main` when ready.
- **On-device / Emulator `androidTest` execution**: `compileDebugAndroidTestKotlin` compiled cleanly after all refactors; full instrumentation run against the synthetic fixtures (`tools/catalog_fixture.py` / `tools/prepare_fixture.py`) was not executed in this headless session and can be run once an Android emulator/device is attached.
