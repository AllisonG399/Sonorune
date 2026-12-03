-- Implements ADR 0006
-- Must never be edited once applied
-- New changes go in future versions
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
