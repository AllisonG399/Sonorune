## Summary

<!-- What does this change do, and why? -->

Closes #

## Type of change

- [ ] Feature
- [ ] Bug fix
- [ ] Documentation
- [ ] Build, CI, or tooling
- [ ] Refactor or tests

## Checklist

- [ ] The pull request targets `develop`, not `main`.
- [ ] I ran `./gradlew spotlessApply` and `./gradlew build` passes locally.
- [ ] I added or updated tests, including failure paths.
- [ ] I updated the docs and `CHANGELOG.md` where relevant.
- [ ] I added an ADR in `docs/decisions/` if this changes an architectural decision.
- [ ] No secrets, local `.db` files, cached artwork, or build output are included.
- [ ] Layer rules hold: `core` has no JavaFX, JDBC, Jackson, or HTTP dependencies, and controllers don't touch repositories.
- [ ] Network, database, and image work stays off the JavaFX Application Thread.

## Notes for reviewers

<!-- Anything that needs special attention, plus screenshots for UI changes. -->
