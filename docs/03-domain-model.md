# 3. Domain model

Business rules are numbered by area so the code, its tests and the other documents can refer to them (for example `M7_cardStatementLinesGoToDueMonth`).

| Prefix | Area |
|---|---|
| M | Movements |
| R | Rules (what was bought, or merchant → category) |
| S | Statements (PDF import) |
| P | Pending-statement notice |
| B | Budget and month view |
| Y | Sync |
| A | Account and spreadsheet |

## Entities

```mermaid
erDiagram
    CATEGORY ||--o{ MOVEMENT : classifies
    CATEGORY ||--o{ RULE : suggests
    PAYMENT_METHOD ||--o{ MOVEMENT : "paid with"
    PAYMENT_METHOD ||--o{ STATEMENT : "has"
    STATEMENT ||--o{ MOVEMENT : "contains"
    CATEGORY ||--o{ BUDGET : "planned for"

    MOVEMENT {
        string id
        date date
        month month
        enum type
        string category
        enum class
        string detail
        string merchant
        decimal amount
        enum currency
        string paymentMethod
        string installment
        enum origin
        enum status
        string statementId
        string importKey
        datetime created
        datetime modified
    }
    CATEGORY {
        string name
        enum group
        int order
        bool active
    }
    RULE {
        string pattern
        string category
        enum class
        string usualDetail
        int timesUsed
        date lastUsed
    }
    PAYMENT_METHOD {
        string name
        enum kind
        enum statementFormat
        bool active
    }
    STATEMENT {
        string id
        string card
        date closing
        date due
        date nextClosing
        date nextDue
        decimal totalArs
        decimal totalUsd
        int lineCount
        datetime importedAt
        string fileName
    }
    BUDGET {
        string category
        month month
        decimal amount
    }
```

Enumerations:

- **Type:** Gasto (expense) · Ingreso (income) · Ahorro (savings).
- **Class:** Fijo (fixed) · Variable · Puntual (one-off) · Cuota (installment).
- **Category group:** Ingresos · Ahorro · Fijos · Variables.
- **Currency:** ARS · USD.
- **Origin:** Manual · Resumen (statement).
- **Status:** OK · A revisar (to review).
- **Payment method kind:** Efectivo · Transferencia · QR · Débito · Billetera · Crédito.
- **Statement format** (credit only): BBVA · Mercado Pago.

## M — Movements

- **M1.** Every movement has an ID that is unique and never changes (a random UUID).
- **M2.** The type comes from the category's group: Ingresos → Ingreso, Ahorro → Ahorro, Fijos and Variables → Gasto.
- **M3.** The class is independent of the group: an expense in a "Fijos" category can be Puntual, and the other way round.
- **M4.** Amounts are positive in their natural direction (an expense goes out, income comes in, savings are set aside). A negative amount is a refund or reversal of that type: in the entry form it is typed with a minus sign or marked with the +/− button. Example: −15.000 in "Indumentaria y cuidado personal" lowers the Real of that category.
- **M5.** A movement keeps the currency it was entered in. USD amounts are never converted and never added to ARS totals.
- **M6.** A manual movement is imputed to the month of its date, also if the date is changed by hand in the spreadsheet.
- **M7.** A movement from a card statement is imputed to the month of the statement's **due date** (when it is paid), whatever its purchase date. Example: a statement that closes on 23 December and is due on 4 January goes to January, including the installment of a September purchase it contains. The movement keeps its real purchase date.
- **M8.** Status is OK or A revisar. Statement lines with no category and rows with invalid values (see Y6) are A revisar.
- **M9.** Categories are never deleted, only deactivated. Inactive categories are not offered for new movements; existing movements keep them.
- **M10.** The entry form does not offer credit cards as payment method: everything paid by credit card comes in only through its statement.
- **M11.** Deleting a movement asks for confirmation. Correcting one keeps its ID, origin and creation time, and becomes OK if it was A revisar. Its month follows the date (M6), except for a statement line (M7). A category or payment method that is no longer offered stays available for it, and one without a payment method is assumed to be paid in cash.
- **M12.** Changing the category or class of a movement changes neither its rule nor any other movement, unless the user ticks "Cambiar también la regla" (R7) or completes a movement to review (V3).
- **M13.** A movement can be split into several while correcting it. Each part has its own amount, category and detail; the date, merchant, payment method, origin and statement are the same for all, there are at least two and none is zero, and they must add up exactly to the amount of the movement. The first part keeps the ID; all of them keep the creation time and are saved together with status OK. Class Puntual or Cuota applies to every part; otherwise a part in another category gets the class of that category (M15). Splitting uses, creates or changes no rule (M12).
- **M14.** Entering a movement by hand requires an amount other than zero and a category. "¿Qué es?" (saved in Detalle) and "¿Dónde o a quién?" (saved in Comercio o destinatario) are both optional.
- **M15.** Without a rule, the form proposes class Fijo for categories of the group Fijos and Variable for the rest.
- **M16.** The form proposes today's date, ARS, and the payment method last used for that type of movement. In sight are the five categories used most in the movements entered by hand in the last three months, plus the one chosen; the rest are under "Ver todas". "Guardar y otro" keeps the type and the date.
- **M17.** Saving a movement dated more than a year away from today asks for confirmation first, in case the date was a typing mistake. Correcting one without changing its date does not ask.
- **M18. List.** The movements list shows the ones imputed to the selected month (M6, M7), whatever their origin, from the latest date to the earliest. It starts on the current month, and the Month view shows the same selected month.
- **M19. Filters and search.** Filters by category, payment method, class, origin and status combine: a movement is listed if it meets all of them. Searching a text looks for all its words in what it is, the merchant and the category, ignoring upper case and accents, in every month. With a filter or a search, the list shows how many movements there are and their total, separately for expenses, income and savings, and USD apart (M5).

