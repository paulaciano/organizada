package com.ladelpueblo.organizada.ui.entry

import com.ladelpueblo.organizada.domain.Category
import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.MovementClass
import com.ladelpueblo.organizada.domain.MovementStatus
import com.ladelpueblo.organizada.domain.MovementType
import com.ladelpueblo.organizada.domain.Origin
import com.ladelpueblo.organizada.domain.PaymentKind
import com.ladelpueblo.organizada.domain.PaymentMethod
import com.ladelpueblo.organizada.domain.RememberOffer
import com.ladelpueblo.organizada.domain.Rule
import com.ladelpueblo.organizada.domain.RuleBook
import com.ladelpueblo.organizada.domain.cash
import com.ladelpueblo.organizada.domain.defaultClass
import com.ladelpueblo.organizada.domain.normalize
import com.ladelpueblo.organizada.domain.statement.DIFFERENCE_MERCHANT
import java.io.Serializable
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

private const val VISIBLE_CATEGORIES = 5
private const val VISIBLE_SUGGESTIONS = 3
private const val CATEGORY_USE_MONTHS = 3L
private const val MAX_TEXT = 200

enum class TextField { DETAIL, MERCHANT }

/** A text already known. [category] and [movementClass] are what choosing it fills in (R11). */
data class Suggestion(
    val text: String,
    val category: String?,
    val movementClass: MovementClass?,
    val usualDetail: String = "",
) : Serializable

/** What the user did. A null choice means that what the app proposes stands. */
data class EntryForm(
    val type: MovementType = MovementType.EXPENSE,
    val amount: Amount = Amount(),
    val detail: String = "",
    /** The detail came with a merchant's rule, nobody typed it (R11). */
    val detailFromRule: Boolean = false,
    val merchant: String = "",
    /** The detail used before that was chosen, until it is edited. */
    val chosenDetail: Suggestion? = null,
    val category: String? = null,
    val movementClass: MovementClass? = null,
    val paymentMethod: String? = null,
    val date: LocalDate? = null,
    val currency: Currency = Currency.ARS,
    val remember: Boolean? = null,
) : Serializable {
    val typedDetail get() = if (detailFromRule) "" else detail

    val isBlank get() = amount.digits.isEmpty() && typedDetail.isBlank() && merchant.isBlank() && category == null

    fun withType(type: MovementType) = if (type == this.type) this else copy(
        type = type,
        chosenDetail = null,
        category = null,
        movementClass = null,
        paymentMethod = null,
        remember = null,
    )

    fun withDetail(text: String) =
        copy(detail = cleanText(text), detailFromRule = false, chosenDetail = null, remember = null)

    fun withMerchant(text: String) = copy(
        merchant = cleanText(text),
        detail = typedDetail,
        detailFromRule = false,
        remember = null,
    )

    // Ticking the box was about what the form said then, not about the new choice.
    fun withCategory(name: String) = copy(category = name, remember = null)

    fun withClass(movementClass: MovementClass) = copy(movementClass = movementClass, remember = null)

    fun choose(field: TextField, suggestion: Suggestion): EntryForm {
        val filled = when (field) {
            TextField.DETAIL -> withDetail(suggestion.text).copy(chosenDetail = suggestion)
            TextField.MERCHANT -> withMerchant(suggestion.text).let {
                if (it.detail.isBlank() && suggestion.usualDetail.isNotEmpty()) {
                    it.copy(detail = suggestion.usualDetail, detailFromRule = true)
                } else {
                    it
                }
            }
        }
        return if (suggestion.category == null) filled else filled.copy(category = null, movementClass = null)
    }

    /** For "Guardar y otro": usually several of the same day. */
    fun next() = EntryForm(type = type, date = date)
}

fun cleanText(text: String) = text.replace('\n', ' ').take(MAX_TEXT)

/**
 * A movement as it was saved: everything counts as chosen, so no rule changes it on its own.
 * Without a category, nobody has chosen the usual class either: it will be the one of the category (M15).
 */
fun Movement.toForm() = EntryForm(
    type = type,
    amount = Amount.of(cents),
    detail = detail,
    merchant = merchant,
    category = category,
    movementClass = movementClass.takeIf { category != null || it != defaultClass(null) },
    paymentMethod = paymentMethod,
    date = date,
    currency = currency,
)

