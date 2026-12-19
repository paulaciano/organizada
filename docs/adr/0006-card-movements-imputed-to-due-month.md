# ADR-0006: Card statement movements are imputed to the month the statement is due

- **Status:** Accepted
- **Date:** 2026-12-16

## Context

The product question is "how much do I pay each month, and on what". Card purchases are paid when the statement is due, often the month after it closes, and installments of old purchases appear months later.

## Decision

Every movement of a statement is imputed to the month of the statement's due date (rule M7). The movement keeps its real purchase date. Manual movements are imputed to the month of their date (M6).

## Alternatives considered

- **Month of the statement's closing date:** a statement closing on 23 December and due on 4 January would count in December, but it is paid in January.
- **Month of the purchase:** spreads one payment over several months and makes installments count before they are paid.

## Consequences

A month is complete only when every card's statement due that month has been imported (P3). If card purchases are ever entered at the moment, they are imputed to the due month of the statement they are expected in.
