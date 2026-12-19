# ADR-0007: Distribution as an APK; Google consent screen published for any account

- **Status:** Accepted
- **Date:** 2026-12-16

## Context

The app is not published in an app store, but other people may install it, each with their own Google account.

## Decision

- Release builds are signed locally and installed from the APK file.
- One Google Cloud project with the Drive and Sheets APIs enabled, an OAuth consent screen of type External, and one Android OAuth client per variant (package name + signing certificate fingerprint).
- The consent screen is set to "In production" so that any Google account can authorize without being added as a test user and without the authorization expiring after a few days. Only non-sensitive scopes are requested (`drive.file`, basic profile), which is expected not to require Google's verification; this is confirmed against the official documentation when the project is created.

## Alternatives considered

- **Google Play (including internal testing):** requires a developer account and store listing; out of scope.
- **Consent screen in "Testing":** limits users to a list and makes authorizations expire.

## Consequences

The signing key must be backed up: a lost key means users have to uninstall (and sign in again) to update. Users must allow installing apps from unknown sources once.
