package com.alyaqdhan.riyal.data

/**
 * Whether each sender in the inbox is read, the way the scan's sender gate decides it,
 * for Settings › Lists to show and change.
 */
object SenderLists {

    enum class Status {
        /** Ignored by the user: nothing it sends is read. */
        IGNORED,

        /** A bank by its name, or the sender of one of the user's accounts. Read. */
        BANK,

        /** Not a bank, but the user asked for it to be read. */
        ADDED,

        /** A phone number: a person, never read unless added. */
        PHONE,

        /** An advertiser ("AD-..."): offers and draws, never read unless added. */
        ADVERT,

        /** Not a bank and not added, so the gate leaves it out. */
        LEFT_OUT,
    }

    data class Row(
        val sender: String,
        val status: Status,
        /** A bank by name or by account: read unless ignored, so never merely left out. */
        val bank: Boolean,
    ) {
        val read: Boolean get() = status == Status.BANK || status == Status.ADDED
    }

    /** "+96891234567", "9123 4567"… anything that is just a phone number. */
    fun isPhoneNumber(sender: String): Boolean =
        sender.isNotBlank() && sender.all { it.isDigit() || it in "+ -()" }

    /**
     * "AD-Example": advertising sender names begin "AD-", and what they send is offers
     * and prize draws, never an account's money - even under a bank's name, which is how a
     * bank's own promotions came to be read as its alerts. "ADCB" is a bank, not one.
     */
    fun isAdvertSender(sender: String): Boolean = advertPrefix.containsMatchIn(sender.trim())

    private val advertPrefix = Regex("^AD[-_.]", RegexOption.IGNORE_CASE)

    private fun key(sender: String) = sender.trim().lowercase()

    fun statusOf(
        sender: String,
        accounts: List<Account>,
        ignored: Set<String>,
        added: Set<String>,
    ): Status {
        val k = key(sender)
        return when {
            ignored.any { key(it) == k } -> Status.IGNORED
            added.any { key(it) == k } -> if (isBank(sender, accounts)) Status.BANK else Status.ADDED
            isAdvertSender(sender) -> Status.ADVERT
            isPhoneNumber(sender) -> Status.PHONE
            isBank(sender, accounts) -> Status.BANK
            else -> Status.LEFT_OUT
        }
    }

    /** Whether the scan reads what [sender] sends: a bank, or a sender the user added. */
    fun reads(sender: String, accounts: List<Account>, ignored: Set<String>, added: Set<String>): Boolean =
        statusOf(sender, accounts, ignored, added).let { it == Status.BANK || it == Status.ADDED }

    fun isBank(sender: String, accounts: List<Account>) =
        Banks.looksLikeBank(sender) || AccountDiscovery.isKnownSender(accounts, sender)

    /**
     * Every sender once, however its case and spacing varied, with what is read first,
     * then what is left out, then what is ignored; by name within each.
     */
    fun rows(
        senders: Collection<String>,
        accounts: List<Account>,
        ignored: Set<String>,
        added: Set<String>,
    ): List<Row> =
        (senders + ignored + added)
            .filter { it.isNotBlank() }
            .distinctBy { key(it) }
            .map { Row(it.trim(), statusOf(it, accounts, ignored, added), isBank(it, accounts) && !isAdvertSender(it)) }
            .sortedWith(
                compareBy<Row>(
                    {
                        when (it.status) {
                            Status.BANK, Status.ADDED -> 0
                            Status.LEFT_OUT, Status.PHONE, Status.ADVERT -> 1
                            Status.IGNORED -> 2
                        }
                    },
                    { it.sender.lowercase() },
                ),
            )
}
