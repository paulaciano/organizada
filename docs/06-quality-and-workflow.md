# 6. Quality and workflow

## Tests

| Kind | What | Runs |
|---|---|---|
| JVM unit tests | Domain: normalization and rule matching (R), imputed month (M), statement parsers and totals checks (S), pending logic (P), budget math (B), conflict resolution (Y4) | CI and locally |
| Robolectric tests | Room DAOs, outbox ordering, repositories, PDF text extraction on synthetic PDFs | CI and locally |
| Gateway tests | Sheets/Drive gateway against a fake implementation of the same interface | CI and locally |
| Manual tests | Real Google account, development spreadsheet, real phone | Before closing each phase |

- Every business rule has at least one test whose name starts with its ID (for example `S4_rejectsWhenBlockTotalDoesNotMatch`).
- Every fixed bug gets a test that reproduces it.
- No skipped tests.
- Statement fixtures are **synthetic**: they reproduce each format's layout (sections, columns, number and date formats, multiple purchase blocks, installments, USD lines, refunds) with invented merchants and amounts. Real statements are only used manually and never enter the repository.
- Amounts use `BigDecimal` (or integer cents), never floating point.

## Continuous integration

GitHub Actions on every pull request and on `main`:

- `./gradlew lint testDebugUnitTest assembleDebug`
- Runner pinned (`ubuntu-24.04`), actions pinned by commit SHA, `permissions: contents: read`, `persist-credentials: false`, retries when downloading dependencies.
- No emulator in CI; instrumented tests are not used.

## Dependencies

- Versions in the Gradle version catalog.
- New or manually updated dependencies must have been published at least one week earlier.
- Dependabot for Gradle and GitHub Actions, at most every 3 days, with a 3-day cooldown.

## Workflow

- Small pull requests, one feature each, from `main`; branches `feat/…`, `fix/…`, `docs/…`, `chore/…`, `test/…`.
- Conventional Commits.
- Nothing reaches `main` without a pull request, green CI and the owner's merge (squash).
- Code and docs must agree: a change to a rule updates [03-domain-model.md](03-domain-model.md) in the same pull request.
- The last pull request of each phase updates `CHANGELOG.md`, the README and the app version. Tags are created after merge.

## Release and installation

- Release builds are signed locally with a key kept outside the repository.
- Installation is by APK (USB, or a file sent to the user who installs it allowing "install unknown apps").
- `versionName` follows the stage version ([07-roadmap.md](07-roadmap.md)); `versionCode` increases with every release.
