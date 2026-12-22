# 9. AI-assisted development

Organizada is built with an AI coding assistant (Claude Code) working under the direction of the product owner.

## Roles

- **Product owner:** decides scope, product behavior, architecture and assumptions; reviews and merges every pull request; decides when to tag a release.
- **Assistant:** reads, finds open questions, proposes options with a recommendation, implements, writes the automated tests and documents. It never merges, never pushes to `main`, and asks before any hard-to-reverse action.

## Design first

The product was specified in plain language by its owner. The vision, architecture, domain rules, spreadsheet contract, security and roadmap were written before the first line of code, and the main decisions recorded as ADRs.

## How a stage is built

1. **Assumptions review.** Before writing code, the assistant lists what the docs leave open and proposes an answer for each; the owner decides.
2. **Plan.** Small pull requests, one per feature, in dependency order.
3. **Implementation with automated tests.** Each business rule has a test named after its ID; each fixed bug has a test that reproduces it.
4. **Docs follow code.** If they disagree, one of them is fixed in the same pull request.
5. **Review and merge** by the owner, then the next pull request.

Important stages close with an independent review by an agent with no context of the conversation, covering code, security, robustness and whether the docs match the code.

## Privacy

The assistant works under the same rule as everyone else: the repository and every test use synthetic data only.
