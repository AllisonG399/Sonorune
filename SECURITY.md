# Security Policy

## Supported versions

Sonorune hasn't had a release yet. Until version 1.0, security fixes go into the `develop` branch and the next release.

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
- **Outbound requests.** Artwork downloads use HTTPS with timeouts and a maximum size, and the content is checked to be an image before it's cached.
- **Credentials.** Any future credentials (for example, a GitHub token for optional features) are kept in the operating system's secure storage, never in plaintext config or logs.

## Out of scope

- Attacks that require an attacker who already controls your user account or machine.
- Vulnerabilities in third-party software such as Web Scrobbler, your browser, or the JDK. Please report those to their maintainers.
