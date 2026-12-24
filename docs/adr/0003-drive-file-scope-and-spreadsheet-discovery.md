# ADR-0003: `drive.file` scope and finding the spreadsheet by a hidden marker

- **Status:** Accepted
- **Date:** 2026-12-16

## Context

The app may only access the files it creates. It must find its existing spreadsheet after a reinstall or on another phone, even if the user renamed or moved it, and never create a second one.

## Decision

Request only the `drive.file` scope (Sheets API calls work on those files with it). When creating the spreadsheet, set a Drive `appProperties` marker; on sign-in, search Drive for a non-trashed file with that marker. Files created by the app stay accessible to the same app (same Google Cloud project) after reinstalling or on another device. The development variant uses a different marker value, so it never sees the real spreadsheet.

## Alternatives considered

- **Search by name:** fails if the user renames the file, and could pick up an unrelated file with the same name.
- **Full `drive` or `spreadsheets` scope:** would see all of the user's files; violates the access requirement and needs Google's restricted-scope verification.
- **Store the file ID only on the phone:** lost on reinstall.

## Consequences

If the user deletes the spreadsheet, a phone that was using it asks before creating a new empty one, and changes the marker of the old one so it is not found again if it is restored; a phone that signs in for the first time creates it. A spreadsheet copied by hand is not found (the copy is not created by the app), which is the intended behavior.
