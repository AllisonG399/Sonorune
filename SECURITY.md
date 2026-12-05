# Security Policy

## Supported versions

| Version | Supported |
|---|---|
| 0.1.x (the latest release) | Yes |
| Anything older, or a build from source | Update to the latest release |

Until version 1.0, only the latest release gets security fixes: they go into the `develop` branch and ship in the next release.

**Downloads.** Get Sonorune only from this repository's [Releases](https://github.com/AllisonG399/Sonorune/releases) page. Each installer is built by the release workflow on GitHub's own runners and comes with its SHA-256 checksum: check it with `Get-FileHash` before installing. The installer isn't code-signed yet, so Windows shows "Unknown publisher"; the checksum is how you know the file is the one the workflow built ([ADR 0018](docs/decisions/0018-packaging-and-release.md)).

## Reporting a vulnerability

**Please don't report security vulnerabilities in public issues, discussions, or pull requests.**

Report them privately through GitHub instead:

1. Go to the repository's **Security** tab.
2. Click **Report a vulnerability**.
3. Describe the problem, the affected version or commit, the steps to reproduce it, and its possible impact.

You can expect an acknowledgement within 7 days. We'll keep you updated as we investigate, and we'll credit you in the release notes unless you'd rather stay anonymous. Please give us a reasonable amount of time to release a fix before you disclose the issue publicly.

## Security model

Sonorune is a local-first desktop app. These are the guarantees it aims for, and a report that any of them doesn't hold is in scope:

- **Local-only receiver.** The webhook receiver binds to `127.0.0.1` only, never to all interfaces. It limits request size, applies timeouts, and handles malformed JSON safely.
- **No telemetry.** There are no accounts and no central server, and nothing is sent anywhere unless you explicitly configure it.
- **Local data.** Listening history is stored in a local SQLite database, and all queries use prepared statements.
- **Outbound requests.** Artwork downloads use HTTPS with timeouts and a maximum size, only from allowlisted hosts, and the content is checked to be an image before it's cached. The optional GitHub card talks only to `https://api.github.com`, with timeouts, a cap on what it reads back, and without following redirects.
- **The GitHub token** (only if you turn on the GitHub card): a fine-grained token limited to one repository with "Contents: read and write". It is kept only in the operating system's secure storage (Windows Credential Manager, macOS Keychain, Linux Secret Service), never in a file, the settings, a log, an error message, or a URL; it is sent only in the `Authorization` header to GitHub. Any program running as your own user can read entries in that storage, so the token's narrow scope and expiry date are what limit the damage if it leaks ([ADR 0017](docs/decisions/0017-token-storage.md)).
- **Logs.** The log file stays in Sonorune's data folder and is never uploaded. It contains song titles and the data folder's path, never a token ([ADR 0013](docs/decisions/0013-logging.md)). Check it before attaching it to a report.

## If your GitHub token leaks

1. **Revoke it on GitHub:** *Settings → Developer settings → Personal access tokens → Fine-grained tokens*, select the token, and click **Delete** (or **Revoke**). It stops working at once.
2. **Remove it from Sonorune:** *Settings → GitHub card → Remove token* (or delete `Sonorune|GitHub card token` in Credential Manager).
3. **Check your profile repository's recent commits** for anything you didn't make. The token could only change files in that one repository.
4. Create a new token the same way and save it, if you want to keep the card.

## Out of scope

- Attacks that require an attacker who already controls your user account or machine.
- Vulnerabilities in third-party software such as Web Scrobbler, your browser, or the JDK. Please report those to their maintainers.
