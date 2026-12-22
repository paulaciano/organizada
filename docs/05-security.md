# 5. Security and privacy

Organizada handles personal financial data. The design keeps it in the user's own Google account and on their phone, and nowhere else.

## Data location

| Data | Where | Notes |
|---|---|---|
| Movements, categories, rules, budget | User's spreadsheet in their Drive | Source of truth |
| Local copy and pending changes | App-private storage on the phone | Deleted on sign-out (Y8) |
| Statement PDF | Read in memory on the phone | Never stored, never uploaded; only the file name is recorded (S15) |
| Card and account numbers, address, tax IDs | Nowhere | Discarded by the parser (S15) |

There is no backend, no analytics and no third-party SDK that receives data.

## Google access

- **Scope `drive.file`:** the app can only see and change the files it created. It cannot list or read the rest of the user's Drive. The Sheets API works on those files with the same scope. See [ADR-0003](adr/0003-drive-file-scope-and-spreadsheet-discovery.md) and https://developers.google.com/workspace/drive/api/guides/api-specific-auth.
- Sign-in and access to Drive/Sheets are one step, through the Google Identity `AuthorizationClient`. `drive.file` is the only scope requested; the account's email is read with it. The app never handles the user's password.
- The Android OAuth clients are bound to the package name and the signing certificate fingerprint: a copy of the app signed with another key cannot obtain tokens. No client secret exists in the app or the repository.

## On the phone

- Android automatic backup is disabled: the data is already in the spreadsheet, and a backup would copy it to another place.
- Release builds do not log amounts, merchants, file contents or tokens.
- Signing out revokes the app's access to the whole Google account and deletes the local database and preferences. Other phones with the same account, and the development variant, may have to grant access again. No data in the spreadsheet is lost.

## Repository

- The repository is public and contains no personal data: tests use synthetic statements and synthetic movements.
- No credentials are committed. The release signing key lives outside the repository and must be backed up by its owner: losing it forces users to uninstall to update.

## Input handling

- PDFs that are not a supported statement, are encrypted or are malformed produce a clear message, never a crash.
- Every value read from the spreadsheet is validated; invalid rows go to A revisar (Y6).
- Imported text (merchants, details) is treated as plain data. Values written to the spreadsheet that start with `=`, `+`, `-` or `@` are written as literal text, so a merchant name can never become a formula.
