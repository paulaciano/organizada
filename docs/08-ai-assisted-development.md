# 8. AI-assisted development

Organizada is built with an AI coding assistant (Claude Code) working under the direction of the product owner.

## Roles

- **Product owner:** decides scope, product behavior, architecture and assumptions; reviews and merges every pull request; decides when to tag a release.
- **Assistant:** reads, finds open questions, proposes options with a recommendation, implements, tests and documents. It never merges, never pushes to `main`, and asks before any hard-to-reverse action.

## How a phase runs

1. **Assumptions review.** Before writing code, the assistant lists what the docs leave open and proposes an answer for each; the owner decides.
2. **Plan.** Small pull requests, one per feature, in dependency order.
3. **Implementation with tests.** Each business rule has a test named after its ID; each fixed bug has a test that reproduces it.
4. **Verification.** Full build, no skipped tests, green CI; manual test on a phone when it matters.
5. **Docs follow code.** If they disagree, one of them is fixed in the same pull request.
6. **Review and merge** by the owner, then the next pull request.

Important phases close with an independent review by a fresh agent with no conversation context, covering code, security, robustness and whether the docs match the code.

## Design first

The product was specified in plain language by its owner. Before the first line of code, the vision, architecture, domain rules, spreadsheet contract, security, workflow and roadmap were written down and the main decisions recorded as ADRs. Every later change to a rule updates these documents.

## Privacy while developing

Real financial documents are used only on the developer's machine for manual checks. The repository and every test use synthetic data.
