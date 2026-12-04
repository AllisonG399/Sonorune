# Architecture Overview

Sonorune is a local-first desktop app that records music listening history. Web Scrobbler reports plays to a local HTTP receiver. Sonorune stores completed plays in SQLite and shows the five most recent in a JavaFX UI.

> **Status:** the domain model and repository ports (`core`) are built (M2), and so is the SQLite persistence layer (`infrastructure.database`, `infrastructure.filesystem`, M3). The webhook receiver runs and the app shows its URL (M4), and plays are parsed, processed, and saved (M5). Artwork and the Recently Played UI described below are the target design, built in M6–M7.

## Layers

| Layer | Lives in | Responsibility |
|---|---|---|
| Presentation | `app` | JavaFX views (FXML + CSS), Controllers, ViewModels, navigation |
| Application | `core` (`application.*`) | Use cases and workflows: process listening events, fetch recent plays, coordinate artwork |
| Domain | `core` (`domain.*`) | Models (`Track`, `Artist`, `Album`, `ListeningEvent`) and business rules |
| Ports | `core` (`ports`) | Interfaces the application needs: repositories, artwork provider, artwork cache |
| Infrastructure | `infrastructure` | SQLite/JDBC, Flyway, Web Scrobbler receiver and adapter, artwork download and cache, filesystem paths |

The `app` module is also the **composition root**: it builds infrastructure implementations and passes them into core services through constructors. There is no DI framework.

## Module dependencies

```mermaid
flowchart LR
    app["app<br/>(JavaFX, composition root)"]
    infra["infrastructure<br/>(SQLite, HTTP, files)"]
    core["core<br/>(domain, application, ports)"]

    app --> core
    app --> infra
    infra --> core
```

Gradle enforces these edges. `core` has no third-party dependencies apart from `slf4j-api`, so importing JavaFX, JDBC, or infrastructure classes from `core` fails to compile. See [ADR 0001](../decisions/0001-module-boundaries.md).

Dependency inversion: core services depend on port interfaces (for example `ListeningEventRepository`), and infrastructure supplies the implementations (for example a JDBC repository).

## Event flow (target design)

```mermaid
sequenceDiagram
    participant WS as Web Scrobbler
    participant R as Receiver (infrastructure)
    participant A as Parser + Adapter (infrastructure)
    participant P as ListeningEventProcessor (core)
    participant DB as Repositories / SQLite
    participant ART as Artwork service + cache
    participant VM as RecentlyPlayed ViewModel (app)

    WS->>R: POST /webhook/webscrobbler/<token> (127.0.0.1)
    R-->>WS: 2xx (acknowledge immediately)
    R->>A: raw JSON (background thread)
    A->>P: normalized event
    alt scrobble
        P->>DB: find or create Track/Artist/Album, save ListeningEvent (deduplicated)
        P->>ART: resolve artwork (async)
        P-->>VM: listening event saved
        VM->>DB: load 5 most recent (via use case)
        VM->>VM: update properties on the FX thread
    else nowplaying / paused / resumedplaying
        P-->>VM: update in-memory playback state
    end
```

## Key rules

- **Track ≠ ListeningEvent.** One song played five times gives 1 Track and 5 ListeningEvents.
- **Only `scrobble` events are persisted.** Other event types change only the in-memory playback state.
- **Duplicates and ordering:** duplicate deliveries are deduplicated on (startTimestamp, artist, track), and history is ordered by the play's start time, not arrival time. See [ADR 0005](../decisions/0005-webscrobbler-webhook-delivery-and-auth.md).
- **Missing metadata** is stored as absent and never invented. It must never crash the app.
- **Threading:** network, database, and image work never run on the JavaFX Application Thread. Results reach the UI only via `Platform.runLater` or bound properties.
- **Security:** the receiver binds to `127.0.0.1` only and requires a secret token in the URL path. SQL uses prepared statements only. Outbound requests use HTTPS, with timeouts and size limits.

## Package map

| Package | Purpose |
|---|---|
| `com.sonorune.core.domain.model` | Domain models |
| `com.sonorune.core.domain.exception` | Domain rule violations |
| `com.sonorune.core.application.usecase` | Entry points the UI calls |
| `com.sonorune.core.application.service` | Workflow coordination |
| `com.sonorune.core.ports` | Interfaces implemented by infrastructure |
| `com.sonorune.infrastructure.database.configuration` | Connection setup, Flyway |
| `com.sonorune.infrastructure.database.repository` | JDBC repositories |
| `com.sonorune.infrastructure.webscrobbler.receiver` | Loopback HTTP server |
| `com.sonorune.infrastructure.webscrobbler.parser` | JSON → provider DTOs |
| `com.sonorune.infrastructure.webscrobbler.adapter` | DTOs → internal events |
| `com.sonorune.infrastructure.artwork.provider` | Artwork sources |
| `com.sonorune.infrastructure.artwork.cache` | Filesystem artwork cache |
| `com.sonorune.infrastructure.filesystem` | Per-OS app data locations |
| `com.sonorune.app` | `Launcher`, `SonoruneApplication` |
| `com.sonorune.app.config` | Composition root (`AppServices`) |
| `com.sonorune.app.navigation` | Screen switching |
| `com.sonorune.app.ui.common` | Shared UI and FX-thread helpers |
| `com.sonorune.app.ui.<feature>` | Controller + ViewModel per feature, for example `ui.webhook` (the webhook URL section) |

Each package's `package-info.java` holds the authoritative description.
