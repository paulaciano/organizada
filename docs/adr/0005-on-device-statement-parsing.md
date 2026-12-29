# ADR-0005: Statement PDFs are parsed on the phone, one parser per format

- **Status:** Accepted
- **Date:** 2026-12-16

## Context

Credit-card statements arrive as text PDFs (not scanned). They must not leave the phone. ARS and USD amounts are in separate columns and must be told apart. Supported formats are BBVA (Mastercard and Visa share one layout) and Mercado Pago; other banks may be added without touching the existing ones.

## Decision

- Extract text with PdfBox-Android, keeping each word's x position, and pass it to pure-Kotlin parsers in `domain`.
- One parser per statement format behind a common interface (`detect`, `parse`), returning a statement with header data, lines by section, and the statement's own totals. The totals check (S4) is common to all formats.
- The column of an amount (ARS or USD) is decided from its x position relative to the header columns.

## Alternatives considered

- **Server-side or cloud parsing:** violates the privacy requirement.
- **OCR:** unnecessary, the PDFs have a text layer; slower and less exact.
- **Plain-text extraction without positions:** loses which column an amount is in.
- **Android's built-in `PdfRenderer`:** reads text only from Android 15 on.

## Consequences

A new bank means a new parser and its synthetic fixture, nothing else. A bank changing its layout breaks only its parser, and the totals check makes the failure visible: the difference is left to review.
