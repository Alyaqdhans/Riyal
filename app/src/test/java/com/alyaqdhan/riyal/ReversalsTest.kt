package com.alyaqdhan.riyal

import com.alyaqdhan.riyal.core.Prefs
import com.alyaqdhan.riyal.data.Reversal
import com.alyaqdhan.riyal.data.Reversals
import com.alyaqdhan.riyal.data.SmsParser
import com.alyaqdhan.riyal.data.Txn
import com.alyaqdhan.riyal.data.TxnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A payment the bank took back counts towards nothing, whichever message came first. Made-up. */
class ReversalsTest {

    private val minute = 60_000L
    private val base = 1_800_000_000_000L

    private fun payment(id: String, amount: Long, at: Long, sender: String = "ExampleBank", manual: Boolean = false) = Txn(
        id = id, atMillis = base + at, amountMinor = amount, currency = "OMR", type = TxnType.EXPENSE,
        fromAccountId = "acc_a", merchant = "EXAMPLE PAY", sender = sender, body = "b $id",
        categoryId = "other", categorySource = "auto", confidence = 90, manual = manual,
    )

    private fun reversal(id: String, amount: Long, at: Long, sender: String = "ExampleBank") =
        Reversal(id, sender, base + at, amount, "OMR")

    @Test
    fun `a reversal takes back the payment it came with`() {
        val pairs = Reversals.pair(listOf(payment("p1", 100, 0)), listOf(reversal("r1", 100, 3 * minute)))
        assertEquals("r1", pairs["p1"]?.id)
    }

    @Test
    fun `the reversal can arrive before the payment`() {
        val pairs = Reversals.pair(listOf(payment("p1", 100, 3 * minute)), listOf(reversal("r1", 100, 0)))
        assertEquals("r1", pairs["p1"]?.id)
    }

    @Test
    fun `the nearest payment of the amount is the one taken back, and only once`() {
        val payments = listOf(payment("old", 100, 0), payment("near", 100, 60 * minute), payment("other", 250, 61 * minute))
        val pairs = Reversals.pair(payments, listOf(reversal("r1", 100, 62 * minute)))
        assertEquals(setOf("near"), pairs.keys)
        // Two reversals of the same amount take back two payments, not one twice.
        val both = Reversals.pair(payments, listOf(reversal("r1", 100, 62 * minute), reversal("r2", 100, 63 * minute)))
        assertEquals(setOf("near", "old"), both.keys)
    }

    @Test
    fun `nothing is taken back that does not match`() {
        val payments = listOf(payment("p1", 100, 0), payment("mine", 100, minute, manual = true))
        // Another amount, another sender, or too long after.
        assertTrue(Reversals.pair(payments, listOf(reversal("r1", 150, minute))).isEmpty())
        assertTrue(Reversals.pair(payments, listOf(reversal("r1", 100, minute, sender = "OtherBank"))).isEmpty())
        assertTrue(Reversals.pair(listOf(payment("p1", 100, 0)), listOf(reversal("r1", 100, Reversals.WINDOW_MILLIS + minute))).isEmpty())
        // A record made by hand is never taken back.
        assertEquals(setOf("p1"), Reversals.pair(payments, listOf(reversal("r1", 100, minute))).keys)
    }

    @Test
    fun `the reader finds a reversal's amount`() {
        val parser = SmsParser(Prefs.DEFAULT_EXPENSE_KEYWORDS, Prefs.DEFAULT_INCOME_KEYWORDS, "OMR")
        val body = "Dear customer, your transaction on card for OMR 0.100 has been reversed and credited to " +
            "1111XXXXXXXX2222 on 09/11/2026 11:44:42. New Available Balance is OMR 5.250."
        // Skipped on its own, as before.
        assertTrue(parser.parse(body) is SmsParser.Result.Skipped)
        assertEquals(100L, parser.reversalOf(body)?.amountMinor)
        assertNull(parser.reversalOf("Card of a/c 1111XXXXXXXX2222 used for OMR 0.100 at EXAMPLE PAY. Avl Bal OMR 5.250."))
    }

    // ── money written as coming back ──

    private fun sent(id: String, amount: Long, at: Long, to: String, account: String? = "acc_a") = Txn(
        id = id, atMillis = base + at, amountMinor = amount, currency = "OMR", type = TxnType.EXPENSE,
        fromAccountId = account, merchant = to, sender = "ExampleBank",
        body = "تم سحب ر.ع 1.000 من حساب رقم 001 ###### 00999 الى $to.",
        categoryId = "other", categorySource = "auto", confidence = 100,
    )

    private fun back(id: String, amount: Long, at: Long, from: String, account: String? = "acc_a") = Txn(
        id = id, atMillis = base + at, amountMinor = amount, currency = "OMR", type = TxnType.INCOME,
        toAccountId = account, merchant = from, sender = "ExampleBank",
        body = "تم إسترجاع ر.ع 1.000 في حساب رقم 00999 ###### 00999 من $from.",
        categoryId = "income", categorySource = "auto", confidence = 100,
    )

    @Test
    fun `money written as coming back undoes the payment to the same name`() {
        val records = listOf(
            sent("p1", 1_000, 0, "EXAMPLE PERSON"),
            sent("other", 1_000, 2 * minute, "ANOTHER PERSON"),
            back("r1", 1_000, 2 * minute + 2_000, "EXAMPLE PERSON"),
        )
        val pairs = Reversals.returned(records, emptySet())
        // The nearer payment went to someone else: the one to the same name is undone.
        assertEquals(setOf("p1"), pairs.keys)
        assertEquals("r1", pairs["p1"]?.recordId)
    }

    @Test
    fun `money back matching no payment stays money in`() {
        val records = listOf(
            sent("p1", 1_000, 0, "EXAMPLE PERSON", account = "acc_a"),
            back("r1", 1_000, minute, "EXAMPLE PERSON", account = "acc_b"),
            back("r2", 2_500, minute, "EXAMPLE PERSON"),
        )
        // Into another account, or another amount: nothing is undone.
        assertTrue(Reversals.returned(records, emptySet()).isEmpty())
        // A payment a reversal message already took back is not taken twice.
        assertTrue(Reversals.returned(listOf(sent("p1", 1_000, 0, "X"), back("r1", 1_000, minute, "X")), setOf("p1")).isEmpty())
    }

    @Test
    fun `ordinary money in is never taken for money back`() {
        val pay = sent("p1", 1_000, 0, "EXAMPLE PERSON")
        val income = back("r1", 1_000, minute, "EXAMPLE PERSON").copy(body = "تم إيداع ر.ع 1.000 في حساب رقم 00999 ###### 00999 من EXAMPLE PERSON.")
        assertTrue(Reversals.returned(listOf(pay, income), emptySet()).isEmpty())
    }
}
