package com.ladelpueblo.organizada.domain.statement

import com.ladelpueblo.organizada.domain.Category
import com.ladelpueblo.organizada.domain.Currency
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.MovementClass
import com.ladelpueblo.organizada.domain.MovementStatus
import com.ladelpueblo.organizada.domain.MovementType
import com.ladelpueblo.organizada.domain.Origin
import com.ladelpueblo.organizada.domain.Rule
import com.ladelpueblo.organizada.domain.RuleBook
import com.ladelpueblo.organizada.domain.TAXES_CATEGORY
import com.ladelpueblo.organizada.domain.defaultClass
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** The merchant of the movement that makes up for what could not be read (S4). */
const val DIFFERENCE_MERCHANT = "Diferencia con el resumen"

private const val MAX_DAYS_APART = 3L

/** What is recorded of a statement, besides its movements. */
data class ImportedStatement(
    val id: String,
    val card: String,
    val closing: LocalDate,
    val due: LocalDate,
    val nextClosing: LocalDate?,
    val nextDue: LocalDate?,
    val centsArs: Long,
    val centsUsd: Long,
    val lineCount: Int,
    val importedAt: LocalDateTime,
    val fileName: String,
)

/** What the app already has, to compare the statement with. */
class ImportContext(
    val categories: List<Category> = emptyList(),
    rules: List<Rule> = emptyList(),
    val movements: List<Movement> = emptyList(),
    val statements: List<ImportedStatement> = emptyList(),
) {
    val rules = RuleBook(rules)
}

/** A purchase that may be the same as an expense entered by hand (S18). */
class SameExpense(
    val line: Movement,
    val manual: Movement,
    /** Null until the user answers. */
    val isSame: Boolean?,
)

