# 6. Build and release

## Continuous integration

GitHub Actions builds the app on every pull request and on `main`. The runner version is pinned (`ubuntu-24.04`), actions are pinned by commit SHA, the job only has `contents: read` permission and does not keep the repository credentials.

## Dependencies

- Versions live in the Gradle version catalog (`gradle/libs.versions.toml`).
- New or manually updated dependencies must have been published at least one week earlier.
- Dependabot covers Gradle and GitHub Actions, at most every 3 days, with a 3-day cooldown.

## Release and installation

- Release builds are signed locally with a key kept outside the repository.
- Installation is by APK: the user opens the file on the phone and allows "install unknown apps".
- `versionName` follows the stage version ([07-roadmap.md](07-roadmap.md)); `versionCode` increases with every release.
