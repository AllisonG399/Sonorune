# 0016 – Database health: integrity check, backups, and keeping on receiving

- **Status:** Accepted
- **Date:** 2026-12-04

## Context

The listening history is one SQLite file, `sonorune.db`, and may hold years of plays. Until M8, Sonorune migrated it at startup without checking it first and without a copy, and if it couldn't be opened or migrated, `AppServices.start()` failed before the webhook receiver started: plays weren't even received. A damaged file would have been written to, and the window only said "Couldn't read your listening history". Pending plays (ADR 0015) keep plays safe when a *save* fails, but only if the receiver runs.

## Decision

- **Check at startup.** `DatabaseSetup.prepare()` (`infrastructure.database.configuration`) runs SQLite's `PRAGMA quick_check` on an existing file. It reports one of three states (`DatabaseStatus`): **ready**; **damaged** (the check found problems, or the file isn't a database: `SQLITE_CORRUPT`, `SQLITE_NOTADB`); or **unavailable** (it can't be opened, for example locked by another program, or the upgrade failed). It never throws.
- **Back up before every schema upgrade.** If migrations are pending for a history that already has a schema, the file is first copied to the `backups` folder in the data folder with SQLite's `VACUUM INTO ?` (a consistent copy, with the path as a bound parameter), named `sonorune-<UTC time>-before-upgrade.db`. Only the newest 3 backups are kept. If the backup fails, the upgrade doesn't run. A new, empty history needs no backup.
- **Keep receiving, whatever happens.** `AppServices.start()` starts the webhook receiver even when the history isn't ready, so no play is refused. While it isn't ready, `SqliteConnectionFactory` is *closed* to the repositories: every attempt to read or write plays fails at once, so nothing is written into a damaged file, and new plays wait as pending plays (ADR 0015). Checking, backing up, and migrating use separate maintenance connections.
- **Recover by itself where possible.** Every 5 minutes (with the pending-play retry), a history that isn't ready is checked again. Once it is ready, the repositories are let back in, the waiting plays are saved, and the window loads the list. An unavailable history (a locked file) recovers this way without the user doing anything.
- **Say what's wrong, in place of the list.** The window shows a specific message instead of the general error:
  - damaged: the history is damaged and can't be shown or added to; new plays are kept safe; to fix it, quit Sonorune and replace `sonorune.db` with a copy from the `backups` folder, or move it away to start a new history; Settings → Open log folder has the details.
  - unavailable: Sonorune can't open the history right now (another program may be using it); new plays are kept safe and added automatically once it's available again.
- `AppServices.addDatabaseStatusListener` tells the window about the status at startup and whenever it changes.

## Consequences

- A damaged history is never written to, and never stops plays from being received.
- Every future schema upgrade (V2 and later) can be undone by restoring a backup. Tests prove this with a test-only `V2` migration.
- Repairing a damaged file is left to the user (restore a backup or start a new history); Sonorune doesn't attempt automatic repair, which could lose more data.
- `quick_check` reads the whole file once per start. For a history of a few hundred thousand plays this takes well under a second.
- Backups are only made before upgrades, not on a schedule. Regular backups (for example, a copy at each start) could be added later if wanted.
