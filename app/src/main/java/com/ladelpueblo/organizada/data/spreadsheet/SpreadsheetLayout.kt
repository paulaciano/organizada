package com.ladelpueblo.organizada.data.spreadsheet

import com.ladelpueblo.organizada.domain.defaultCategories
import com.ladelpueblo.organizada.domain.defaultPaymentMethods
import java.time.YearMonth

data class SpreadsheetLayout(val dataTabs: List<DataTab>, val budget: BudgetTab)

/** What a new spreadsheet contains (A1). */
fun newSpreadsheetLayout(currentMonth: YearMonth) = SpreadsheetLayout(
    dataTabs = listOf(
        movementsTab,
        categoriesTab(defaultCategories),
        rulesTab,
        paymentMethodsTab(defaultPaymentMethods),
        statementsTab,
    ),
    budget = budgetTab(defaultCategories, currentMonth),
)
