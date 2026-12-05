# Contributing to Sonorune

Thanks for your interest in Sonorune! This guide explains how to propose changes.

By participating, you agree to follow the [Code of Conduct](CODE_OF_CONDUCT.md). To report a security problem, follow [SECURITY.md](SECURITY.md); please don't open a public issue for it.

## Before you start

- **Check the scope.** The MVP goal is a reliable, private, locally stored record of the five most recently played songs, with artwork, title, artist, and album. Features outside that goal (analytics, social features, cloud sync, accounts, extra providers) are out of scope for now. Open an issue to discuss larger ideas before writing code.
- **Look for an existing issue** before filing a new one, and comment on it if you plan to work on it.

## Development setup

You need JDK 21 (Temurin recommended). You don't need to install Gradle; use the included wrapper. See [docs/development](docs/development/README.md) for commands and reports.

```sh
./gradlew build      # what CI runs: formatting check, SpotBugs, tests, coverage
./gradlew :app:run   # launch the app
```

## Branches and pull requests

- `develop` is the integration branch. `main` holds releases only, so don't open pull requests against `main`.
- Create a focused branch from `develop` with a prefix that describes the change:
  - `feat/...` for new features
  - `fix/...` for bug fixes
  - `docs/...` for documentation
  - `chore/...` for build, CI, and tooling
  - `refactor/...` and `test/...` where they fit
- Open your pull request against `develop` and fill in the template.
- Keep each pull request to one logical change. Smaller pull requests are reviewed faster.

## Commits

- Write meaningful commit messages. A short imperative summary line is enough, for example `feat: parse Web Scrobbler scrobble events`. Add a body when the reason for the change isn't obvious.
- Make one logical change per commit.
- Commit in dependency order: every commit must build and pass `./gradlew build` on its own. A commit may use code added in an earlier commit, never code added in a later one. A commit that doesn't build breaks `git bisect` and fails CI's push check, even when the pull request as a whole passes.

## Code standards

- **Formatting:** run `./gradlew spotlessApply` before committing, or CI will fail. The style is google-java-format, AOSP (4-space indent).
- **Static analysis:** any SpotBugs finding fails the build. Fix the code where you can. If a suppression is truly needed, add it to `config/spotbugs/exclude.xml` with a comment explaining why.
- **Architecture:** follow the layer rules in the [architecture overview](docs/architecture/overview.md). `core` has no dependencies on JavaFX, JDBC, Jackson, or HTTP libraries. Controllers stay thin, and ViewModels call use cases, never repositories.
- **No frameworks:** don't add Spring, a DI framework, an ORM, or a connection pool. Use plain constructor injection.
- **Dependencies:** add a new third-party dependency only when it solves a real problem, and explain why in the pull request.
- **Threading:** never do network, database, or image work on the JavaFX Application Thread.
- **Errors:** never swallow exceptions silently. Log useful context through SLF4J.
- **Javadoc:** document public APIs and important interfaces.

## Tests

- Write tests together with the feature, covering failure paths as well as the happy path.
- Integration tests must use an isolated temporary database or directory, never real user data.
- Coverage reports are informational. There's no minimum threshold.

## Documentation and decisions

- Update docs in the same pull request as the code they describe.
- Record significant architectural decisions as an ADR in [docs/decisions](docs/decisions/README.md). To change a decision, add a new ADR that supersedes the old one.
- Add a line to the `[Unreleased]` section of [CHANGELOG.md](CHANGELOG.md) for user-visible changes.

## What not to commit

Never commit secrets or tokens, local `.db` files, cached artwork, or build output. Don't add third-party album artwork or fonts to the repository unless their license allows it.

## License

Sonorune is licensed under the [MIT License](LICENSE). By contributing, you agree that your contributions are licensed under the same terms.
