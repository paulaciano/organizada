package com.ladelpueblo.organizada.data.local

import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import androidx.room3.ColumnTypeConverter
import com.ladelpueblo.organizada.domain.Movement
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@Entity(tableName = "movements", primaryKeys = ["id"])
data class MovementRow(@Embedded val movement: Movement)

enum class ChangeKind { SAVE, DELETE }

/**
 * A movement whose spreadsheet row is out of date. There is at most one per movement: a newer change replaces the
 * waiting one and gets a new [sequence], so finishing the upload of the old one never discards it.
 */
@Entity(tableName = "pending_changes", indices = [Index("movementId", unique = true)])
data class PendingChange(
    val movementId: String,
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
