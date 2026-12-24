# ADR-0004: Rows are matched by ID; a pending local change wins, otherwise the spreadsheet wins

- **Status:** Accepted
- **Date:** 2026-12-16

## Context

A single user can change the same row in the app (possibly offline) and in the spreadsheet by hand. Hand edits carry no reliable timestamp, and the user may sort or filter the sheet.

## Decision

- Every row is located by its ID column, read fresh before each write; never by a remembered row number. The Sheets API writes by position, so the rows are read again right before writing and, if anything changed since they were located, the sync starts over.
- When merging a read: if the row has a change in the outbox that has not been uploaded yet, the local version wins (it is the most recent user intention); otherwise the spreadsheet version replaces the local one.
- Rows without an ID get one; rows with invalid values are left as they are and flagged A revisar with the reason; the app keeps the last version it understood.

## Alternatives considered

- **Last-modified timestamps on both sides:** hand edits in the spreadsheet do not update the `Modificado` column, so the comparison would be wrong.
- **Field-level merge:** more precise but complex; unnecessary for one user.
- **Ask the user on every conflict:** interrupts the fast entry flow for a rare case.

## Consequences

The API has no "write only if nothing changed". If someone sorts, inserts or deletes rows in the instant between the last read and the write, a change could still land on another row. That window is a single request.

A hand edit to a row that the app changed offline and has not uploaded yet is overwritten. This is rare and acceptable for one user.
