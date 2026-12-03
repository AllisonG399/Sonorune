# Sonorune

A local-first, open-source music listening tracker for desktop, built with Java and JavaFX. Tracks listening history through Web Scrobbler and stores it locally.

## What it does

[Web Scrobbler](https://github.com/web-scrobbler/web-scrobbler) (a browser extension) detects what you're playing on YouTube Music and sends webhook events to a small HTTP receiver that Sonorune runs on your own machine (`127.0.0.1` only). Sonorune saves each completed play to a local SQLite database and shows your **five most recently played songs** with album artwork, title, artist, and album.

- **Private:** no accounts, no telemetry, no cloud. Your history never leaves your computer.
- **Local:** everything lives in a SQLite file and an artwork cache on disk.
- **Open source:** MIT licensed.

## Status

Sonorune is in early development, and there's no release yet. The project foundation, the Web Scrobbler proof of concept, the domain model, the SQLite database layer, and the Web Scrobbler receiver are done: Sonorune already receives your plays, and saving them comes next. Next come the Web Scrobbler receiver, artwork, and the Recently Played window. The first release will also include an optional music card for your GitHub profile ([ADR 0007](docs/decisions/0007-github-music-card.md)).

## Building from source

You need JDK 21 (Temurin recommended). Gradle is included through the wrapper.

```sh
./gradlew build      # compile, check formatting, run SpotBugs and tests
./gradlew :app:run   # launch the app
```

On Windows, use `gradlew.bat` from PowerShell. See [docs/development](docs/development/README.md) for more.

## Documentation

- [Architecture overview](docs/architecture/overview.md)
- [Architectural decision records](docs/decisions/README.md)
- [Development guide](docs/development/README.md)
- [Changelog](CHANGELOG.md)

## Contributing

Contributions are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) and the [Code of Conduct](CODE_OF_CONDUCT.md). To report a security issue, follow [SECURITY.md](SECURITY.md).

## License

[MIT](LICENSE)
