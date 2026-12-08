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
}