/** What saving [statement] would do: the screen shows exactly what is saved (S17). */
class StatementImport(
    val statement: Statement,
    val card: String,
    private val fileName: String,
    private val context: ImportContext,
    /** Whether they are the same (S18), by the ID of the expense entered by hand. */
    answers: Map<String, Boolean>,
    private val now: LocalDateTime,
    private val newId: () -> String,
) {
    private val imported = context.statements.find { it.card == card && it.closing == statement.closing }

    /** S1 */
    val id: String = imported?.id ?: "$card ${statement.closing}"

    /** M7 */
    val month: YearMonth = YearMonth.from(statement.due)

    /** The movements it had the last time it was imported. */
    val previous: List<Movement> = context.movements.filter { it.statementId == id }

    val isReplacement: Boolean = imported != null || previous.isNotEmpty()

    /** A line as proposed by the app. */
    private class Draft(val movement: Movement, val rule: Rule? = null, val isPurchase: Boolean = false)

    private val drafts: List<Draft> = withKeys(
        statement.movements.map { it.coupon.orEmpty() to draft(it) } +
            statement.differences.map { (currency, cents) -> "diferencia" to difference(currency, cents) },
    )

    private val kept: Map<String?, List<Movement>> = previous.filter { it.importKey != null }.groupBy { it.importKey }

    val questions: List<SameExpense> = pairs().map { (draft, manual) ->
        SameExpense(draft.movement, manual, answers[manual.id])
    }

    private val sameAs: Map<String, Movement> = questions.filter { it.isSame == true }.associate { it.line.id to it.manual }

    /** The rules that gave a category, once for each time (R6). */
    val usedRules: List<Rule>

    /** Every movement the statement will have. */
    val movements: List<Movement>

    init {
        val used = mutableListOf<Rule>()
        movements = drafts.flatMap { draft ->
            val before = kept[draft.movement.importKey].orEmpty()
            val manual = sameAs[draft.movement.id]
            val takesProposal = if (before.isEmpty()) manual?.category == null else before.singleOrNull()?.isUntouched == true
            if (takesProposal && draft.movement.category != null) draft.rule?.let(used::add)
            when {
                manual != null -> listOf(draft.movement.completedLike(manual))
                before.isEmpty() -> listOf(draft.movement)
                // The parts of a split movement.
                before.size > 1 -> before
                else -> listOf(draft.movement.replacing(before.single()))
            }
        }
        usedRules = used
    }

    val toReview: Int = movements.count { it.status == MovementStatus.TO_REVIEW }

    val canSave: Boolean = questions.all { it.isSame != null }

    /** The expenses entered by hand that the statement replaces (S18). */
    val replaced: List<Movement> = sameAs.values.toList()

    /** The lines the statement no longer has (S3), and [replaced]. A row added to it by hand has no key and stays. */
    val deletedIds: List<String> = kept.values.flatten().map { it.id } - movements.map { it.id }.toSet() + replaced.map { it.id }

    /** Only the ones that are new or changed. */
    val changed: List<Movement> = movements - previous.toSet()

    val record = ImportedStatement(
        id = id,
        card = card,
        closing = statement.closing,
        due = statement.due,
        nextClosing = statement.nextClosing,
        nextDue = statement.nextDue,
        centsArs = statement.balance[Currency.ARS] ?: 0,
        centsUsd = statement.balance[Currency.USD] ?: 0,
        lineCount = movements.size,
        importedAt = now,
        fileName = fileName,
    )

    private fun draft(line: StatementLine): Draft {
        val isTax = line.section == StatementSection.TAXES
        val rule = if (isTax) null else context.rules.find("", line.merchant)
        val category = context.categories.find {
            if (isTax) it.name == TAXES_CATEGORY else it.active && it.name == rule?.category
        }
        val needsReview = category == null ||
            line.section == StatementSection.ADJUSTMENTS || line.section == StatementSection.UNKNOWN
        val movement = movement(line.date, line.merchant, line.cents, line.currency).copy(
            type = category?.group?.type ?: MovementType.EXPENSE,
            category = category?.name,
            movementClass = when {
                line.installment != null -> MovementClass.INSTALLMENT
                isTax -> MovementClass.VARIABLE
                else -> rule?.movementClass?.takeIf { category != null } ?: defaultClass(category?.group)
            },
            detail = rule?.usualDetail.orEmpty(),
            status = if (needsReview) MovementStatus.TO_REVIEW else MovementStatus.OK,
            installment = line.installment,
        )
        return Draft(movement, rule, isPurchase = line.section == StatementSection.PURCHASES)
    }

    private fun difference(currency: Currency, cents: Long) =
        Draft(movement(statement.closing, DIFFERENCE_MERCHANT, cents, currency))

    private fun movement(date: LocalDate, merchant: String, cents: Long, currency: Currency) = Movement(
        id = newId(),
        date = date,
        month = month,
        type = MovementType.EXPENSE,
        category = null,
        movementClass = MovementClass.VARIABLE,
        detail = "",
        merchant = merchant,
        cents = cents,
        currency = currency,
        paymentMethod = card,
        origin = Origin.STATEMENT,
        status = MovementStatus.TO_REVIEW,
        created = now,
        modified = now,
        statementId = id,
    )

    /** S2 */
    private fun withKeys(drafts: List<Pair<String, Draft>>): List<Draft> {
        val seen = mutableMapOf<String, Int>()
        return drafts.map { (coupon, draft) ->
            val line = draft.movement
            val key = listOf(id, coupon, line.date, line.cents, line.currency.label).joinToString("|")
            val number = seen.merge(key, 1, Int::plus)
            Draft(
                line.copy(importKey = if (number == 1) key else "$key|$number"),
                draft.rule,
                draft.isPurchase,
            )
        }
    }

    /** The closest in date first; each line and each expense, only once (S18). */
    private fun pairs(): List<Pair<Draft, Movement>> {
        val byHand = context.movements.filter { it.origin == Origin.MANUAL && it.type == MovementType.EXPENSE }
        val candidates = drafts.filter { it.isPurchase && it.movement.importKey !in kept }.flatMap { draft ->
            byHand.filter { it.cents == draft.movement.cents && it.currency == draft.movement.currency }
                .map { Triple(draft, it, abs(ChronoUnit.DAYS.between(it.date, draft.movement.date))) }
        }
        val lines = mutableSetOf<String>()
        val manuals = mutableSetOf<String>()
        return candidates.filter { (_, _, days) -> days <= MAX_DAYS_APART }.sortedBy { (_, _, days) -> days }
            .mapNotNull { (draft, manual, _) ->
                if (draft.movement.id in lines || manual.id in manuals) return@mapNotNull null
                lines += draft.movement.id
                manuals += manual.id
                draft to manual
            }
    }

    private fun Movement.completedLike(manual: Movement): Movement =
        if (manual.category == null) {
            copy(detail = manual.detail.ifBlank { detail })
        } else {
            copy(
                type = manual.type,
                category = manual.category,
                movementClass = if (installment != null) movementClass else manual.movementClass,
                detail = manual.detail,
                status = manual.status,
            )
        }

    /** Nobody has completed it yet, so a rule created since then can (S3). */
    private val Movement.isUntouched get() = category == null && status == MovementStatus.TO_REVIEW

    private fun Movement.replacing(old: Movement): Movement {
        val updated = if (old.isUntouched) {
            copy(detail = old.detail.ifBlank { detail })
        } else {
            copy(
                type = old.type,
                category = old.category,
                movementClass = old.movementClass,
                detail = old.detail,
                status = old.status,
            )
        }.copy(id = old.id, created = old.created, modified = old.modified)
        return if (updated == old) old else updated.copy(modified = now)
    }
}
