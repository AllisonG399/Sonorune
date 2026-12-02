# 0001 – Gradle module boundaries and package layout

- **Status:** Accepted
- **Date:** 2026-12-01

## Context

Sonorune uses a layered architecture (domain, application, infrastructure, presentation) with MVVM in the JavaFX UI. Layer boundaries need to be enforced by the build rather than by convention alone. The planning document warns against creating modules that do not establish meaningful boundaries.

## Decision

### Modules

Three Gradle modules, built with the Kotlin DSL:

| Module | Contains | May depend on |
|---|---|---|
| `core` | Domain models, domain exceptions, application use cases and services, ports (interfaces) | Nothing except `slf4j-api` |
| `infrastructure` | SQLite/JDBC repositories, Flyway migrations, Web Scrobbler receiver/parser/adapter, artwork provider/cache, filesystem paths | `core` |
| `app` | JavaFX entry point, FXML, CSS, Controllers, ViewModels, navigation, composition root | `core`, `infrastructure`, JavaFX |

- Domain and application layers are **packages inside `core`**, not separate modules.
- `app` is the **composition root**. It is the only module that sees both `core` and `infrastructure`, and it wires implementations into services with constructor injection. No DI framework.
- JavaFX is applied **only** to `app`.

### Build

- Shared configuration lives in a `buildSrc` convention plugin, `sonorune.java-conventions` (Java 21 toolchain, compiler flags, JUnit/AssertJ/Mockito).
- All versions live in `gradle/libs.versions.toml`.
- JavaFX 21 LTS, pulled in with `org.openjfx.javafxplugin`.

### Packages

Base package `com.sonorune`. Every package has a `package-info.java` describing its responsibility.

- `com.sonorune.core.{domain.model, domain.exception, application.usecase, application.service, ports}`
- `com.sonorune.infrastructure.{database.configuration, database.repository, webscrobbler.receiver, webscrobbler.parser, webscrobbler.adapter, artwork.provider, artwork.cache, filesystem}`
- `com.sonorune.app.{config, navigation, ui.common, ui.<feature>}`

UI code is **grouped by feature** (`ui.recentlyplayed` holds that feature's Controller and ViewModel), not by type. FXML and CSS live under `app/src/main/resources/{fxml,styles}`.

Packages for out-of-scope features (for example `infrastructure.github`) are created when that phase begins, not in advance.

### JPMS

No `module-info.java` for now. The Gradle module dependencies already enforce the layering at compile time, and sqlite-jdbc, Flyway, and Jackson add friction under JPMS. Revisit at packaging time (Phase 8, jpackage) in a separate ADR.

## Consequences

- Importing JavaFX, infrastructure, or app types from `core` fails at compile time. The same is true for importing JavaFX or app types from `infrastructure`. This was verified when the structure was created.
- `core` must stay free of third-party dependencies. Adding one requires revisiting this ADR.
- Because there is no JPMS, `app` starts through a plain `Launcher` main class that does not extend `javafx.application.Application`.
- Grouping by feature means a new screen adds a `ui.<feature>` package instead of touching shared `controller`/`viewmodel` packages.
