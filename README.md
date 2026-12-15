# Sonorune

A local-first, open-source music listening tracker for desktop, built with Java and JavaFX. Tracks listening history through Web Scrobbler and stores it locally.

<img src="docs/images/sonorune-cover.png" alt="The Sonorune window showing the song playing now and the five most recent plays" width="600">

**Sonorune tracks what you listen to on YouTube Music, stores it locally in SQLite, and keeps a "currently listening" card on your GitHub profile up to date. No account, no subscription.**

## What it does

[Web Scrobbler](https://github.com/web-scrobbler/web-scrobbler) (a browser extension) detects what you're playing on YouTube Music and sends webhook events to a small HTTP receiver that Sonorune runs on your own machine (`127.0.0.1` only). Sonorune saves each completed play to a local SQLite database and shows your **five most recently played songs** with album artwork, title, artist, and album.

- **Private:** no accounts, no telemetry, no cloud. Your history never leaves your computer, unless you turn on the optional GitHub card.
- **Local:** everything lives in a SQLite file and an artwork cache on disk.
- **Reliable:** a play is never lost because the database had a problem; it is kept and saved later. Sonorune can keep recording in the system tray with its window closed.
- **Open source:** MIT licensed.

## Status

**Version 0.1.0 is the first release**, for Windows. It records your plays, shows what you're listening to and your five most recent plays with their covers, can keep recording in the system tray and start when you sign in, keeps a log, protects your history, and can publish a music card to your GitHub profile. macOS and Linux can run it from source for now.

## Install (Windows)

You need Windows 10 or 11 (64-bit); Sonorune is tested on Windows 11. Java is included, so there is nothing else to install.

1. **Download** `Sonorune-<version>.msi` from the [latest release](https://github.com/AllisonG399/Sonorune/releases/latest).
2. **Check the download** (optional): in PowerShell, `Get-FileHash .\Sonorune-0.1.0.msi` must show the SHA-256 printed in the release notes.
3. **Open the installer.** The installer isn't code-signed yet, so Windows may warn you first:
   - *"Windows protected your PC"* (SmartScreen): click **More info**, then **Run anyway**.
   - *"Do you want to allow this app to make changes?"* with **Unknown publisher**: click **Yes**. Sonorune installs for all users in `C:\Program Files\Sonorune`, which needs permission once per install or update.
4. **Start Sonorune** from the Start menu or the desktop shortcut.
5. **Connect Web Scrobbler** (one time): install the [Web Scrobbler](https://github.com/web-scrobbler/web-scrobbler) extension in your browser, click **Copy** next to the webhook URL in Sonorune's **Settings**, and in Web Scrobbler's settings add a **Webhook** with that URL. Then play something on YouTube Music: it shows up in Sonorune once you've heard half the song. Details: [Web Scrobbler integration](docs/integrations/web-scrobbler.md).

**Keep it recording.** Sonorune only records while it runs. In **Settings**, turn on *Keep recording when the window is closed* to keep it in the system tray, and *Start Sonorune when I sign in to Windows* to have it start by itself (quietly in the tray, when the first setting is on).

**Update** by opening the newer installer; it replaces the installed version. **Uninstall** from Windows Settings → Apps → Installed apps → Sonorune. Turn off *Start Sonorune when I sign in to Windows* first, or Windows keeps a harmless startup entry that points nowhere.

**Your data stays yours.** Installing, updating, and uninstalling never touch your history: it lives in `%LOCALAPPDATA%\Sonorune` (the database, covers, settings, logs, and backups). To remove everything after uninstalling, delete that folder, and, if you used the GitHub card, the `Sonorune|GitHub card token` entry in Credential Manager (and revoke the token on GitHub).

## Show your music on your GitHub profile

Sonorune can keep a music card in your GitHub profile repository up to date: the song you're listening to (or your latest play) and your five most recent plays, in Sonorune's look. It is **off until you turn it on**.

1. **Create a token on GitHub.** In Sonorune, open **Settings → GitHub card → How to create a token** (GitHub's page for a *fine-grained personal access token*) and choose:
   - **Repository access:** *Only select repositories*, and only your profile repository (the one named like your username)
   - **Repository permissions → Contents:** *Read and write*; leave everything else at *No access*
   - **Expiration:** a date you'll remember; when it passes, create a new token the same way
2. **Save it in Sonorune:** paste it into **Token** and click **Save token**. Sonorune keeps it only in your system's secure storage (Windows Credential Manager, the macOS Keychain, or the Linux Secret Service), never in a file or a log; the window only says whether a token is saved. On Windows, you'll find it in Credential Manager as `Sonorune|GitHub card token`.
3. **Enter the repository** (owner and name; the path defaults to `assets/currently-listening.svg` and the branch to `main`) and click **Save repository**.
4. **Open preview** shows the card in your browser without publishing it.
5. **Turn it on** with *Publish my music card to my GitHub profile*, and click **Publish now** for the first time.
6. **Show it in your profile README**, if it isn't there already:
   ```markdown
   ![What I'm listening to](assets/currently-listening.svg)
   ```

From then on, Sonorune publishes the card while it runs: at most every 10 minutes, and only when something changed. Each update is one commit, "🎵 Update currently listening". If something goes wrong (an expired token, no access, GitHub unreachable), the Settings section says so in plain words.

**To stop:** untick the checkbox. **To remove the token:** click *Remove token* (or delete the entry in Credential Manager), and revoke it on GitHub under *Settings → Developer settings → Personal access tokens*.

Details: [ADR 0007](docs/decisions/0007-github-music-card.md) (the card), [ADR 0017](docs/decisions/0017-token-storage.md) (the token), [the card's design](docs/integrations/github-card.md).

## Building from source

To run the latest code, or on macOS and Linux: you need JDK 21 (Temurin recommended). Gradle is included through the wrapper.

```sh
./gradlew build      # compile, check formatting, run SpotBugs and tests
./gradlew :app:run   # launch the app
```

On Windows, use `gradlew.bat` from PowerShell. See [docs/development](docs/development/README.md) for more, including building the installer, and [RELEASING.md](RELEASING.md) for how a release is made.

## Documentation

- [Architecture overview](docs/architecture/overview.md)
- [Architectural decision records](docs/decisions/README.md)
- [Development guide](docs/development/README.md)
- [Changelog](CHANGELOG.md)
- [Third-party notices](THIRD-PARTY-NOTICES.md)
- [Releasing](RELEASING.md)

## Contributing

Contributions are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) and the [Code of Conduct](CODE_OF_CONDUCT.md). To report a security issue, follow [SECURITY.md](SECURITY.md).

## License

[MIT](LICENSE)
