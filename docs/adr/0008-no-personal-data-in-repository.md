# ADR-0008: No personal data in the repository; synthetic test data and rules kept in the spreadsheet

- **Status:** Accepted
- **Date:** 2026-12-16

## Context

The repository is public. Real statements contain names, addresses and account numbers; a real rule list contains names of people and places. Statement parsers still need realistic fixtures, and a user may want to start with an existing list of rules.

## Decision

- Tests use synthetic statements that reproduce each format's layout with invented data. Real statements are used only for manual checks on the developer's machine.
- A new spreadsheet starts with no rules. Rules live in the spreadsheet's Reglas tab, which comes ready to fill (headers, notes and drop-down lists); the user edits it there or in the app.
- Test movements for the development spreadsheet are pasted into it by hand.

## Alternatives considered

- **Private repository with real fixtures:** still spreads personal data to another service and its backups.
- **Rules bundled in the app from a file excluded from git:** builds differ between machines, and every user would get one person's rules.
- **Importing rules from a CSV file:** users would have to know the file format; a ready-made tab is easier to fill.

## Consequences

Synthetic fixtures must be kept faithful to the real layouts; when a real statement fails to parse, the fix includes a new synthetic case that reproduces it.