/** What the form can offer. [history] goes from the newest to the oldest. */
class Catalog(
    private val allCategories: List<Category> = emptyList(),
    paymentMethods: List<PaymentMethod> = emptyList(),
    rules: List<Rule> = emptyList(),
    private val history: List<Movement> = emptyList(),
    /** The movements to review with no category. */
    val uncategorized: List<Movement> = emptyList(),
) {
    /** M10 */
    val paymentMethods = paymentMethods.filter { it.active && it.kind != PaymentKind.CREDIT }.map { it.name }

    val cash = paymentMethods.cash()

    val rules = RuleBook(rules)

    private val ruleSuggestions = rules.sortedByDescending { it.timesUsed }
        .map { it.key to Suggestion(it.pattern, it.category, it.movementClass, it.usualDetail) }
        .filter { (key, _) -> key.isNotEmpty() }

    private val detailSuggestions = history.map { normalize(it.detail) to it }
        .filter { (key, _) -> key.isNotEmpty() }
        .distinctBy { (key, movement) -> key to movement.type }
        .map { (key, movement) ->
            val rule = this.rules.find(movement.detail, "")
            key to Suggestion(
                text = movement.detail,
                category = if (rule == null) movement.category else rule.category,
                movementClass = if (rule == null) movement.movementClass else rule.movementClass,
            )
        }

    fun categoriesOf(type: MovementType, keeping: String? = null) =
        allCategories.filter { it.group.type == type && (it.active || it.name == keeping) }

    /** The most used by hand lately, completed in the order of the spreadsheet. */
    fun frequentCategories(type: MovementType, today: LocalDate): List<String> {
        val uses = history.filter { it.origin == Origin.MANUAL && it.date > today.minusMonths(CATEGORY_USE_MONTHS) }
            .groupingBy { it.category }.eachCount()
        return categoriesOf(type).map { it.name }.sortedByDescending { uses[it] ?: 0 }.take(VISIBLE_CATEGORIES)
    }

    /** M16 */
    fun usualPaymentMethod(type: MovementType): String? =
        history.firstOrNull { it.origin == Origin.MANUAL && it.type == type && it.paymentMethod in paymentMethods }
            ?.paymentMethod ?: paymentMethods.firstOrNull()

    /** R11 */
    fun suggestions(field: TextField, typed: String, type: MovementType): List<Suggestion> {
        val key = normalize(typed)
        if (key.isEmpty()) return emptyList()
        val offered = categoriesOf(type).map { it.name }.toSet()
        val known = if (field == TextField.DETAIL) ruleSuggestions + detailSuggestions else ruleSuggestions
        return known.asSequence()
            .filter { (known, suggestion) ->
                " $known".contains(" $key") && known != key && suggestion.category.let { it == null || it in offered }
            }
            .distinctBy { (known, _) -> known }
            .map { (_, suggestion) -> suggestion }
            .take(VISIBLE_SUGGESTIONS)
            .toList()
    }
}

/**
 * The form completed with what the app proposes: what the screen shows is exactly what is saved.
 * [original] is the movement being corrected, or null for a new one.
 */
class Entry(val form: EntryForm, val catalog: Catalog, val today: LocalDate, val original: Movement? = null) {
    /** With the original one even if it is no longer offered (M9). */
    val categories: List<Category> = catalog.categoriesOf(form.type, keeping = original?.category)

    /** With the original one, which may be a card typed in the spreadsheet (M10). */
    val paymentMethods: List<String> =
        (catalog.paymentMethods + listOfNotNull(original?.paymentMethod?.ifEmpty { null })).distinct()
    private val rule = catalog.rules.find(form.typedDetail, form.merchant)

    // What it is goes before the merchant (R10), also when it is only a detail used before.
    private val chosenDetail = form.chosenDetail?.takeIf { catalog.rules.find(form.typedDetail, "") == null }
    private val proposedCategory = if (chosenDetail?.category != null) chosenDetail.category else rule?.category
    private val proposedClass = if (chosenDetail?.category != null) chosenDetail.movementClass else rule?.movementClass

    val category: String? = (form.category ?: proposedCategory)?.takeIf { name -> categories.any { it.name == name } }

    val movementClass: MovementClass = form.movementClass
        ?: proposedClass?.takeIf { category != null && category == proposedCategory }
        ?: defaultClass(categories.find { it.name == category }?.group)

    val paymentMethod: String? = form.paymentMethod?.takeIf { it in paymentMethods }
        ?: catalog.cash.takeIf { original != null }
        ?: catalog.usualPaymentMethod(form.type)

