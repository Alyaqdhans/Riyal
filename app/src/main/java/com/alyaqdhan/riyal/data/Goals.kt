package com.alyaqdhan.riyal.data

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * An amount to save towards. Nothing about it is kept by hand: what came in and did not
 * go out since [sinceMillis] is what was saved, on top of [startMinor], what was already
 * put by then. Saying how much is saved now starts the count again from that moment.
 */
data class Goal(
    val id: String,
    val name: String,
    val targetMinor: Long,
    val currency: String,
    /** What was already put by at [sinceMillis]. */
    val startMinor: Long = 0,
    /** From when the money saved counts towards the goal. */
    val sinceMillis: Long = 0,
) {
    companion object {
        const val ID_PREFIX = "goal_"
    }
}

/**
 * How far a [Goal] is, and how long the rest takes at the rate money has been saved
 * lately: what came in less what went out, a month at a time, over the last full
 * months. Transfers between the user's own accounts are neither, as everywhere.
 */
object Goals {

    /** The full months the rate of saving is taken over. */
    const val MONTHS = 3

    /** The category salaries are filed under, counted to give the wait in pay days. */
    const val SALARY = "salary"

    /** Past this the wait is "over ten years", not a date. */
    const val MAX_MONTHS = 120

    /** A month in days, on average. */
    private const val DAYS_PER_MONTH = 30.436875

    /**
     * Where a goal stands. [monthlyMinor] is null until a full month is in the records;
     * [daysLeft] and [monthsLeft] are null once it is reached, while the months save
     * nothing, or past [MAX_MONTHS]; [salariesLeft] is null besides where no salaries are
     * recorded.
     */
    data class Estimate(
        val savedMinor: Long,
        val targetMinor: Long,
        /** What a month saved, on average, over the last full months. */
        val monthlyMinor: Long?,
        val daysLeft: Int?,
        val monthsLeft: Int?,
        val salariesLeft: Int?,
    ) {
        val reached: Boolean get() = savedMinor >= targetMinor

        val fraction: Float
            get() = if (targetMinor <= 0) 1f else (savedMinor.toDouble() / targetMinor).toFloat().coerceIn(0f, 1f)
    }

    fun estimate(
        goal: Goal,
        txns: List<Txn>,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Estimate {
        val since = Stats.totalsIn(txns, goal.sinceMillis, Long.MAX_VALUE, goal.currency)
        val saved = (goal.startMinor + since.net).coerceAtLeast(0)
        val months = fullMonths(txns, goal.currency, now, zone)
        if (months.isEmpty()) return Estimate(saved, goal.targetMinor, null, null, null, null)

        var net = 0L
        var salaries = 0
        for (m in months) {
            val (start, end) = bounds(m, zone)
            net += Stats.totalsIn(txns, start, end, goal.currency).net
            salaries += txns.count {
                it.type == TxnType.INCOME && it.categoryId == SALARY && it.currency == goal.currency &&
                    it.atMillis >= start && it.atMillis < end
            }
        }
        val monthly = net / months.size
        val left = goal.targetMinor - saved
        if (left <= 0 || monthly <= 0) return Estimate(saved, goal.targetMinor, monthly, null, null, null)

        val monthsExact = left.toDouble() / monthly
        if (monthsExact > MAX_MONTHS) return Estimate(saved, goal.targetMinor, monthly, null, null, null)
        // Paid once a month, or twice: a month that missed a pay day or had two does not
        // make it one and a half.
        val pays = (salaries.toDouble() / months.size).roundToInt()
        return Estimate(
            savedMinor = saved,
            targetMinor = goal.targetMinor,
            monthlyMinor = monthly,
            daysLeft = ceil(monthsExact * DAYS_PER_MONTH).toInt().coerceAtLeast(1),
            monthsLeft = ceil(monthsExact).toInt().coerceAtLeast(1),
            salariesLeft = if (pays > 0) ceil(monthsExact * pays).toInt().coerceAtLeast(1) else null,
        )
    }

    /**
     * The last [MONTHS] months before [now]'s that the records cover whole. The month
     * they begin partway into (a scan reads back from a day, not a month) saved only part
     * of what a month does, so it is left out unless they begin in its first days.
     */
    internal fun fullMonths(txns: List<Txn>, currency: String, now: Long, zone: ZoneId): List<YearMonth> {
        val first = txns.asSequence().filter { it.type.isFlow && it.currency == currency }
            .minOfOrNull { it.atMillis } ?: return emptyList()
        val firstDay = Instant.ofEpochMilli(first).atZone(zone).toLocalDate()
        val from = YearMonth.from(firstDay).let { if (firstDay.dayOfMonth > FIRST_DAYS) it.plusMonths(1) else it }
        val current = YearMonth.from(Instant.ofEpochMilli(now).atZone(zone))
        return (1..MONTHS).map { current.minusMonths(it.toLong()) }.filter { it >= from }
    }

    /** How far into a month the records may begin and still count it whole. */
    private const val FIRST_DAYS = 3

    private fun bounds(month: YearMonth, zone: ZoneId): Pair<Long, Long> =
        month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() to
            month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
}