## R — Rules

- **R1. Normalization.** Merchants and rule patterns are compared after normalizing both: lower case, no accents, payment-processor prefixes removed (`MERPAGO*`, `DLO*`, `GOOGLE *`, `CP*` and similar `XXX*` prefixes), embedded USD amounts removed (`USD 19,34`), installment markers removed (`C.03/03`, `11/2`), tokens without letters removed, runs of four or more digits removed, spaces collapsed. Examples: `MERPAGO*LIBRERIA` → `libreria`; `GOOGLE *Claude by Anth USD 19,34` → `claude by anth`; `SUPER CENTRO 387` → `super centro`.
- **R2. Whole words.** A rule applies to a text when its normalized pattern appears in the normalized text as a sequence of whole words: `mate` applies to `merpago*mate` but not to `mateo`. The app compares words, not meanings: a rule for `comida mascotas` does not apply to "alimento perros".
- **R3. Most specific wins.** If several rules apply, the one with more words wins; on a tie, the longer one. Example: `juan perez garcia` wins over `perez`.
- **R4.** A rule with an empty category sends a statement line to A revisar, with the rule's usual detail as suggested detail. In the entry form the user chooses the category.
- **R5.** With no applicable rule, a statement line goes to A revisar with no category.
- **R6.** Each time a saved movement takes its category from a rule, the rule's "times used" increases and "last used" is set to today. Previews and later edits of the movement do not count.
- **R7. Remembering.** The form has one checkbox, which names what will be remembered: what it is, if the user typed it, otherwise where or to whom. The merchant of a movement that says what it is does not become a rule, except for statement lines, which are always remembered by their merchant, already normalized (R1, R10).
  - If that text has no rule: "Recordar para la próxima", ticked for a new movement and unticked when editing one, except in V3. It saves a rule with the chosen category and class.
  - If it has a rule and the user chose another category or class: "Cambiar también la regla", unticked.
  - If the rules already give the chosen category and class, or both texts are empty, there is no checkbox.
- **R8.** Rules live in the Reglas tab. A new spreadsheet has the tab ready (headers, drop-down lists for Categoría and Clase) and no rules. Rules can be added or edited in the tab by hand or in the app; a rule typed by hand with an unknown category or class is shown in More → Rules as needing a fix and is not applied.
- **R9.** Patterns are unique after normalization (R1): saving a rule whose pattern already exists updates that rule. If two rows typed by hand have the same pattern, the first one counts. A pattern needs at least one word with letters.
- **R10. What before where.** Rules are looked up first in what it is, and only if none applies, in the merchant. Example: with rules `regalo` → Regalos and `super centro` → Supermercado, a "Regalo" bought at "Super Centro" goes to Regalos. Statement lines only have a merchant.
- **R11.** While the user types, the form suggests rule patterns in both fields and, in "¿Qué es?", also the details used before. Merchants without a rule are not suggested. Choosing a suggestion fills in the category and class, and the rule's usual detail if "¿Qué es?" is empty. A detail used before that has no rule fills in the category and class it had the last time. A rule that applies to what was typed proposes its category and class even if no suggestion is chosen. A detail filled in by a rule does not count as typed by the user (R7).

## S — Statements

