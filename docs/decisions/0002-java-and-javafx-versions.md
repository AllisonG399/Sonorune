# 0002 – Java 21 and JavaFX 21 LTS

- **Status:** Accepted
- **Date:** 2026-12-01

## Context

Sonorune is a Java desktop app. The planning document chose Java + JavaFX (over Electron and Kotlin/Compose) for its mature OOP ecosystem, its native desktop UI without an embedded browser, and its relevance to Java engineering. The exact Java/JavaFX pairing was left open.

## Decision

- **Java 21 LTS**, configured as a Gradle toolchain in the `sonorune.java-conventions` plugin.
- **JavaFX 21 LTS** (21.0.x), added only to the `app` module through `org.openjfx.javafxplugin`.
- Matching the LTS lines keeps the JDK and JavaFX on supported, compatible releases.

## Consequences

- Contributors and CI need JDK 21. CI uses Temurin 21.
- JavaFX updates stay on the 21.0.x line. Moving to a newer LTS pair (for example 25) requires a new ADR.
- `org.openjfx.javafxplugin` 0.1.0 works with Gradle 9, but its last release was in 2023. If a future Gradle version breaks it, declare the platform-specific JavaFX dependencies directly.
