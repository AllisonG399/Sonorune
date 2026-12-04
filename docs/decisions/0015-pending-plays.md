# 0015 – Never lose a scrobble: pending plays

- **Status:** Accepted
- **Date:** 2026-12-04

## Context

Web Scrobbler sends each play once and never retries (ADR 0005). Until M8, if SQLite couldn't save a scrobble (disk full, the file locked by another program, a damaged database), Sonorune replied 500 (ADR 0008). Web Scrobbler then showed an error, but the play was gone for good. For an app whose purpose is a reliable record of what was played, that was the largest remaining risk of losing data.

## Decision

- **A fallback store.** A new port, `PendingPlayStore` (`core.ports`), keeps plays that couldn't be saved yet. Its implementation, `JsonLinesPendingPlayStore`, is a small text file in the data folder, `pending-plays.jsonl`, one play per line, in plain JSON. It is deliberately simpler than the database:
  - Adding a play appends one line and forces it to disk before the webhook gets its reply.
  - Removing plays rewrites the file through a temporary file and an atomic move; the file is deleted once nothing is waiting.
  - A line it can't read is logged and kept as it is, never thrown away.
- **`PlayRecorder`** (`core.application.service`) records each play through the existing `ListeningEventProcessor`. If the history can't be written (`RepositoryException`), it keeps the play in the pending store and reports the new outcome `PENDING`. Only if the play can't even be kept does it fail.
- **Retries.** `PlayRecorder.retryPending()` saves the waiting plays, oldest first, at startup and every 5 minutes while Sonorune runs. It stops at the first storage failure (the history is evidently still unavailable). A retried play keeps its original start time, so it lands in the right place in the history; duplicates are recognised as usual; and listeners (the window, the artwork download) are told about it like about any new play.
- **Replies (changes ADR 0008).** A play kept as pending is safe, so Web Scrobbler gets **200**. It gets **500** only when the play could neither be saved nor kept, which is the only case in which it is lost.
- **Privacy.** The file holds the same song details as the database, stays in the data folder, and is never sent anywhere.

## Consequences

- A temporary database problem no longer loses plays; they appear in the history once it works again, at their original times.
- A play may sit in the pending file for up to 5 minutes (or until the next start) before it shows in the window. The log says when a play was kept and when waiting plays were saved.
- If the database can't be opened or migrated at startup, the receiver doesn't start at all yet, so plays aren't received. Handling that case (keep receiving into the pending file, show a database problem in the window) is part of the database health work in M8.
- A pending play that is already in the history (for example, saved just before a crash) is recognised as a duplicate and removed.