- **S1.** A statement is identified by card + closing date. Importing one that already exists asks "Ya importaste este resumen. ¿Lo reemplazo?".
- **S2.** Each statement line has an import key: card + closing date + coupon or operation number + purchase date + amount, plus a sequence number when two lines share all of that. The difference of S4 has a key too.
- **S3.** Replacing a statement keeps, for every line whose import key matches, the category, class, detail and status the user had; lines no longer present are removed; new lines are added. A line that is still to review with no category takes the category of a rule created since then. Movements split by the user (M13) keep their split.
- **S4. Totals check.** What the app read is compared with the statement's own balance, in ARS and in USD: previous balance + purchases + taxes + payments and adjustments must equal the current balance. The statement is the source of truth, so a mismatch never prevents saving. The preview shows the difference, and saving adds it as one more movement of the statement per currency: merchant "Diferencia con el resumen", dated on the closing date, with no category and to review. It says nothing about a merchant, so rules are never applied to it nor created from it. That way the month adds up to what is really paid. Example: if the statement adds up to 156.500 and the app read 150.000, a movement of 6.500 is added to review.
- **S5.** Payments of the previous statement are ignored (BBVA: `SU PAGO EN PESOS`, `SU PAGO EN USD`; Mercado Pago: "Composición del saldo del periodo anterior" and "Pagos anticipados").
- **S6.** Lines in the taxes and charges section go to category "Impuestos y comisiones", class Variable, status OK, with the line text as merchant.
- **S7.** The BBVA credit `CR.RG 5617 …` goes to "Impuestos y comisiones" with a negative amount.
- **S8.** Any other payment or adjustment line (for example a Mercado Pago refund) is imported with the statement's sign and status A revisar; if a rule matches its merchant, its category is suggested.
- **S9.** A line in an unknown section goes to A revisar.
- **S10.** An installment marker (`C.03/03` in BBVA, `3 de 3` in Mercado Pago) becomes installment "3 de 3" and class Cuota, overriding the rule's class.
- **S11.** The currency is the one of the column the amount is in. The `USD n,nn` some descriptions contain does not decide it.
- **S12.** The merchant is the description without the installment marker, without the `USD …` text and without numbers of seven or more digits, which may be personal (S15).
- **S13.** Numbers are in Argentine format (`1.234,56`). BBVA dates are `dd-Mmm-yy` with Spanish month abbreviations; Mercado Pago dates have no year (`26/nov`, closing "5 de diciembre"): the closing year is the one that puts the closing date closest to (and not after) the import date, and a line whose day and month are after the closing belongs to the previous year.
- **S14.** The card type in the PDF (for example "Mastercard Black", "Visa Signature", Mercado Pago "Tarjeta de crédito") preselects the matching payment method with that statement format; the user can change it.
- **S15.** Card and account numbers, addresses and tax IDs present in the PDF are never stored or logged. Only the file name is recorded.
- **S16.** Every movement of a statement gets payment method = the card, origin Resumen, and the statement's ID.
- **S17. Preview.** Before saving, the app shows the card, the dates, the month the statement goes to, the totals, every line with its proposed category or "A revisar", and the lines that are ignored. Categories are not corrected there but afterwards, in A revisar. Everything is saved together.
- **S18. Entered by hand before.** If an expense entered by hand has the same amount and currency as a purchase of the statement, and its date is at most 3 days away, the preview asks whether they are the same. If they are, only the statement line stays, in the month it is paid (M7), with the category, class, detail and status of the one entered by hand, except for the class of an installment (S10). If not, both stay. Each expense entered by hand matches at most one line, the closest in date.

## P — Pending-statement notice

- **P1.** Each imported statement records the card's next closing and next due dates.
- **P2.** A card is pending when today is after its next closing date and the statement with that closing has not been imported. The Month view shows "Falta el resumen de la Mastercard (cerró el 23/12)".
- **P3.** A month is incomplete while any active credit card has a pending statement whose due date falls in that month. The Month view then warns that its Real is not complete yet.
- **P4.** Before a card's first statement nothing is estimated; the Month view shows "Todavía no importaste resúmenes de la Visa".

## V — To review

- **V1.** The "A revisar" tab lists every movement with that status, whatever its month, from the latest date to the earliest, and shows how many there are. The rows of the spreadsheet with an invalid value (Y6) are listed too, with the reason and a button to open the spreadsheet.
- **V2.** Tapping a movement opens it in the entry form. Saving it with a category makes it OK (M11).
- **V3.** When the movement is a statement line with no category and no rule, the box to remember it (R7) comes ticked. Saving it that way also gives the category and class to the other movements to review with no category whose merchant matches the new rule (R2, R3), and they become OK. An installment keeps its class (S10), and the rule gets the usual class of the category instead (M15). Example: of three purchases in "Librería Sur", completing one completes the other two.

## B — Budget and month view

