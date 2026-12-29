package com.ladelpueblo.organizada.ui.entry

import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.MovementClass
import com.ladelpueblo.organizada.domain.defaultClass
import java.io.Serializable
import java.time.LocalDateTime
import kotlin.math.sign

private const val MIN_PARTS = 2

data class SplitPart(
    val category: String? = null,
    val amount: Amount = Amount(),
    val detail: String = "",
) : Serializable {
    fun withDetail(text: String) = copy(detail = cleanText(text))
}

/** The parts being typed. */
data class SplitForm(val parts: List<SplitPart>) : Serializable {
    val canRemove get() = parts.size > MIN_PARTS

    fun change(index: Int, part: SplitPart) = SplitForm(parts.mapIndexed { i, old -> if (i == index) part else old })

    fun add() = SplitForm(parts + SplitPart())

    fun remove(index: Int) = SplitForm(parts.filterIndexed { i, _ -> i != index })
}

/** The first part starts as what the correction form shows. */
fun Entry.toSplitForm() = SplitForm(listOf(SplitPart(category, detail = form.detail), SplitPart()))

/** M13. Everything the parts have in common comes from [entry], the correction as it was left. */
class Split(val form: SplitForm, val entry: Entry) {
    private val total = entry.form.amount.cents

    private val offered = entry.categories.associateBy { it.name }

    /** What is left to share out, negative if the parts add up to more than the total. */
    val missing: Long = (total - form.parts.sumOf { it.amount.cents }) * total.sign

    val isComplete: Boolean = form.parts.all { it.category in offered && it.amount.cents != 0L }

    val canSave: Boolean = form.parts.size >= MIN_PARTS && missing == 0L && isComplete && entry.canSplit

    val hasChanges: Boolean = form != entry.toSplitForm()

    /** Every part of a refund is a refund. */
    fun amountTyped(part: SplitPart, text: String) =
        part.copy(amount = part.amount.typed(text).copy(negative = total < 0))

    /** Only when [canSave]. The first part keeps the ID of the movement. */
    fun toMovements(newId: () -> String, now: LocalDateTime): List<Movement> = form.parts.mapIndexed { index, part ->
        val partForm = entry.form.copy(
            amount = part.amount,
            detail = part.detail,
            category = part.category,
            movementClass = classOf(part),
        )
        val id = if (index == 0) checkNotNull(entry.original).id else newId()
        Entry(partForm, entry.catalog, entry.today, entry.original).toMovement(id, now).copy(id = id)
    }

    /** Being one-off or an installment is about the whole purchase; the other classes depend on the category (M15). */
    private fun classOf(part: SplitPart): MovementClass = when {
        entry.movementClass == MovementClass.ONE_OFF || entry.movementClass == MovementClass.INSTALLMENT -> entry.movementClass
        part.category == entry.category -> entry.movementClass
        else -> defaultClass(offered[part.category]?.group)
    }
}
