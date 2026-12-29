# User guide

How to use Organizada. The app is in Spanish, so buttons and fields appear here with their Spanish names.

## First time

1. Tap **Entrar con Google**, choose your account and grant the permission. The app can only see and change the files it creates, nothing else in your Drive.
2. The app creates a folder `Organizada` in your Drive, with the spreadsheet `Organizada - Finanzas` inside. It already has categories and payment methods.

This first step needs a connection. After that the app also works without one.

## Enter an expense, income or savings

Tap **Cargar**.

1. Choose **Gasto**, **Ingreso** or **Ahorro**.
2. Type the amount. If it is a refund, tap **+/−**: it subtracts instead of adding.
3. If you want, fill in **¿Qué es?** (what you bought) and **¿Dónde o a quién?** (the shop or person). The app suggests texts it already knows.
4. Choose the category. The ones you use most are in sight; the rest are in **Ver todas**.
5. Check the payment method and the date.
6. Tap **Guardar**, or **Guardar y otro** to enter another one with the same type and date.

Only the amount and the category are required.

If the date is more than a year away, the app asks before saving, in case it was a mistake.

**Dollars.** Tap **Cambiar clase o moneda** and choose **Dólares**. The amount stays in dollars: it is never converted or added to the totals in pesos.

**Credit cards.** They are not offered as a payment method, because those expenses come from the card's statement: see [Import a card statement](#import-a-card-statement).

## Let the app remember

When you enter something new, the box **Recordar “…” para la próxima** saves its category. The next time you type the same text, the app fills the category in.

If you choose a different category for something it already knows, **Cambiar también la regla “…”** changes it from then on. Leave it unticked to change only that movement.

What you bought counts more than where: pet food can always go to Mascotas, whatever the shop.

## See your movements

The app opens on the movements of the current month, with the latest first. The arrows next to the month go to the one before or after. Credit card expenses appear in the month their statement is paid.

- **Buscar** looks for a text in every month: what it is, the shop or person, and the category. Accents and capital letters do not matter.
- **Filtrar** shows only the movements of a category, payment method, class, origin or status. You can combine them, also with a search. **Quitar filtros** shows everything again.

With a search or a filter, the app also shows how many movements there are and how much they add up to.

## Import a card statement

The app reads the PDF statements of BBVA (Visa and Mastercard) and of the Mercado Pago card. Download the statement to your phone and, in the **A revisar** tab, tap **Importar resumen** and choose it.

Before saving, the app shows what it read:

- **The card.** If it is not the right one, tap it to choose another.
- **The month.** The whole statement counts in the month it is due, which is when you pay it.
- **The total.** If something could not be read, the app says how much is missing and adds it as **Diferencia con el resumen**, so the month still adds up to what you pay.
- **Every movement**, with its category. The ones without one are left in **A revisar** to complete later.

If you had already entered one of the purchases by hand, the app asks **¿Es el mismo gasto?** With **Sí, es el mismo**, only the card's one stays, with the category and the detail you had chosen.

Tap **Guardar** to save everything together. If you import the same statement again, the app asks before replacing it, and keeps what you had completed.

| Message | What to do |
|---|---|
| El PDF tiene contraseña | Save a copy without a password and choose it. |
| Este archivo no es un resumen que la app conozca | Check that it is the statement of one of those cards. |
| Es un resumen de un banco que la app conoce, pero no encontró las fechas o los totales | Download it again. If it still happens, the bank has changed the design of its statement. |
| El archivo no es un PDF o está dañado | Download it again. |

## Complete what needs review

The **A revisar** tab lists the movements the app could not categorize, from every month, and its number says how many there are. Tap one, choose its category and tap **Guardar**.

If the box **Recordar “…” para la próxima** stays ticked, the app remembers the shop. It also completes the other movements from the same shop that are waiting there, and says how many.

The rows of your spreadsheet with something the app does not understand are listed too, with what is wrong in each one. Correct them in the spreadsheet: **Abrir la planilla** takes you there.

## See how the month is going

The **Mes** tab starts with how much of your budget is left to spend, or by how much you went over. Then each category shows the same, with what you spent. Income, savings and movements in dollars come last.

Only the categories with something are shown; **Ver todas las categorías** shows the rest.

Tap a category to see its movements of that month and to change its budget:

- Each month starts with what you really paid the month before, leaving out the movements of class **Puntual**.
- **Cambiar presupuesto** sets another amount only for that month. **Usar ese valor** goes back to what you paid the month before.

## Correct or delete

Tap a movement in the list to correct it and then **Guardar**, or tap **Borrar** to delete it. Deleting also removes it from the spreadsheet.

### Split a purchase

When a purchase mixes things of different categories, tap it and then **Dividir en varias categorías**.

1. In each part, choose the category and type its amount. **¿Qué es?** is optional.
2. If you need more than two, tap **Agregar otra parte**.
3. The app says how much is left to share out. When the parts add up to the total, tap **Guardar**.

Each part becomes a movement of its own, with the date, shop and payment method of the purchase. If it came from a card statement and you import that statement again, the parts stay as you left them. Splitting does not change what the app remembers about the shop.

## Your spreadsheet

Open it from the **⋮** menu, **Abrir la planilla**.

- **Presupuesto:** what you planned and what you really paid, per category and month. Each month starts with what you really paid the month before, leaving out the movements of class **Puntual**. To change it, write in the yellow cells; if you clear a cell, the app fills it in again. Movements in dollars appear apart.
- **Movimientos:** all your movements. You can correct them or add rows here: only the date and the amount are required. A row without a payment method is taken as paid in cash, and one without a category counts as an expense in "Sin categoría". Income and savings need their category: without it, the row appears in **A revisar** and is not counted.
- **Categorías:** do not change the names here yet: Presupuesto would not follow the change. Managing categories is a coming [stage](07-roadmap.md).
- **Reglas:** what the app remembers. You can add, change or delete rows.
- **Resúmenes:** the statements you imported, with their dates and totals.

Google Sheets shows a warning before you change most of the other cells. You can accept it, but do not rename the tabs or the columns: the app needs them.

## Sync

The app uploads your changes by itself when there is a connection, and reads yours from the spreadsheet when it opens. To do it right away, use **⋮**, **Sincronizar ahora**.

| Message | What to do |
|---|---|
| Todo sincronizado | Nothing: the app and the spreadsheet match. |
| … cambios sin subir | Nothing: they are uploaded when there is a connection. |
| Falta una parte de la planilla que la app necesita | Put the tab or column back with the same name and sync. |
| Organizada ya no tiene permiso para usar tu planilla | Tap **Volver a entrar**. |
| Tu planilla está en la papelera de Drive o fue borrada | Restore it in Drive and tap **Ya la recuperé**, or tap **Empezar con una nueva**, which starts empty. |

## Sign out

**⋮**, **Cerrar sesión**. Your spreadsheet stays in your Drive, and signing in again finds it. If there are changes that were not uploaded, the app warns you first, because they would be lost.
