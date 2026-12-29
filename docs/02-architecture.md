# 2. Architecture

## Overview

A single-module Android app. The **spreadsheet is the source of truth**; the app keeps a **local copy** (Room) that the UI reads and writes, and a **queue of pending changes** (outbox) that a background worker uploads in order. Everything works offline.

```mermaid
flowchart LR
    subgraph Phone["Android app"]
        UI["UI<br/>Jetpack Compose + ViewModels"]
        Domain["Domain<br/>pure Kotlin: rules engine, months,<br/>statement parsers, budget math"]
        Local[("Local copy<br/>Room")]
        Outbox[("Outbox<br/>pending changes")]
        Sync["Sync worker<br/>WorkManager"]
        Pdf["PDF text extraction<br/>PdfBox-Android"]
        Auth["Google sign-in<br/>+ authorization"]
    end
    subgraph Google["User's Google account"]
        Drive["Drive API<br/>(drive.file)"]
        Sheets["Sheets API"]
        Sheet[("Organizada - Finanzas")]
    end
    UI --> Domain
    UI --> Local
    Domain --> Local
    Local --> Outbox
    Outbox --> Sync
    Pdf --> Domain
    Sync --> Sheets --> Sheet
    Sync --> Drive --> Sheet
    Auth --> Sync
```

## Layers

| Layer | Responsibility | Depends on |
|---|---|---|
| `ui` | Screens (Month, Movements, Entry, To review, More, Import), navigation, ViewModels | `domain`, `data` |
| `domain` | Business rules with no Android dependency: text normalization and rule matching, imputed month, statement parsing from extracted text, totals checks, budget and result math, pending-statement logic | nothing |
| `data` | Room database and DAOs, outbox, repositories, Sheets/Drive gateway, spreadsheet layout and bootstrap, PDF text extraction | `domain` |
| `sync` | WorkManager worker: read the spreadsheet, upload the outbox, merge into the local copy | `data` |

`domain` is pure Kotlin, with no Android dependency, so its rules are tested with fast JVM unit tests. Statement parsers receive the PDF already extracted as positioned text (words with their x coordinate), so they are tested without real PDFs. Amounts are `BigDecimal` or integer cents, never floating point.

Dependencies are wired by hand in an application-level container (`AppContainer`): the app is small and does not need a DI framework.

## Main flows

### Write (entry, edit, delete, import)

```mermaid
sequenceDiagram
    participant UI
    participant Repo as Repository
    participant DB as Room
    participant W as Sync worker
    participant S as Spreadsheet
    UI->>Repo: save movement
    Repo->>DB: one transaction: upsert row + enqueue change
    DB-->>UI: list and totals update at once
    Repo->>W: request sync (unique work)
    W->>S: when online: apply queued changes in order, by ID
    W->>DB: mark changes as done
```

### Sync
It runs when the app opens or comes back to the front, after a change, and with "Sync now". Without a connection it waits for one, even with the app closed. One sync at a time:

1. Checks that the spreadsheet is not in the trash (A9) and reads its tabs. Volume is small (around a hundred movements a month), so a full read is simpler and safer than incremental reads.
2. Finds the row of each waiting change by ID and sends all of them, plus what hand-made rows lack (Y5), in a single batch: it is applied whole or not at all. The batch also adds the months missing in Presupuesto (B1). Just before sending it, reads the rows again: if anything changed, it starts over, because the batch goes by row number ([ADR-0004](adr/0004-sync-conflict-resolution.md)).
3. Merges what it read into the local copy in one transaction. Rows changed in the app before or during the sync keep the local version (Y4), and so do rows with a value the app does not understand (Y6). Rules are synced the same way, found by their normalized pattern (R9), in the same batch as the movements, and so are the imported statements, found by ID, and the Budgets, found by category and month. The phone stores only the ones the user typed: the default ones are calculated from the movements (B2).

If the answer to step 2 is lost, the next sync finds those rows by ID and updates them instead of adding them again (Y9). Failures of the connection or of Google's servers are retried later; the ones only the user can solve (access lost, spreadsheet missing, a column removed) are shown in the app.

### Statement import
PDF → text extraction (on the phone) → format detection → parser → totals check → rule matching → search for expenses already entered by hand → preview → on confirmation, one local transaction with all lines plus the outbox entries. Nothing is saved if a sync changed those movements in the meantime: the preview is updated and the user saves again. The PDF itself is never stored or uploaded.

## Sign-in
Choosing the account and granting access to Drive are a single step: the app asks `AuthorizationClient` for the `drive.file` scope and gets an access token. The account's email, shown to the user, comes from the Drive API (`about.get`), so no profile scope is needed. When the app opens it asks again without showing anything; if access is still granted, the user goes straight in. A token rejected by Google is dropped from the cache and requested once more.

Once a phone has signed in, the app opens from the local copy without waiting for Google, so it also opens offline. The sync worker asks for the token on its own; if access is no longer granted, changes stay in the queue and the app asks the user to sign in again.

## Spreadsheet bootstrap
After signing in the app looks for its spreadsheet by a hidden marker (Drive `appProperties`). If there is none, it creates it in two steps:

1. Drive creates the folder and an empty spreadsheet, already carrying the marker.
2. A single Sheets `batchUpdate` adds the tabs, formulas, formats, drop-down lists, warning-only protections and default data, and marks the spreadsheet as complete with developer metadata. The batch is applied whole or not at all.

If the app stops between both steps, the next attempt finds the marked spreadsheet without the complete mark and only runs the second one (A6). Attempts on the same phone run one at a time, even if the screen is closed and reopened, so they never create two spreadsheets. If two phones did it at the same moment, both would use the oldest one from then on. `newSpreadsheetLayout` describes the content and `layoutRequests` turns it into API requests; both are plain Kotlin.

See [ADR-0003](adr/0003-drive-file-scope-and-spreadsheet-discovery.md).

## Build variants

| Variant | App id | Name | Drive folder |
|---|---|---|---|
| `debug` | `com.ladelpueblo.organizada.dev` | Organizada Dev | `Organizada (dev)` |
| `release` | `com.ladelpueblo.organizada` | Organizada | `Organizada` |

Both can be installed side by side; the development variant never touches the real spreadsheet.

## Technology

| Concern | Choice | Docs |
|---|---|---|
| Language | Kotlin | https://kotlinlang.org/docs/home.html |
| UI | Jetpack Compose, Material 3 | https://developer.android.com/develop/ui/compose |
| Local storage | Room | https://developer.android.com/training/data-storage/room |
| Background sync | WorkManager | https://developer.android.com/develop/background-work/background-tasks/persistent |
| Sign-in and authorization for Drive/Sheets | Google Identity `AuthorizationClient` | https://developer.android.com/identity/authorization |
| Spreadsheet | Google Sheets API v4 | https://developers.google.com/sheets/api/guides/concepts |
| Files | Google Drive API v3 | https://developers.google.com/drive/api/guides/about-sdk |
| PDF text | PdfBox-Android | https://github.com/TomRoush/PdfBox-Android |

Exact libraries and versions are fixed when they are introduced, following the dependency rules in [06-build-and-tests.md](06-build-and-tests.md).
