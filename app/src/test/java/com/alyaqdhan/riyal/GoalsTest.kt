package com.alyaqdhan.riyal

import com.alyaqdhan.riyal.data.Goal
import com.alyaqdhan.riyal.data.Goals
import com.alyaqdhan.riyal.data.Txn
import com.alyaqdhan.riyal.data.TxnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

/** How far a goal is, and how long the rest takes at the rate of saving. Made-up figures. */
class GoalsTest {

    private val zone = ZoneOffset.UTC
    private val now = at(2026, 12, 8)
    private var n = 0

    private fun at(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).atStartOfDay(zone).toInstant().toEpochMilli() + 10 * 3_600_000L

    private fun txn(
        y: Int, m: Int, d: Int, amount: Long, type: TxnType,
        category: String = "other", currency: String = "OMR",
    ) = Txn(
        id = "t" + n++, atMillis = at(y, m, d), amountMinor = amount, currency = currency, type = type,
        merchant = "Example Cafe", sender = "ExampleBank", body = "", categoryId = category,
        categorySource = "auto", confidence = 90,
    )

    /** A salary of OMR 1,000.000 on the 1st and OMR 700.000 spent on the 10th: 300 saved a month. */
    private fun month(y: Int, m: Int) = listOf(
        txn(y, m, 1, 1_000_000, TxnType.INCOME, category = Goals.SALARY),
        txn(y, m, 10, 700_000, TxnType.EXPENSE),
    )

    private val history = month(2026, 9) + month(2026, 10) + month(2026, 11) + listOf(
        txn(2026, 12, 1, 1_000_000, TxnType.INCOME, category = Goals.SALARY),
        txn(2026, 12, 5, 200_000, TxnType.EXPENSE),
    )

    private fun goal(target: Long, start: Long = 0, since: Long = at(2026, 12, 1)) =
        Goal(id = "goal_1", name = "A car", targetMinor = target, currency = "OMR", startMinor = start, sinceMillis = since)

    @Test
    fun `what is saved is the start and what came in and stayed since`() {
        val e = Goals.estimate(goal(2_000_000, start = 500_000), history, now, zone)
        // 500 put by, then 1,000 in and 200 out this month.
        assertEquals(1_300_000, e.savedMinor)
        assertEquals(0.65f, e.fraction, 0.0001f)
        assertFalse(e.reached)
    }

    @Test
    fun `the rest takes as long as the last full months say`() {
        val e = Goals.estimate(goal(2_000_000, start = 500_000), history, now, zone)
        assertEquals(300_000L, e.monthlyMinor)
        // 700 left at 300 a month: two and a third months, so three, and three pay days.
        assertEquals(3, e.monthsLeft)
        assertEquals(72, e.daysLeft)
        assertEquals(3, e.salariesLeft)
    }

    @Test
    fun `a month the records begin partway into is left out of the rate`() {
        val records = listOf(txn(2026, 9, 20, 900_000, TxnType.EXPENSE)) + month(2026, 10) + month(2026, 11)
        assertEquals(listOf(YearMonth.of(2026, 11), YearMonth.of(2026, 10)), Goals.fullMonths(records, "OMR", now, zone))
        assertEquals(300_000L, Goals.estimate(goal(2_000_000), records, now, zone).monthlyMinor)
    }

    @Test
    fun `without a full month there is no rate to go by`() {
        val records = listOf(txn(2026, 12, 1, 1_000_000, TxnType.INCOME))
        val e = Goals.estimate(goal(2_000_000), records, now, zone)
        assertNull(e.monthlyMinor)
        assertNull(e.daysLeft)
    }

    @Test
    fun `spending more than comes in never gets there`() {
        val records = listOf(
            txn(2026, 10, 1, 500_000, TxnType.INCOME),
            txn(2026, 10, 9, 600_000, TxnType.EXPENSE),
            txn(2026, 11, 1, 500_000, TxnType.INCOME),
            txn(2026, 11, 9, 550_000, TxnType.EXPENSE),
        )
        val e = Goals.estimate(goal(2_000_000), records, now, zone)
        assertTrue((e.monthlyMinor ?: 0) < 0)
        assertNull(e.daysLeft)
        assertNull(e.monthsLeft)
    }

    @Test
    fun `a goal is reached once what is saved comes to it`() {
        val e = Goals.estimate(goal(1_000_000, start = 1_000_000), history, now, zone)
        assertTrue(e.reached)
        assertEquals(1f, e.fraction, 0f)
        assertNull(e.daysLeft)
    }

    @Test
    fun `a goal close by is counted in days, and pay days only where salaries are recorded`() {
        val noSalary = history.map { if (it.categoryId == Goals.SALARY) it.copy(categoryId = "business") else it }
        // 100 left at 300 a month: a third of a month.
        val e = Goals.estimate(goal(1_400_000, start = 500_000), noSalary, now, zone)
        assertEquals(11, e.daysLeft)
        assertEquals(1, e.monthsLeft)
        assertNull(e.salariesLeft)
    }

    @Test
    fun `transfers and other currencies are neither saved nor spent`() {
        val extra = history + listOf(
            txn(2026, 11, 15, 5_000_000, TxnType.TRANSFER),
            txn(2026, 12, 3, 5_000_000, TxnType.TRANSFER),
            txn(2026, 11, 20, 9_000_000, TxnType.EXPENSE, currency = "USD"),
        )
        val e = Goals.estimate(goal(2_000_000, start = 500_000), extra, now, zone)
        assertEquals(1_300_000, e.savedMinor)
        assertEquals(300_000L, e.monthlyMinor)
    }

    @Test
    fun `too slow to name a date is said so`() {
        val records = listOf(
            txn(2026, 10, 1, 1_000, TxnType.INCOME),
            txn(2026, 11, 1, 1_000, TxnType.INCOME),
        )
        val e = Goals.estimate(goal(9_000_000), records, now, zone)
        assertTrue((e.monthlyMinor ?: 0) > 0)
        assertNull(e.daysLeft)
    }
}
