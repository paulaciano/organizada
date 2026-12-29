package com.ladelpueblo.organizada.data.local

import androidx.room3.ColumnTypeConverter
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import com.ladelpueblo.organizada.domain.Budget
import com.ladelpueblo.organizada.domain.Category
import com.ladelpueblo.organizada.domain.Movement
import com.ladelpueblo.organizada.domain.PaymentMethod
import com.ladelpueblo.organizada.domain.Rule
import com.ladelpueblo.organizada.domain.statement.ImportedStatement
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@Entity(tableName = "movements", primaryKeys = ["id"])
data class MovementRow(@Embedded val movement: Movement)

/** [key] is the rule's own, stored to find it (R9). */
@Entity(tableName = "rules")
data class RuleRow(@Embedded val rule: Rule, @PrimaryKey val key: String = rule.key)

@Entity(tableName = "statements", primaryKeys = ["id"])
data class StatementRow(@Embedded val statement: ImportedStatement)

/** Only the ones typed by the user; the rest are calculated (B2). */
@Entity(tableName = "budgets")
data class TypedBudgetRow(@Embedded val budget: Budget, @PrimaryKey val key: String = budget.key)

enum class ChangeTarget { MOVEMENT, RULE, BUDGET, STATEMENT }

enum class ChangeKind { SAVE, DELETE }

/**
 * A movement, rule, Budget or statement that is out of date in the spreadsheet. There is at most one for each: a newer change replaces
 * the waiting one and gets a new [sequence], so finishing the upload of the old one never discards it.
 */
@Entity(tableName = "pending_changes", indices = [Index("target", "key", unique = true)])
data class PendingChange(
    val target: ChangeTarget,
    /** The ID of the movement or statement, or the key of the rule or Budget. */
    val key: String,
    val kind: ChangeKind,
    @PrimaryKey(autoGenerate = true) val sequence: Long = 0,
)

/** The only row says who is signed in and which spreadsheet they use. */
@Entity(tableName = "session")
data class Session(
    val email: String,
    val spreadsheetId: String,
    @PrimaryKey val id: Int = 0,
)

@Entity(tableName = "categories", primaryKeys = ["name"])
data class CategoryRow(
    @Embedded val category: Category,
    val position: Int,
    /** Without a row in Presupuesto, its Budget cannot be changed. */
    val hasBudgetRow: Boolean = true,
)

@Entity(tableName = "payment_methods", primaryKeys = ["name"])
data class PaymentMethodRow(@Embedded val method: PaymentMethod, val position: Int)

/** What only the user can solve, or needs to know about. */
enum class SyncProblem { ACCESS_LOST, SPREADSHEET_MISSING, SPREADSHEET_CHANGED, UNEXPECTED }

/** How the last finished sync ended. [detail] says where the problem is or, one per line, what is wrong in the invalid rows. */
@Entity(tableName = "sync_status")
data class SyncStatus(
    val problem: SyncProblem? = null,
    val detail: String? = null,
    val invalidRows: Int = 0,
    @PrimaryKey val id: Int = 0,
) {
    /** For the user to correct them in the spreadsheet (Y6). */
    val invalidRowList: List<String> get() = if (invalidRows == 0) emptyList() else detail.orEmpty().lines()
}

/** ISO text, so dates sort in the right order. */
class DateConverters {
    @ColumnTypeConverter fun date(value: String): LocalDate = LocalDate.parse(value)
    @ColumnTypeConverter fun text(value: LocalDate): String = value.toString()
    @ColumnTypeConverter fun month(value: String): YearMonth = YearMonth.parse(value)
    @ColumnTypeConverter fun text(value: YearMonth): String = value.toString()
    @ColumnTypeConverter fun dateTime(value: String): LocalDateTime = LocalDateTime.parse(value, DATE_TIME)
    @ColumnTypeConverter fun text(value: LocalDateTime): String = value.format(DATE_TIME)
}

// LocalDateTime.toString() drops the seconds when they are zero, which would break the order.
private val DATE_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS")