    val date: LocalDate = form.date ?: today

    /** The chosen one is always in sight. */
    val visibleCategories: List<String> = catalog.frequentCategories(form.type, today).let {
        if (category == null || category in it) it else listOf(category) + it
    }

    val hasChanges: Boolean = if (original == null) !form.isBlank else form != original.toForm()

    /** The rule that gave the category, to count its use (R6). */
    val usedRule: Rule? = rule?.takeIf { original == null && category != null && it.category == category }

    private val isStatementLine = original?.origin == Origin.STATEMENT

    /** A statement line that nobody has categorized yet (V3). */
    private val completesALine =
        isStatementLine && original?.status == MovementStatus.TO_REVIEW && original.category == null

    // Statement lines only have a merchant to be recognized by (R10).
    // And a merchant's usual detail is not something new, whoever wrote it (R11).
    private val detailToRemember =
        if (isStatementLine || form.detail == catalog.rules.find("", form.merchant)?.usualDetail) "" else form.typedDetail

    // Without what the card adds to the name, as in `MERPAGO*`.
    private val merchantToRemember = if (isStatementLine) normalize(form.merchant) else form.merchant

    /** Being an installment is about one purchase, not about the merchant (S10). */
    val classToRemember: MovementClass =
        if (original?.installment != null && movementClass == MovementClass.INSTALLMENT) {
            defaultClass(categories.find { it.name == category }?.group)
        } else {
            movementClass
        }

    /** It says nothing about a merchant (S4). */
    private val isDifference = isStatementLine && original?.merchant == DIFFERENCE_MERCHANT

    val offer: RememberOffer? = category?.takeIf { !isDifference }?.let {
        catalog.rules.offerToRemember(
            detailToRemember, merchantToRemember, it, classToRemember, checked = original == null || completesALine,
        )
    }

    val remembers: Boolean = offer != null && (form.remember ?: offer.checked)

    /** The other movements to review that the new rule also categorizes (V3). */
    val alsoCompleted: List<Movement> =
        if (completesALine && remembers && offer?.rule == null) completedBy(checkNotNull(offer)) else emptyList()

    private fun completedBy(offer: RememberOffer): List<Movement> {
        val newRule = offer.accept(checkNotNull(category), classToRemember)
        val rules = catalog.rules + newRule
        return catalog.uncategorized.filter {
            it.id != original?.id && it.type == form.type && rules.find(it.detail, it.merchant) == newRule
        }
    }

    /** M14 */
    val canSave: Boolean = form.amount.cents != 0L && category != null && paymentMethod != null

    /** M13 */
    val canSplit: Boolean = original != null && form.amount.cents != 0L && paymentMethod != null

    /** M17. An old movement does not ask again each time it is corrected. */
    val hasUnlikelyDate: Boolean =
        date != original?.date && date !in today.minusYears(1)..today.plusYears(1)

    fun suggestions(field: TextField): List<Suggestion> = when (field) {
        TextField.DETAIL -> catalog.suggestions(field, form.typedDetail, form.type)
        TextField.MERCHANT -> catalog.suggestions(field, form.merchant, form.type)
    }

    /** One of [alsoCompleted], as it will be saved. */
    fun complete(movement: Movement, now: LocalDateTime) = movement.copy(
        category = checkNotNull(category),
        movementClass = if (movement.installment != null) movement.movementClass else classToRemember,
        status = MovementStatus.OK,
        modified = now,
    )

    /** Only when [canSave]. A corrected movement keeps its own ID and everything the form does not show. */
    fun toMovement(newId: String, now: LocalDateTime) = Movement(
        id = original?.id ?: newId,
        date = date,
        // A statement line counts in the month it is paid, whatever its date (M7).
        month = original?.takeIf { it.origin == Origin.STATEMENT }?.month ?: YearMonth.from(date),
        type = form.type,
        category = checkNotNull(category),
        movementClass = movementClass,
        detail = form.detail.trim(),
        merchant = form.merchant.trim(),
        cents = form.amount.cents,
        currency = form.currency,
        paymentMethod = checkNotNull(paymentMethod),
        origin = original?.origin ?: Origin.MANUAL,
        status = MovementStatus.OK,
        created = original?.created ?: now,
        modified = now,
        installment = original?.installment,
        statementId = original?.statementId,
        importKey = original?.importKey,
    )
}
