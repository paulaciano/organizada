package com.ladelpueblo.organizada.domain

import java.text.Normalizer
import java.time.LocalDate

data class Rule(
    /** A text to look for in what a movement is, or in its merchant. */
    val pattern: String,
    /** Without one, the movement is for the user to categorize (R4). */
    val category: String?,
    val movementClass: MovementClass?,
    val usualDetail: String = "",
    val timesUsed: Int = 0,
    val lastUsed: LocalDate? = null,
) {
    /** Identifies the rule: two patterns with the same key are the same rule (R9). */
    val key get() = normalize(pattern)

    fun gives(category: String?, movementClass: MovementClass) =
        this.category == category && (this.movementClass ?: movementClass) == movementClass

    fun usedOn(day: LocalDate, times: Int = 1) = copy(timesUsed = timesUsed + times, lastUsed = day)
}

private val ACCENTS = Regex("\\p{Mn}+")
// One word, as in `MERPAGO*` or `GOOGLE *`, when something comes after it.
private val PROCESSOR_PREFIX = Regex("^\\s*[\\w.]+\\s*\\*+\\s*(?=[^\\s*])")
private val USD_AMOUNT = Regex("\\busd\\s*\\d[\\d.]*(,\\d+)?")
private val INSTALLMENT = Regex("(\\bc\\.\\s*)?\\b\\d{1,2}/\\d{1,2}\\b")
private val LONG_NUMBER = Regex("\\d{4,}")
private val SEPARATORS = Regex("[^a-z0-9]+")

/** Without upper case or accents. */
fun fold(text: String): String = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(ACCENTS, "")

/** What is left of a text to compare it with others (R1). Blank if it has no words. */
fun normalize(text: String): String = fold(text)
    .replace(PROCESSOR_PREFIX, "")
    .replace(USD_AMOUNT, " ")
    .replace(INSTALLMENT, " ")
    .replace(LONG_NUMBER, "")
    .split(SEPARATORS)
    .filter { word -> word.any(Char::isLetter) }
    .joinToString(" ")

/** What the form offers to remember when saving a movement (R7). */
data class RememberOffer(
    val text: String,
    /** The rule that would change, or null to create one. */
    val rule: Rule?,
    val checked: Boolean,
) {
    fun accept(category: String, movementClass: MovementClass): Rule =
        (rule ?: Rule(pattern = text, category = null, movementClass = null))
            .copy(category = category, movementClass = movementClass)
}

class RuleBook(private val all: List<Rule>) {
    // The most specific first (R3).
    private val rules = all.map { it.key to it }
        .filter { (key, _) -> key.isNotEmpty() }
        .sortedWith(compareByDescending<Pair<String, Rule>> { (key, _) -> key.count { it == ' ' } }.thenByDescending { it.first.length })

    operator fun plus(rule: Rule) = RuleBook(all + rule)

    /** What it is goes before where or to whom (R10). */
    fun find(detail: String, merchant: String): Rule? = find(detail) ?: find(merchant)

    private fun find(text: String): Rule? {
        val words = " ${normalize(text)} "
        return rules.firstOrNull { (key, _) -> " $key " in words }?.second
    }

    /** [typedDetail] is blank when a rule filled in the detail: that is not something to remember (R11). */
    fun offerToRemember(
        typedDetail: String,
        merchant: String,
        category: String,
        movementClass: MovementClass,
        /** Whether to suggest it when there is no rule yet. */
        checked: Boolean,
    ): RememberOffer? {
        if (find(typedDetail, merchant)?.gives(category, movementClass) == true) return null
        val text = typedDetail.ifBlank { merchant }.trim()
        if (normalize(text).isEmpty()) return null
        val rule = find(text)
        return RememberOffer(text, rule, checked = rule == null && checked)
    }
}
