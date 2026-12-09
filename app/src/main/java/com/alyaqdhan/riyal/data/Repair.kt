package com.alyaqdhan.riyal.data

/**
 * What a repair would change: the records and accounts as the inbox reads now, from a
 * clean start, against what the store holds. Records are matched by id, which is a hash
 * of their message, so a record read again is the same record, read the same or not.
 */
data class RepairChanges(
    /** Records the reading makes that are not here. */
    val added: Int,
    /** Records here that the reading no longer makes. */
    val removed: Int,
    /** Records read differently: their kind, amount, account, category or shop. */
    val changed: Int,
    /** Accounts the reading finds that are not here, by name. */
    val accountsAdded: List<String>,
    /** Accounts here that the reading does not find, by name. */
    val accountsRemoved: List<String>,
    /** Payments that come out marked as taken back by the bank. */
    val reversed: Int,
) {
    val none: Boolean
        get() = added == 0 && removed == 0 && changed == 0 &&
            accountsAdded.isEmpty() && accountsRemoved.isEmpty() && reversed == 0
}

object Repair {

    /** The store's copy a repair reads into, beside the real one. */
    const val FILE_NAME = "riyal_repair.json"

    fun compare(
        before: List<Txn>,
        after: List<Txn>,
        accountsBefore: List<Account>,
        accountsAfter: List<Account>,
        reversedBefore: Set<String>,
        reversedAfter: Set<String>,
    ): RepairChanges {
        val was = before.associateBy { it.id }
        val now = after.associateBy { it.id }
        val changed = now.count { (id, t) -> was[id]?.let { readDifferently(it, t) } ?: false }
        val idsBefore = accountsBefore.mapTo(HashSet()) { it.id }
        val idsAfter = accountsAfter.mapTo(HashSet()) { it.id }
        return RepairChanges(
            added = (now.keys - was.keys).size,
            removed = (was.keys - now.keys).size,
            changed = changed,
            accountsAdded = accountsAfter.filter { it.id !in idsBefore }.map { it.displayName },
            accountsRemoved = accountsBefore.filter { it.id !in idsAfter }.map { it.displayName },
            reversed = (reversedAfter - reversedBefore).size,
        )
    }

    private fun readDifferently(a: Txn, b: Txn): Boolean =
        a.type != b.type || a.amountMinor != b.amountMinor || a.currency != b.currency ||
            a.fromAccountId != b.fromAccountId || a.toAccountId != b.toAccountId ||
            a.categoryId != b.categoryId || a.merchant != b.merchant
}
