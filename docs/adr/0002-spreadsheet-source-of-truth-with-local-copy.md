# ADR-0002: The spreadsheet is the source of truth; the app works on a local copy with an outbox

- **Status:** Accepted
- **Date:** 2026-12-16

## Context

Data must live in the user's Google spreadsheet, be readable there without the app, and the app must work fully offline and feel instant.

## Decision

The app keeps a local copy of every tab in Room. The UI reads and writes only the local copy. Every write is stored, in the same database transaction, as an entry in an outbox. A single WorkManager unique work runs when there is a connection: it reads the whole spreadsheet, uploads the outbox in order and merges what it read into the local copy (conflicts per ADR-0004).

## Alternatives considered

- **Talk to the Sheets API directly from the UI:** simplest, but fails offline and is slow on every screen.
- **Local database as source of truth, spreadsheet as export:** breaks the requirement that hand edits in the spreadsheet are seen by the app.
- **Incremental reads (only changed rows):** Sheets has no change feed per row; with around a hundred rows a month a full read is cheap and avoids drift.

## Consequences

The app always opens instantly with the last known data. The full read grows with history; if it ever becomes slow, it will be measured before optimizing (for example by reading only recent months).
