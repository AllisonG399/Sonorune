# 0009 – Parsing Web Scrobbler JSON with Jackson 3

- **Status:** Accepted
- **Date:** 2026-12-03

## Context

From M5 on, Sonorune must read the JSON bodies Web Scrobbler sends (ADR 0005). CLAUDE.md names Jackson for JSON but not a version. Two major versions are current:

- **Jackson 3** (3.3.0, packages `tools.jackson.*`): needs Java 17+, and its exceptions are unchecked (`JacksonException extends RuntimeException`).
- **Jackson 2** (2.23.0, packages `com.fasterxml.jackson.*`): the older line, with checked `IOException`s.

The payloads are large and mostly irrelevant to Sonorune: a `scrobble` is about 3 KB, has around 60 fields, and repeats the song in `data.song` and `data.songs`. Web Scrobbler may add fields in any release. The real payloads captured in the spike are the test fixtures (`infrastructure/src/test/resources/webscrobbler/`).

## Decision

- Use **Jackson 3** (`tools.jackson.core:jackson-databind`) in `infrastructure` only. `core` never sees JSON.
  - Its unchecked exceptions match the rest of the code (`RepositoryException`, `InvalidMetadataException`).
  - Java 21 is already required (ADR 0002).
  - Only `jackson-core` and `jackson-annotations` come with it.
- Parse into **typed, immutable DTO records** in `infrastructure.webscrobbler.parser`, which mirror the JSON shape and hold **only the fields Sonorune uses** (see the field-mapping table in `docs/integrations/web-scrobbler.md`). The rest of the code never handles raw JSON trees.
- **Unknown fields are ignored** (`FAIL_ON_UNKNOWN_PROPERTIES` off), so new Web Scrobbler fields never break parsing. **Missing fields become `null`** in the DTOs, and the adapter (M5) decides what that means.
- **Malformed input is rejected:**
  - not JSON, not a JSON object, wrong value types, or trailing content after the object → `MalformedPayloadException`, which the receiver turns into **400** (ADR 0008)
  - a missing or blank `eventName` also counts as malformed
- No polymorphic or default typing is enabled. The JSON can never choose which Java classes are created. The 64 KiB body limit (ADR 0005) and Jackson's default read constraints bound the work per request.
- The parser has no knowledge of what events *mean*. Turning DTOs into `PlayReport`s and playback updates is the adapter's job.

## Consequences

- New Web Scrobbler fields need no code change. Renamed or removed fields show up as `null`s, and the fixture-based tests catch that when the fixtures are refreshed.
- Code samples written for Jackson 2 use the old `com.fasterxml.jackson.databind` package. In this codebase, `databind` and `core` come from `tools.jackson.*`. Only annotations keep `com.fasterxml.jackson.annotation`.
- Dependabot updates Jackson with the other Gradle dependencies.
