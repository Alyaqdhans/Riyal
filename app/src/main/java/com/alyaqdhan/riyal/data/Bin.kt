package com.alyaqdhan.riyal.data

/**
 * A record the user removed, kept to be brought back (Settings › Deleted): [shown] as it was
 * listed, and the stored records it stood for - one, or the two halves of a transfer.
 */
data class BinRecord(val shown: Txn, val raw: List<Txn>, val atMillis: Long)

/**
 * An account the user deleted - by itself, or with a sender they said was not their bank -
 * kept to be brought back, with the records that pointed at it: each record's id, and
 * whether the money left by it (true) or arrived in it (false).
 */
data class BinAccount(val account: Account, val atMillis: Long, val links: List<Pair<String, Boolean>>)
