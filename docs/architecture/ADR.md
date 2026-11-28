# Architecture Decision Records (ADRs)

## ADR-001: Strict Acyclic Package Layering
- **Status**: Accepted (Enforced progressively across Rounds 1–5)
- **Context**: `root`, `ui`, and `player` currently form a 3-way circular dependency, and `Protocol.kt` / `Presentation.kt` form an intra-package cycle inside `data`.
- **Decision**: Enforce a strict DAG: `root (video.peach.android)` -> `{ui, player}` -> `ui.common` -> `data`. Leaf packages (`data`, `ui.common`) never import upper layers, and `ui` and `player` never import each other or `root`.
- **Consequences**: Enables independent reasoning, unit testing without Android/Compose harnesses, and parallel agent development across `ui`, `player`, and `data`.

## ADR-002: Canonical Single-Source Registries in `data`
- **Status**: Accepted (Round 1)
- **Context**: Route strings, page classification sets, JSON field extraction, display titles, artwork paths, label translations, and preference keys are scattered and duplicated across `MainActivity`, `Screens`, `Components`, `BusinessPanels`, `PlaybackViewModel`, and `Protocol`.
- **Decision**: Establish `ApiRoutes`, `JsonRecords`, `Presentation` (with `Labels` delegating one-way to `Presentation`), `Artwork`, `CatalogPaging`, and typed `Preferences` (`AppPreferences`, `PlaybackPreferences`) as the sole authoritative sources.
- **Consequences**: Eliminates drift (such as `CoverCrop` missing `%20` space encoding or `fixedSpeed` dual writes) and establishes Locality of Change.

## ADR-003: Remove Shallow Retrofit Wrapper (`PeachTransport`) in Favor of Cancellable OkHttp
- **Status**: Accepted (Round 2)
- **Context**: `PeachClient` creates two `Retrofit` instances solely to invoke two generic `@GET`/`@POST` `@Url` methods returning `ResponseBody`, while `login`, `importHistory`, and `importSubtitle` already call `OkHttpClient` directly. `converter-scalars` is declared in Gradle and unused.
- **Decision**: Replace `PeachTransport` + `Retrofit` with a private cancellable `OkHttpClient.executeCancellable(Request)` helper inside `PeachClient`, and expose cohesive domain methods (`convertSubtitle`, `requestExternalPlaybackUrl`, `cancelStreamSession`).
- **Consequences**: Smaller dependency footprint, proper coroutine cancellation of in-flight HTTP calls, and a single deep network module.

## ADR-004: Extract Deep Domain Modules (`CatalogRepository`, `StreamResolver`, `WatchSessionTracker`)
- **Status**: Accepted (Rounds 2–3)
- **Context**: `AppViewModel` (260 lines) and `PlaybackViewModel` (737 lines) mix ViewModel lifecycle/UI state with protocol quirks, cache management, stream plan negotiation, and telemetry flushing.
- **Decision**: Extract `CatalogRepository` (Round 2), `StreamResolver` and `WatchSessionTracker` (Round 3) as plain, testable Kotlin modules taking narrow interfaces (`AppContainer`, `CatalogCacheStore`, `PeachClient`).
- **Consequences**: ViewModels become thin state/lifecycle coordinators; domain logic becomes directly testable under JVM unit tests.

## ADR-005: Automated JVM Architecture Guard Tests
- **Status**: Accepted (Round 5)
- **Context**: Without automated enforcement, future edits can reintroduce package cycles, `Protocol`/`Presentation` cycles, raw preference key access, or duplicate route/hidden-field definitions.
- **Decision**: Add `ArchitectureGuardTest` in `app/src/test` verifying package import directionality, absence of `Retrofit`/`PeachTransport`, absence of raw stringly-typed preference calls, and protocol/label invariants.
- **Consequences**: Architectural rules are verified on every `./gradlew testDebugUnitTest` and CI run.
