# Development

## Prerequisites

- JDK 21 (Temurin recommended). Gradle is **not** required; use the included wrapper.

## Common commands

| Command | What it does |
|---|---|
| `./gradlew build` | Compile, check formatting, run SpotBugs, run tests, write coverage reports |
| `./gradlew :app:run` | Launch the app |
| `./gradlew spotlessApply` | Reformat code (google-java-format, AOSP style, 4-space indent) |
| `./gradlew test` | Run tests only |

On Windows, use `gradlew.bat` from PowerShell or `./gradlew` from Git Bash.

## Reports

After a build, each module writes reports to `<module>/build/reports/`:

- `tests/test/index.html`: test results
- `jacoco/test/html/index.html`: coverage (informational, with no minimum)
- `spotbugs/main.html`: static analysis findings (any finding fails the build)

## Continuous integration

`.github/workflows/ci.yml` runs on every push and on pull requests to `develop` and `main`. It sets up JDK 21, runs `spotlessCheck`, then `build`, and uploads reports as an artifact. Dependabot opens weekly grouped updates for Gradle dependencies and GitHub Actions against `develop`.

For the branching workflow and pull request rules, see [CONTRIBUTING.md](../../CONTRIBUTING.md).

## SpotBugs suppressions

Add them to `config/spotbugs/exclude.xml`, each with a comment explaining why. Prefer fixing the code.

## Tool version notes

- google-java-format is pinned to **1.28.0** (the version bundled with Spotless 8.9). Newer releases (1.37.0) fail inside Spotless on JDK 21 with an `InvocationTargetException`. Test before bumping it.
