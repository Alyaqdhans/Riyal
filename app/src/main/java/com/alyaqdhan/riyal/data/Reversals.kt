package com.alyaqdhan.riyal.data

import kotlin.math.abs

/**
 * A bank taking a card payment back: "your transaction on card for OMR 0.100 has been
 * reversed and credited to ####0013". Not a record of its own - the payment and its
 * reversal together moved nothing - but the payment it takes back must stop counting.
 */
data class Reversal(
    /** The reversal message's own id. */
    val id: String,
    val sender: String,
    val atMillis: Long,
    val amountMinor: Long,
    val currency: String,
    /**
     * The record that brought the money back, where the bank wrote the return as money in
     * of its own ("تم إسترجاع ... من <name>"): beside the payment it undoes, it is no
     * income, so it counts towards nothing either.
     */
    val recordId: String? = null,
)

/**
 * Which payment each reversal takes back.
 *
 * The reader skips a reversal as "no money moved", which is right on its own and wrong
 * beside the payment: that one was recorded, so the money counted as spent though it
 * came straight back. And the two do not arrive in order - a bank sends the reversal a
 * moment before the payment as often as after it - so nothing here assumes which came
 * first.
 */
object Reversals {

    /** How far apart a payment and its reversal can be, either way round. */
    const val WINDOW_MILLIS = 7L * 24 * 60 * 60 * 1000

    /**
     * Payment id to the reversal that took it back: for each reversal, the nearest money-out
     * record in time, on either side of it, from the same sender and for the same amount
     * (what the bank charged, for one bought abroad), that no other reversal took. A record
     * made by hand is the user's own and is never taken back.
     */
    fun pair(records: List<Txn>, reversals: List<Reversal>): Map<String, Reversal> {
        if (reversals.isEmpty()) return emptyMap()
        val payments = records.filter { it.type == TxnType.EXPENSE && !it.manual }
            .groupBy { it.sender.trim().lowercase() }
        val taken = HashMap<String, Reversal>()
        for (r in reversals.sortedBy { it.atMillis }) {
            val payment = payments[r.sender.trim().lowercase()].orEmpty()
                .filter { p ->
                    p.id !in taken &&
                        abs(p.atMillis - r.atMillis) <= WINDOW_MILLIS &&
                        ((p.amountMinor == r.amountMinor && p.currency == r.currency) ||
                            (p.originalAmountMinor == r.amountMinor && p.originalCurrency == r.currency))
                }
                .minByOrNull { abs(it.atMillis - r.atMillis) }
                ?: continue
            taken[payment.id] = r
        }
        return taken
    }

    /**
     * Words a bank writes money sent back into the account it left with ("تم إسترجاع ر.ع
     * 1.000 في حساب ... من <name>", a transfer that did not go through). Such a message is
     * money in, and read as it; [returned] finds the payment it undoes.
     */
    val RETURN_WORDS = listOf("استرجاع", "إسترجاع")

    fun isReturn(body: String): Boolean = RETURN_WORDS.any { it in body }

    private val SPACES = Regex("\\s+")

    /**
     * Payment id to the money-in record that brought it back: for each record worded as a
     * return, the money-out record from the same sender for the same amount, into the
     * account it left, within [WINDOW_MILLIS] either way, that nothing else took back -
     * one to the same name before any other, then the nearest in time. A return that
     * matches no payment stays the money in it is, and neither side is ever one made by
     * hand. [taken] are the payments a reversal message already took back.
     */
    fun returned(records: List<Txn>, taken: Set<String>): Map<String, Reversal> {
        val returns = records.filter { it.type == TxnType.INCOME && !it.manual && isReturn(it.body) }
        if (returns.isEmpty()) return emptyMap()
        val payments = records.filter { it.type == TxnType.EXPENSE && !it.manual && it.id !in taken }
            .groupBy { it.sender.trim().lowercase() }
        val out = HashMap<String, Reversal>()
        for (r in returns.sortedBy { it.atMillis }) {
            val payment = payments[r.sender.trim().lowercase()].orEmpty()
                .filter { p ->
                    p.id !in out &&
                        abs(p.atMillis - r.atMillis) <= WINDOW_MILLIS &&
                        ((p.amountMinor == r.amountMinor && p.currency == r.currency) ||
                            (p.originalAmountMinor == r.amountMinor && p.originalCurrency == r.currency)) &&
                        (p.fromAccountId == null || r.toAccountId == null || p.fromAccountId == r.toAccountId)
                }
                .minWithOrNull(
                    compareBy<Txn>({ if (sameName(it.merchant, r.merchant)) 0 else 1 }, { abs(it.atMillis - r.atMillis) })
                )
                ?: continue
            out[payment.id] = Reversal(r.id, r.sender, r.atMillis, r.amountMinor, r.currency, recordId = r.id)
        }
        return out
    }

    private fun sameName(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        fun key(s: String) = s.trim().lowercase().replace(SPACES, " ")
        return key(a) == key(b)
    }
}
