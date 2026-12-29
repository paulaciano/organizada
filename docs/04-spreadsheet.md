# 4. Spreadsheet contract

Organizada has no server API: its external interface is the user's spreadsheet. This document is the contract between the app and the spreadsheet. Tab and column names are in Spanish because the user reads them.

## Location

- Folder `Organizada` (development variant: `Organizada (dev)`) in the root of the user's Drive, with the spreadsheet `Organizada - Finanzas` inside.
- The spreadsheet carries a hidden Drive `appProperties` marker (`organizada=finanzas` and `variante=real` or `variante=dev`) used to find it (rule A2). The folder carries `organizada=carpeta` and the same `variante`.
- The developer metadata `organizada-completa` means that all its initial content is in place (A6).
- Locale `es_AR`, time zone `America/Argentina/Buenos_Aires` (A5).

## General principle

The app writes the data; the spreadsheet computes totals with formulas so it can be read without the app. Data tabs have a header row, are protected in warning-only mode, except Reglas (A4), and have one row per record. Rows are located by their key column, never by position (Y3). Columns with a fixed set of values (Categoría, Clase, Tipo, Moneda, Medio de pago, Origen, Estado) have drop-down lists, so hand edits stay valid.

## Tabs

### Movimientos
One row per movement. Key: `ID`.

| Column | Content |
|---|---|
| ID | UUID, never changes (M1) |
| Fecha | Real date of the payment or purchase, `dd/mm/aaaa` |
| Mes | Imputed month (M6, M7), first day of the month, shown as `mmm aaaa` |
| Tipo | Gasto / Ingreso / Ahorro (M2) |
| Categoría | A name from Categorías, or empty |
| Clase | Fijo / Variable / Puntual / Cuota |
| Detalle | What it is ("¿Qué es?" in the form). Free text, optional |
| Comercio o destinatario | Where or to whom: as in the statement, or as typed. Optional for manual movements |
| Monto | Number, shown without a currency symbol; negative = refund (M4) |
| Moneda | ARS / USD (M5) |
| Medio de pago | A name from Medios de pago |
| Cuota | `3 de 3`, or empty |
| Origen | Manual / Resumen |
| Estado | OK / A revisar |
| Resumen | Statement ID, empty for manual movements |
| Clave de importación | Import key of a statement line (S2), empty for manual movements |
| Creado | Date and time |
| Modificado | Date and time |

### Categorías
Key: `Nombre`. Columns: Nombre · Grupo · Orden · Activa (Sí / No).

Default categories, in this order:

- **Ingresos:** Sueldo, Ingresos extras
- **Ahorro:** Fondo de emergencia, Compra USD, CEDEARs / Inversiones, Compra crypto
- **Fijos:** Alquiler y servicios, Telecomunicaciones, Auto, Salud, Suscripciones, Impuestos y comisiones
- **Variables:** Supermercado, Movilidad, Mascotas, Hogar y jardín, Comer afuera y delivery, Salidas, Indumentaria y cuidado personal, Educación y libros, Regalos, Familia, Donaciones y activismo, Actividad física, Extras

"Impuestos y comisiones" is required by statement import (S6, S7) and cannot be deactivated.

### Reglas
Key: `Patrón`, a text to look for in Detalle or in Comercio o destinatario (R10). Columns: Patrón · Categoría · Clase · Qué suele ser · Veces usada · Última vez. Empty in a new spreadsheet, ready to be filled by hand or from the app (R8): Categoría and Clase have drop-down lists, and the header row carries a note explaining each column.

### Medios de pago
Key: `Nombre`. Columns: Nombre · Tipo · Formato de resumen (credit only: BBVA / Mercado Pago) · Activo (Sí / No).

Defaults:

| Nombre | Tipo | Formato de resumen |
|---|---|---|
| Efectivo | Efectivo | |
| Mercado Pago | Billetera | |
| Transferencia del banco | Transferencia | |
| Transferencia de Ualá | Transferencia | |
| Débito del banco | Débito | |
| Visa | Crédito | BBVA |
| Mastercard | Crédito | BBVA |
| Tarjeta de Mercado Pago | Crédito | Mercado Pago |

### Resúmenes
One row per imported statement. Key: `ID` (card + closing date, S1), for example `Visa 2026-12-30`.
Columns: ID · Tarjeta · Cierre · Vencimiento · Próximo cierre · Próximo vencimiento · Total ARS · Total USD · Cantidad de movimientos · Importado el · Nombre del archivo.

### Presupuesto (for reading)
- **Rows:** categories grouped as in Categorías, with a subtotal per group, a "Sin categoría" row (B4), and at the end the month result (B5) with its note.
- **Columns:** a Budget/Real pair per month (B1).
- **Budget:** editable cell highlighted in yellow, with no edit warning (A4); by default a formula with what was paid the month before, without the Puntual movements (B2).
- **Real:** `SUMIFS` over Movimientos by category, imputed month and currency ARS (B4).
- **"Movimientos en dólares" block:** blank until Movimientos has a USD row. Then it lists the categories with USD movements (income, savings and expenses), "Sin categoría" if needed, and a result in USD. It has Real per month, no Budget, and is not added to the ARS totals (B6). A single formula writes the row names, so the list grows by itself.

The app finds each cell by the category name in the first column and the month in the first row. A Budget cell with the default formula follows the month before; any other content is a value typed by the user (B3). If the user clears a Budget cell, the app writes the default formula again.

The Budget values are the only data the app reads from this tab; everything else is formulas the app creates. It fills in a Budget cell that was cleared, but does not repair a formula replaced by hand.

## Reading rows edited by hand

- Unknown or empty columns added by the user to the right are ignored and preserved.
- A row without an ID gets one, and its blank cells are completed (Y5).
- A row with an invalid value goes to A revisar with the reason (Y6).
- Columns are found by header name, so they can be moved. If a tab or a column the app needs is removed or renamed, the app says which one and does not write anything until it is back.
