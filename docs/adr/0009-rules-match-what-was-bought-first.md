# ADR-0009: Rules look at what was bought before the merchant

- **Status:** Accepted
- **Date:** 2026-12-23

## Context

Rules fill in the category of a movement. Learning only from the merchant fits statements, but not manual entry: the same thing is bought in many places (pet food), and one place sells many things. Learning every merchant would fill the rule list with places the user does not care about.

## Decision

- The entry form has two optional texts, what it is and where or to whom, saved in the existing Detalle and Comercio o destinatario columns.
- One list of rules serves both. They are looked up first in what it is, then in the merchant (R10).
- What is remembered is what it is, if the user typed it; otherwise the merchant (R7).

## Alternatives considered

- **Learning only by merchant**, as many finance apps do: needs one rule per place.
- **A single text field:** shorter, but typing what was bought leaves no place for the merchant.
- **Separate rule lists for each text:** two tabs to maintain, with no benefit for the user.
- **Recognizing similar meanings:** needs AI or a dictionary; suggesting the texts already used covers most cases.

## Consequences

A rule can apply to either text, so a very general pattern may match more than expected; the most specific one wins (R3). Different words for the same thing need their own rule.
