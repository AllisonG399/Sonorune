# 0006 – Domain model, identity rules, and database schema

- **Status:** Accepted
- **Date:** 2026-12-03

## Context

Sonorune stores listening history as artists, albums, tracks, and listening events ([ADR 0003](0003-sqlite-jdbc-flyway.md)). The Web Scrobbler spike ([ADR 0005](0005-webscrobbler-webhook-delivery-and-auth.md)) showed what real data looks like, and that it is messier than the wiki suggests:

- The same title arrives with different casing: `parsed.track` "Bad At Love" vs `processed.track` "Bad at Love".
- Accented names such as "ADÉLA" can be encoded in two Unicode forms that look identical but are different strings.
- The album for one song changes between events: `null`, then "The Marshall Mathers LP2", then "The Marshall Mathers LP2 (Deluxe)".
- Several performers arrive as one credit string, such as "NF & mgk" or "Qveen Herby & THOT SQUAD". There is no reliable separator.
- Duration and Last.fm artwork are often missing.
- Playing a song twice gives two scrobbles with different `metadata.startTimestamp` values.

The model has to decide when two incoming names mean the same thing, which text to show, and what to do when values conflict or are missing.

## Decision

**Model**

- `Artist`, `Album`, `Track`, and `ListeningEvent` are immutable records in `core.domain.model`. `Track` and `ListeningEvent` are separate: one song played five times is 1 track and 5 listening events.
- Each has a typed ID (`ArtistId`, `AlbumId`, `TrackId`, `ListeningEventId`) wrapping a positive `long` (the SQLite row ID), so IDs of different kinds can't be mixed up.

**Matching names (`NameKey`)**

- Names are compared using a `NameKey`, never the raw text. A key is the name after: Unicode NFC normalization, stripping surrounding whitespace, collapsing inner runs of whitespace to one space, and lowercasing with `Locale.ROOT`. So "Bad At Love" and "bad at  love " match.
- Matching is **case-insensitive**, but the stored display text is the **first-seen** text (surrounding whitespace removed). Later variants of the same name don't change what the UI shows.
- `Locale.ROOT` keeps keys identical on every machine. A default-locale lowercase would differ on, for example, Turkish systems.

**Identity rules**

