# 1. Vision and scope

## Purpose

Organizada is a personal-finance app for Android. It answers one question every month: **how much do I pay, and on what?** It compares what the user planned (**Budget**) with what they actually paid (**Real**) per category, so they can spend a little less.

Every month shows **what is paid that month**. A credit-card purchase counts in the month its statement is due, even if the purchase was made earlier: an installment of a September purchase paid in January is a January expense (rule M7).

## Users

One person per spreadsheet. Each user signs in with their own Google account, and the app keeps their data in a spreadsheet in their own Google Drive. Nobody shares data.

## Non-negotiable conditions

1. Native Android app.
2. The data lives in a Google Sheets spreadsheet in the user's Drive. There is no backend and no external database. The spreadsheet is readable without the app.
3. The app only sees the Drive files it creates.
4. No e-mail reading and no AI. What cannot be resolved with **Rules** goes to the user (the **To review** inbox).
5. Entering an expense by hand takes a few seconds.
6. Daily use happens in the app; the spreadsheet is for looking and for exceptional corrections.
7. Works offline: changes are kept and uploaded when the connection returns.

## Features

### Sign-in and spreadsheet
The user signs in with Google. The first time, the app creates a `Organizada` folder with a `Organizada - Finanzas` spreadsheet inside, with all its tabs, the default categories and payment methods. Reinstalling the app or using it on another phone finds the same spreadsheet, even if it was renamed or moved. See [04-spreadsheet.md](04-spreadsheet.md).

### Quick entry ("Cargar")
A form optimized for speed to register expenses, income and savings paid without a credit card (cash, transfer, QR, debit, wallets). The amount field opens with the numeric keyboard; a refund is typed with a minus sign, or marked with the **+/−** button next to the amount. The categories used most lately are one tap away, and "Guardar y otro" leaves the form ready for the next movement.

Two optional fields describe the movement: **"¿Qué es?"** (what was bought) and **"¿Dónde o a quién?"** (the merchant or person). What was bought is often what matters: pet food goes to Mascotas wherever it is bought. The app suggests texts it already knows while the user types, and fills category, class and detail from the matching Rule. A checkbox in the same form decides whether to remember the choice for next time.

An amount in dollars stays in dollars; the app never converts it.

### Movements ("Movimientos", home screen)
The app opens on the list of the current month's movements, newest first. Tapping one opens it in the entry form, to correct or delete it. Changing the category or class affects only that movement, unless the user also chooses to change the Rule.

The list can be filtered by category, payment method, class, origin and status, and shows the total of what is listed. Searching a text looks in every month. "Cargar" is always at hand, here and in the Month view.

### Month view ("Mes")
The first thing it shows is **how much of the month's budget is left to spend**, in total and per category, with what was spent, a progress bar, and by how much a category went over. Income, savings and the USD movements, when there are any, come after. Only the categories in use are shown, and the rest are under "Ver todas". Tapping a category lists its movements of that month.

Each month's Budget starts from what was really paid the month before, leaving out one-off expenses, because prices keep changing. The user adjusts by hand only what needs it, such as a rent whose next amount is already known.

It also shows the status of each credit card's statement. While one due that month is missing, the screen warns that the Real is not complete yet.

### Statement import ("Importar resumen")
A clear "Importar resumen" button inside the app opens a PDF from the phone. Supported formats: **BBVA** (Mastercard and Visa) and **Mercado Pago** credit card. The app shows a preview (dates, totals, whether they match the statement's own totals, each line with its proposed category or "To review", the lines that will be ignored) and saves everything together on confirmation. The statement is the source of truth: if something does not add up, the app says so, saves it anyway and leaves the difference to review. If a purchase seems to be one already entered by hand, it asks, so it is not counted twice. Importing the same statement again never duplicates; replacing it keeps the user's corrections.

### To review ("A revisar")
A tab with the movements the app could not categorize and how many are left. Completing one also completes the others from the same merchant, if the user lets the app remember it. A purchase that mixes things can be split into several categories. "Importar resumen" is here too.

### Rules that learn
Rules map a text (what was bought, or a merchant or person) to a category, class and usual detail. What was bought is looked at first; statement lines only have a merchant. They live in the **Reglas** tab of the spreadsheet, which comes ready with its columns and drop-down lists, so the user can add or fix rules there directly. They can also be edited in More → Rules, and the app creates new ones as the user categorizes. A new spreadsheet starts with no rules.

### Pending statement notice
Each imported statement records the card's next closing date. Once it passes without the new statement imported, the card shows as pending in the Month view.

### More ("Más")
Import statement · Categories (add, rename, deactivate, reorder) · Rules (view, edit, delete) · Payment methods · Open the spreadsheet in Google Sheets · Account (connected e-mail, sign out) · Sync (pending changes, last sync, "Sync now").

### Appearance
The app has its own colors, plum with peach accents, and follows the phone's light or dark mode. Its icon is a ring divided into parts: the initial of the name, and the month's spending split by category.

## Out of scope

- Reading e-mail, AI of any kind, investments, shared spreadsheets, iPhone.
- Statement formats other than BBVA and Mercado Pago (added on request).
- Opening a PDF by sharing it from another app, and home-screen shortcuts.
- Phone notifications (the pending notice is shown inside the app).

## Possible extensions (the design must not prevent them)

- **Card purchases at the moment and reconciliation.** Register card purchases when they happen, imputed to the estimated due month, and use the statement to confirm matches and flag differences.
- **Reports.** Monthly PDF report, spending evolution and a suggested budget for next month. Projections never use averages: they start from the last months and project upwards, never downwards.
