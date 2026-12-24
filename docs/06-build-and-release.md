# 6. Build, tests and release

To build and run the app on your computer, see [08-local-setup.md](08-local-setup.md).

## Automated tests

```bash
./gradlew testDebugUnitTest
```

- They run on the JVM, with no phone or emulator. The ones that touch the local database use [Robolectric](https://robolectric.org), with a real SQLite; the first run downloads its Android image.
- A test of a business rule starts with the rule's ID, for example `A7_accessNotGranted_explainsAndAllowsTryingAgain`. Rules get theirs in the stage that builds them, and every fixed bug gets one that reproduces it.
- Google is behind interfaces (`GoogleAccess`, `AccountReader`, `SpreadsheetGateway`, `GoogleHttp`), replaced by fakes in the tests.
- All test data is synthetic. Statement examples reproduce each format's layout with invented merchants and amounts.

## Continuous integration

GitHub Actions runs lint and the tests and builds both variants on every pull request and on `main`. The runner version is pinned (`ubuntu-24.04`), actions are pinned by commit SHA, the job only has `contents: read` permission and does not keep the repository credentials.

## Dependencies

- Versions live in the Gradle version catalog (`gradle/libs.versions.toml`).
- New or manually updated dependencies must have been published at least one week earlier.
- Dependabot covers Gradle and GitHub Actions, at most every 3 days, with a 3-day cooldown.

## Contributing

- Small pull requests, one feature each, from `main`; branches `feat/…`, `fix/…`, `docs/…`, `chore/…`, `test/…`.
- [Conventional Commits](https://www.conventionalcommits.org).
- Nothing reaches `main` without a pull request, green CI and the owner's merge (squash).
- Code and docs must agree: a change to a rule updates [03-domain-model.md](03-domain-model.md) in the same pull request.

## Release and installation

- Release builds are signed locally with a key kept outside the repository.
- Installation is by APK: the user opens the file on the phone and allows "install unknown apps".
- `versionName` follows the stage version ([07-roadmap.md](07-roadmap.md)); `versionCode` increases with every release.