- **Artist:** identified by its name key. A credit with several performers ("NF & mgk") is **one artist**, stored exactly as received and never split.
- **Track:** identified by **artist + title key**. The album is **not** part of a track's identity, because it changes between events for the same song.
- **Track album:** a track keeps the **first non-empty album** it is seen with. Later, different album values are ignored, so the album shown for earlier plays never changes after the fact.
- **Album:** identified by **artist + title key**. The title alone isn't enough, because different artists can have albums with the same title ("Greatest Hits"). The artist is the album artist, or the track's artist when the album artist is unknown (Web Scrobbler sends `albumArtist: null` for YouTube Music).
- **Listening event:** identified by **track + start time**. The start time is `metadata.startTimestamp` (when the play started), stored as UTC epoch seconds. `ListeningEvent` drops any fraction of a second, so the value read back from the database always equals the one that was saved. Its source (Web Scrobbler's `connector.id`, such as `youtube-music`) is optional, and a blank source counts as absent. This is the dedup key from ADR 0005: a genuine repeat play has a new start time, while a duplicate delivery has the same one.

**Missing and invalid data**

- Optional values (album, duration, artwork URL, source) are `Optional` in the model and nullable columns in the database. Absent values are stored as absent and never invented.
- A missing or blank **required** value from outside (track title, artist name, album title) throws `InvalidMetadataException`.
  - It is **unchecked** (`extends RuntimeException`), because only the M5 event processor handles it: the processor logs the rejected play and continues. The layers in between shouldn't have to declare it.
- An invalid **optional** value (a zero or negative duration, an artwork URL that isn't absolute `https`) never rejects a play. `PlayReport`, the provider-neutral input built by the Web Scrobbler adapter, turns it into an absent value (and strips text, turning blank text into absent). The entities reject such values with `IllegalArgumentException`, as a guard against programming errors.
- A track's album can only be set once (`Track.withAlbumIfAbsent`), which returns a new `Track` instead of changing the existing one.
- A null **ID** is a programming error, not bad data, and throws `NullPointerException`. An ID that isn't positive throws `IllegalArgumentException`.

**Input and read models**

- `PlayReport` is one reported play before anything is saved. It has no IDs, and it holds names rather than entities. The album belongs to the album artist when one is reported, otherwise to the track's artist (`PlayReport.albumOwnerName()`).
- `RecentPlay` is one row of the recently played list. The repository builds it in a single query joining event, track, artist, and album, so the UI never assembles entities or sees IDs.

**Repository ports**

- `core.ports` defines `ArtistRepository`, `AlbumRepository` and `TrackRepository` (each with `findOrCreate`, matching by `NameKey`; tracks also have `update` for the optional values) and `ListeningEventRepository` (`saveIfAbsent`, which deduplicates atomically and returns whether the play was new, and `findMostRecent`, which returns `RecentPlay` rows ordered by `playedAt`).
- Repositories wrap storage failures in the unchecked `RepositoryException`, so nothing outside `infrastructure` depends on JDBC. All repository methods block and must never run on the JavaFX Application Thread.

**Schema**

Flyway creates these tables in M3 (`feat/sqlite-persistence`, migration `V1`). Foreign keys are enforced on every connection (`PRAGMA foreign_keys = ON`, [ADR 0003](0003-sqlite-jdbc-flyway.md)).

```sql
CREATE TABLE artist (
    id        INTEGER PRIMARY KEY,
    name      TEXT    NOT NULL,          -- first-seen display text
    name_key  TEXT    NOT NULL UNIQUE    -- NameKey.value()
) STRICT;

CREATE TABLE album (
    id        INTEGER PRIMARY KEY,
    artist_id INTEGER NOT NULL REFERENCES artist (id),
    title     TEXT    NOT NULL,
    title_key TEXT    NOT NULL,
    UNIQUE (artist_id, title_key)
) STRICT;

CREATE TABLE track (
    id               INTEGER PRIMARY KEY,
    artist_id        INTEGER NOT NULL REFERENCES artist (id),
    title            TEXT    NOT NULL,
    title_key        TEXT    NOT NULL,
    album_id         INTEGER REFERENCES album (id),
    duration_seconds INTEGER CHECK (duration_seconds > 0),
    artwork_url      TEXT,
    UNIQUE (artist_id, title_key)
) STRICT;

CREATE TABLE listening_event (
    id          INTEGER PRIMARY KEY,
    track_id    INTEGER NOT NULL REFERENCES track (id),
    played_at   INTEGER NOT NULL,        -- UTC epoch seconds, when the play started
    source      TEXT,
    received_at INTEGER NOT NULL,        -- UTC epoch seconds, when Sonorune saved it
    UNIQUE (track_id, played_at)
) STRICT;

CREATE INDEX listening_event_recent ON listening_event (played_at DESC, id DESC);
```

- **Primary keys:** `INTEGER PRIMARY KEY` lets SQLite assign row IDs from 1, which the typed IDs wrap. `AUTOINCREMENT` isn't used: it only prevents reuse of deleted IDs, and history rows are never deleted.
- **Key columns:** each name is stored twice: the first-seen display text, and its `NameKey` in a `_key` column that carries the unique constraint. `COLLATE NOCASE` was rejected because it only folds ASCII letters, so "ADÉLA" vs "adéla", the two Unicode forms of "É", and repeated inner spaces would all create duplicates. The matching rule stays defined once, in `NameKey`.
- **Unique constraints** enforce the identity rules, even when two deliveries arrive at the same moment. `UNIQUE (track_id, played_at)` is what makes `ListeningEventRepository.saveIfAbsent` atomic (`INSERT ... ON CONFLICT DO NOTHING`).
- **Nullable columns** are exactly the `Optional` values. `CHECK (duration_seconds > 0)` repeats the model's rule; a `NULL` duration still passes.
- **Times** are UTC epoch seconds in `INTEGER` columns. `received_at` records when Sonorune saved the play, for diagnosing late or out-of-order deliveries. History is always ordered by `played_at`. The repository sets `received_at` from an injected `java.time.Clock`, so tests control it.
- **Index:** `listening_event_recent` serves "most recent plays" (ordered by `played_at`, then newest saved first) without sorting the whole table. The unique constraint's own index starts with `track_id`, so it can't serve that query.
- **`STRICT` tables** make SQLite reject values of the wrong type instead of silently storing them. They need SQLite 3.37 or newer; M3 checks that the bundled sqlite-jdbc version meets this.

## Consequences

- One artist and one track row per real-world artist and song, even when casing, whitespace, or Unicode form vary between events.
- Text shown in the UI is stable: it is the first version seen, not whatever arrived most recently.
- Credits with several performers can't be browsed per performer. That's acceptable for the MVP (five recent plays) and can be revisited later with a new ADR.
- If the first album seen for a track is wrong, it stays wrong until a future feature lets the user correct it.
- Two different songs with the same title by the same artist (for example a live version with an identical title) are treated as one track. In practice Web Scrobbler and YouTube Music usually label such versions differently ("(Live)").
- Matching and identity rules live in `core` and are unit-tested there. The database enforces the same rules with unique constraints on the key columns, so the two must stay in step: changing `NameKey` normalization later requires a migration that recomputes every `_key` column.
- Changing the schema means adding a new Flyway migration, never editing `V1` once it has been applied.

## Addendum (2026-12-03, M5)

The "first non-empty album wins" rule also applies to a track's **duration** and **artwork URL**: a track takes each of them from the first play that has a usable value (`Track.withDurationIfAbsent`, `Track.withArtworkUrlIfAbsent`), and later, different values are ignored. Reasons: the spike showed both are often missing on a song's first play ("The Fool" had no duration), and keeping the first known value means what the UI shows never changes after the fact, as for names and albums. `ListeningEventProcessor` applies all three rules and writes the track only when one of them added something.
