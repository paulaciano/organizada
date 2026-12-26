# Changelog

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [0.3.0] - 2026-12-26

### Added
- Budgets typed in the spreadsheet are synced with the app, and the months missing in Presupuesto are added.
- "Mes" tab: what is left to spend of the budget, in total and per category, and then income, savings and dollars. Tapping a category lists its movements and lets the user change its budget for that month, also offline.
- Movements list by month, with filters that combine, a text search in every month, and the count and totals of what is listed.
- Saving a movement dated more than a year away asks for confirmation.

### Changed
- The app opens on the movements of the current month instead of the last ones entered.
- In a new spreadsheet, each month's Budget starts from what was paid the month before, without the Puntual movements, instead of repeating the previous Budget.
- An income or savings row typed in the spreadsheet without a category is reported instead of being added up.

### Fixed
- A row typed in the spreadsheet with only a date and an amount is taken as an expense to review, instead of being rejected.
- Extra spaces around a name in Movimientos no longer keep the spreadsheet from counting the row.

## [0.2.0] - 2026-12-24

### Added
- "Cargar" form for expenses, income and savings, in pesos or dollars, with refunds, suggestions while typing and a checkbox to remember the choice.
- The app opens on the last movements entered, to correct or delete them.
- After the first sign-in, the app opens without a connection.
- Sync with the spreadsheet in both directions, also with the app closed, without duplicating movements. Rows added by hand are completed, and one without a payment method is taken as paid in cash.
- Rules from the Reglas tab, looked up first in what was bought and then in the merchant.
- Notices for changes waiting to be uploaded, lost access, invalid values and a spreadsheet in the trash, which is no longer replaced without asking.

### Changed
- The month of a movement entered by hand always follows its date, also when the date is changed in the spreadsheet.
- After starting over with a new spreadsheet, the old one is no longer picked up if it is restored.

### Fixed
- The release build closed as soon as it was opened.

## [0.1.0] - 2026-12-22

### Added
- Sign in with Google and grant access to Drive in a single step, limited to the files the app creates.
- The app creates the `Organizada - Finanzas` spreadsheet in the user's Drive, or finds the existing one: tabs, drop-down lists, warnings before a hand edit, and default categories and payment methods.
- Presupuesto tab: Budget and Real per category and month, with the month's result. USD movements are shown apart, only when there are any.
- Screen with a button to open the spreadsheet, the account and sign out.
- Clear messages, with a retry, when there is no connection or access is not granted.
- Development variant, "Organizada Dev", with its own folder and spreadsheet.
- Documentation and architecture decision records.

### Security
- Access is limited to the `drive.file` scope. There is no server, no analytics and no Android backup of the app's data.
- Signing out removes the app's access from the Google account.
