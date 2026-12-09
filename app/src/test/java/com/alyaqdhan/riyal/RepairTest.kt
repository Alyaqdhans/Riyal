package com.alyaqdhan.riyal

import com.alyaqdhan.riyal.data.Account
import com.alyaqdhan.riyal.data.Repair
import com.alyaqdhan.riyal.data.Txn
import com.alyaqdhan.riyal.data.TxnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a repair would change, counted against what is here. Made-up records. */
class RepairTest {

    private fun txn(id: String, amount: Long = 1_000, type: TxnType = TxnType.EXPENSE, account: String? = "acc_a", category: String = "food") = Txn(
        id = id, atMillis = 1_800_000_000_000L, amountMinor = amount, currency = "OMR", type = type,
        fromAccountId = account, merchant = "Example Cafe", sender = "ExampleBank", body = "",
        categoryId = category, categorySource = "auto", confidence = 90,
    )

    private fun account(id: String, name: String) = Account(
        id = id, name = name, bankName = "Example Bank", last4 = null, currency = "OMR",
        openingBalanceMinor = 0, openingAtMillis = 0, senderIds = setOf("ExampleBank"),
    )

    @Test
    fun `the same reading again changes nothing`() {
        val records = listOf(txn("a"), txn("b"))
        val accounts = listOf(account("acc_a", "Main"))
        val changes = Repair.compare(records, records, accounts, accounts, setOf("a"), setOf("a"))
        assertTrue(changes.none)
    }

    @Test
    fun `records added, removed and read differently are counted apart`() {
        val before = listOf(txn("kept"), txn("gone"), txn("kind", type = TxnType.EXPENSE), txn("amount"), txn("routed"))
        val after = listOf(
            txn("kept"),
            txn("kind", type = TxnType.INCOME),
            txn("amount", amount = 2_000),
            txn("routed", account = "acc_b"),
            txn("new"),
        )
        val changes = Repair.compare(before, after, emptyList(), emptyList(), emptySet(), emptySet())
        assertEquals(1, changes.added)
        assertEquals(1, changes.removed)
        assertEquals(3, changes.changed)
        assertFalse(changes.none)
    }

    @Test
    fun `accounts found and gone are named, and newly reversed payments counted`() {
        val before = listOf(account("acc_a", "Main"), account("acc_ghost", "Ghost"))
        val after = listOf(account("acc_a", "Main"), account("acc_card", "Card"))
        val changes = Repair.compare(emptyList(), emptyList(), before, after, setOf("p1"), setOf("p1", "p2", "p3"))
        assertEquals(listOf("Card"), changes.accountsAdded)
        assertEquals(listOf("Ghost"), changes.accountsRemoved)
        assertEquals(2, changes.reversed)
    }
}