- **B1.** The Presupuesto tab has a Budget/Real pair of columns per month, starting with the month the spreadsheet was created, for 12 months. When a movement falls in a month without columns, the columns for it (and any gap) are added: later months get the default Budget (B2) and earlier ones start at zero. Months more than a year away from today are not added, so a mistyped date does not fill the tab with columns.
- **B2.** By default the Budget of a category is what was really paid in it the month before (its Real), without the movements of class Puntual and never below zero. It is a formula, so it follows any later change to that month. The first month of the spreadsheet has no month before and starts at zero. Example: with 230.000 paid in Supermercado in January, February starts with a Budget of 230.000; a water heater entered as Puntual in "Hogar y jardín" does not count for February.
- **B3.** The user can type another Budget for a category, in the spreadsheet or from the Month view, also for a month that has not started. It applies only to that month: the next one still starts from what is paid. The app also lets the user go back to the default (B2). It changes only the months that can have columns (B1) and the categories with a row in Presupuesto.
- **B4.** Real = sum of the ARS movements of that category and imputed month, whatever their status. ARS expenses with no category add up in a "Sin categoría" row. In the app, so do the ones whose category is no longer in Categorías.
- **B5.** The spreadsheet ends with the month result = Ingresos − Gastos − Ahorro, with the note "Si da negativo, es lo que ese mes sale de tus ahorros o inversiones." The app does not show it.
- **B6.** USD movements (income, savings and expenses) are shown apart ("Movimientos en dólares": Real per category and month, no Budget), with their own result in the spreadsheet, and never added to ARS totals. This part only appears when there are USD movements, and lists only the categories that have any.
- **B7.** The app shows the same numbers as the spreadsheet: both compute them with the same rules. The exception is a category added or renamed by hand in Categorías: Presupuesto does not get a row for it, so there its movements are not added up.
- **B8.** The Month view starts with what is left to spend: the Budget of all the expense categories minus their Real, including expenses with no category. Then come the expense categories by group, with the ones that have a Budget or a Real other than zero in that month, and the rest under "Ver todas las categorías"; income, savings and USD movements go last. Totals always include every category.
- **B9.** Each expense category shows how much of its Budget is left or, if the Real is higher, by how much it went over.
- **B10.** The Budget changed in the app follows the rules of any other change: it works offline (Y1), and if the same cell was also changed in the spreadsheet before syncing, the app wins (Y4).

## Y — Sync

- **Y1.** Everything (entry, edit, delete, import, budget) works offline against the local copy.
- **Y2.** Changes are uploaded automatically and in order when there is a connection. The app shows "Todo sincronizado" or how many changes are waiting.
- **Y3.** Rows are always found by ID, never by row position: sorting, filtering or editing the spreadsheet by hand never makes the app change the wrong row.
- **Y4.** Conflicts: if a row has a local change still waiting to be uploaded, the local change wins; otherwise the spreadsheet wins.
- **Y5.** A row added by hand in the spreadsheet gets an ID from the app, and the blank cells that have an obvious value: class (M15), ARS, cash, Manual, status and creation time. The month follows the date (M6). The type always follows the category (M2). A copied row, which repeats an ID, counts as another movement: the first of the two, from the top, is taken as the original. Date and amount are required. Without a type or a category, it is an expense to review.
- **Y6.** A row with an invalid value (unknown category, unparseable amount or date, unknown payment method, income or savings without a category) is shown in A revisar with the reason, instead of failing. Until it is corrected, the app keeps the last version it understood.
- **Y7.** The app reads the spreadsheet when it opens, when it uploads changes, and on "Sincronizar ahora". Rules and corrections typed there are used from then on.
- **Y8.** Signing out deletes all local data. If changes are still waiting to be uploaded, the app warns and asks for confirmation first.
- **Y9.** Uploading a change again after an interruption never duplicates a movement.

## A — Account and spreadsheet

- **A1.** The first sign-in creates the `Organizada` folder and the `Organizada - Finanzas` spreadsheet with all tabs, the default categories and payment methods, and no rules.
- **A2.** The app finds its existing spreadsheet by a hidden marker, even if it was renamed or moved, and never creates a second one. A spreadsheet in the trash counts as not found (see A9 if the phone was already using it).
- **A3.** The development variant uses its own folder and spreadsheet (`Organizada (dev)`).
- **A4.** The spreadsheet warns before a hand edit, but allows it. There is no warning where the user is expected to write: the Reglas tab and the Budget cells of Presupuesto.
- **A5.** The spreadsheet uses Argentine formats (`$ 1.234`, `dd/mm/aaaa`) and the Argentina time zone.
- **A6.** If creating the spreadsheet is interrupted, trying again completes the same one instead of creating another.
- **A7.** If the user does not grant access to Drive, the app explains why it needs it and offers to try again.
- **A8.** The first sign-in needs a connection. Without one, the app says so and offers to try again. After that, the app opens and works without a connection (Y1).
- **A9.** If the spreadsheet a phone was using is deleted or in the trash, the app says so and lets the user restore it from the trash or start again with a new, empty one. It never replaces it without asking, and says how many changes waiting to be uploaded would be lost. Once replaced, the old spreadsheet stays in Drive but the app no longer uses it, even if it is restored.
