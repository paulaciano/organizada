# Architecture Decision Records

| ADR | Title | Status |
|---|---|---|
| [0001](0001-native-android-kotlin-compose.md) | Native Android app in Kotlin with Jetpack Compose, single module | Accepted |
| [0002](0002-spreadsheet-source-of-truth-with-local-copy.md) | The spreadsheet is the source of truth; the app works on a local copy with an outbox | Accepted |
| [0003](0003-drive-file-scope-and-spreadsheet-discovery.md) | `drive.file` scope and finding the spreadsheet by a hidden marker | Accepted |
| [0004](0004-sync-conflict-resolution.md) | Rows are matched by ID; a pending local change wins, otherwise the spreadsheet wins | Accepted |
| [0005](0005-on-device-statement-parsing.md) | Statement PDFs are parsed on the phone, one parser per format | Accepted |
| [0006](0006-card-movements-imputed-to-due-month.md) | Card statement movements are imputed to the month the statement is due | Accepted |
| [0007](0007-distribution-and-google-access.md) | Distribution as an APK; Google consent screen published for any account | Accepted |
| [0008](0008-no-personal-data-in-repository.md) | No personal data in the repository; synthetic test data and rules kept in the spreadsheet | Accepted |
| [0009](0009-rules-match-what-was-bought-first.md) | Rules look at what was bought before the merchant | Accepted |

New ADRs use [template.md](template.md). Until the first production release, an ADR is updated in place when its decision changes. After that, an accepted ADR is not edited: a new one supersedes it.
