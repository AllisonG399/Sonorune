# 0003 – SQLite with plain JDBC and Flyway

- **Status:** Accepted
- **Date:** 2026-12-01

## Context

Sonorune is a single-user, local-first app. It needs durable, relational storage for tracks, artists, albums, and listening events, with integrity constraints and versioned schema changes. It must not need a database server.

## Decision

- **SQLite** as the embedded database file, stored in the per-OS application data directory.
- **Plain JDBC** with prepared statements, behind the repository ports defined in `core`. No ORM.
- **Flyway** migrations in `infrastructure/src/main/resources/db/migration`.
- **No connection pool** (for example HikariCP). A single local user does not need one.
- Foreign keys are enabled on every connection (`PRAGMA foreign_keys = ON`).

## Consequences

- SQL is explicit and reviewable. Repositories map rows to domain objects by hand.
- All schema changes go through migrations. Never edit an applied migration.
- Integration tests run against a temporary database file, never the user's real data.
- The detailed schema will be recorded in its own ADR in Phase 2.
