# 0017 – Storing the GitHub card's token with java-keyring

- **Status:** Accepted
- **Date:** 2026-12-04

## Context

Publishing the music card (ADR 0007) needs a GitHub token: a fine-grained personal access token limited to the profile repository, with only "Contents: read and write", and an expiry date. CLAUDE.md and ADR 0007 require that it is kept only in the operating system's secure storage, never in a file, `java.util.prefs`, a log, or an exception message. Java has no built-in way to reach that storage, so a library is needed, and CLAUDE.md asks for a reason for every new dependency.

Options considered (M9):

| Option | For | Against |
|---|---|---|
| **`java-keyring`** | One API for Windows Credential Manager, the macOS Keychain, and the Linux Secret Service; the entry is visible and removable in the system's own tool | Seven transitive libraries, five of them only for Linux and macOS; a small project (last copyright 2023, 8 open issues, not archived) |
| `jna-platform` alone | One well-maintained library; Windows' DPAPI encryption | Windows only; the token wouldn't show in Credential Manager |
| Git's credentials (`git credential fill`) | Sonorune stores no secret | Needs Git; gives Sonorune the user's whole Git sign-in instead of a token for one repository |
| Pushing with Git | No token at all | Needs Git and a local clone; messier failures |
| Microsoft's `credential-secure-storage-for-java` | MIT, three systems | Archived on 2025-03-07: no more fixes |

The maintainer chose `java-keyring` so that macOS and Linux work too.

## Decision

- **`java-keyring` 1.0.4**, in `infrastructure` only, behind core's `CardTokenStore` port (`save`, `load`, `remove`). Nothing else in Sonorune sees the library, so it can be replaced without touching the rest.
- **The entry:** service `Sonorune`, account `GitHub card token`. On Windows it appears in *Control Panel → Credential Manager → Windows Credentials → Generic Credentials* as **`Sonorune|GitHub card token`**, where the user can see and remove it.
- **`CardToken`** (`core.domain.model`) wraps the secret: it checks that the value looks like a GitHub token (20 to 255 letters, digits, and underscores, after removing whitespace copied along with it), and `toString()` never reveals it. Only `value()` gives it out, for the HTTP header that needs it.
- **No secret in errors or logs:** failures from the keyring are reported as `CardTokenStoreException` with a plain message and only the underlying exception's type. The native message isn't passed on, so nothing secret can travel along. A stored value that isn't a valid token is treated as "not set".
- **Testing never touches the real storage by default.** Unit tests use an in-memory stand-in. One check against the real keyring, using a separate throwaway entry (`Sonorune check|throwaway`) that it removes again, runs only on request: `./gradlew :infrastructure:test --tests "*SystemKeyringCheckTest" -PkeyringCheck`. *Checked by the maintainer on 2026-12-04 on Windows 11:* the build succeeded, the entry `Sonorune check|throwaway` appeared under *Generic Credentials* in Credential Manager, and it was removed again.

**Licenses** (all permissive and compatible with Sonorune's MIT license; their notices must ship with the installers, M10):

| Library | Version | License | Needed on |
|---|---|---|---|
| `com.github.javakeyring:java-keyring` | 1.0.4 | BSD 3-Clause | all systems |
| `net.java.dev.jna:jna`, `jna-platform` | 5.13.0 | Apache 2.0 or LGPL 2.1+; used under Apache 2.0 | all systems |
| `de.swiesend:secret-service` | 1.8.1 | MIT | Linux |
| `com.github.hypfvieh:dbus-java-core`, `dbus-java-transport-native-unixsocket` | 4.2.1 | MIT | Linux |
| `at.favre.lib:hkdf` | 1.1.0 | Apache 2.0 | Linux |
| `pt.davidafsilva.apple:jkeychain` | 1.1.0 | BSD 2-Clause | macOS |

## Consequences

- **What it protects against:** the token never sits in plain text in Sonorune's files, so it can't leak through synced folders, backups, screenshots, or bug reports; other user accounts and someone reading the disk can't read it (the system encrypts it with the user's sign-in).
- **What it doesn't:** `java-keyring`'s own documentation says that for apps installed with MSI or EXE installers (as `jpackage` makes them), Credential Manager offers no protection from other programs running as the same user; only signed MSIX packages get more. This is true of every option available to such an app, Git included. The token's narrow scope (one repository, contents only) and expiry date are what limit the damage, which is why the setup guide insists on them.
- Several transitive libraries are old (JNA 5.13.0 and dbus-java 4.2.1 from 2023). Dependabot watches them; a newer JNA can be required directly if a security fix needs it.
- Sonorune's installers grow by a few megabytes, mostly JNA's native parts.
