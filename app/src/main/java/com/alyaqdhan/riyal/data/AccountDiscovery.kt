package com.alyaqdhan.riyal.data

/**
 * What a sender id tells us about a bank. Kept apart from [ScanEngine] because two
 * different jobs need it: the scanner, to decide whether an unreadable message is worth
 * showing you, and [AccountDiscovery], to put a real bank name on a proposed account.
 */
object Banks {

    /**
     * Omani (and common regional) bank sender brands that don't say "bank", mapped to
     * how the bank actually writes its own name. Anything not listed is still picked up
     * by sender learning once one of its messages parses as a real transaction.
     */
    private val BRANDS = linkedMapOf(
        "bankmuscat" to "Bank Muscat",
        "meethaq" to "Meethaq Islamic",
        "nbo" to "National Bank of Oman",
        "muzn" to "Muzn Islamic",
        "soharintl" to "Sohar International",
        "soharisl" to "Sohar Islamic",
        "dhofar" to "Bank Dhofar",
        "maisarah" to "Maisarah Islamic",
        "alizz" to "Alizz Islamic Bank",
        "izzbank" to "Alizz Islamic Bank",
        "nizwa" to "Bank Nizwa",
        "omanarab" to "Oman Arab Bank",
        "oab" to "Oman Arab Bank",
        // Ahli Bank's Islamic window texts as "ahliislamic", one word, where "ahli" - a
        // short key, so only ever a whole word - cannot be found. Before "ahli", so it
        // keeps its own name when it is written apart ("Ahli Islamic").
        "ahliislamic" to "Ahli Islamic",
        "ahli" to "Ahli Bank",
        "hsbc" to "HSBC",
        "qnb" to "QNB",
        "cbd" to "Commercial Bank of Dubai",
        "sib" to "Sharjah Islamic Bank",
        "sbi" to "State Bank of India",
        // A wallet, not a bank, but its Mojab card holds a balance and is paid from like
        // an account, and its alerts quote that balance after every payment.
        "thawani" to "Thawani Pay",
        "muscat" to "Bank Muscat",
    )

    private fun squash(sender: String) =
        sender.lowercase().replace(" ", "").replace("-", "").replace("_", "")

    // Compiled once. looksLikeBank asks matches() about every brand it knows, and a
    // scan asks that about every message, so a Regex built per call was compiled
    // thousands of times over an inbox.
    private val CAMEL_BREAK = Regex("(?<=[a-z])(?=[A-Z])")
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val RUN_OF_SPACE = Regex("\\s+")

    /** The sender split into words, with camelCase treated as a word break. */
    private fun words(sender: String): List<String> =
        sender.replace(CAMEL_BREAK, " ")
            .lowercase()
            .split(NON_WORD)
            .filter { it.isNotEmpty() }

    /**
     * Whether [key] names this sender's bank. Short keys are acronyms ("nbo", "sib",
     * "oab") and must be a whole word: as substrings they fire inside ordinary names -
     * "Makasib" contains "sib" - and mislabel an account with the wrong bank entirely.
     */
    private fun matches(key: String, sender: String): Boolean =
        if (key.length <= 4) key in words(sender) else key in squash(sender)

    /** Every bank this list can name, in the order a picker shows them. */
    val KNOWN: List<String> get() = BRANDS.values.distinct().sorted()

    /** "BankMuscat", "Bank Dhofar", "بنك نزوى"… plus brands that omit the word "bank". */
    fun looksLikeBank(sender: String): Boolean {
        val s = squash(sender)
        if ("bank" in s || "بنك" in s || "مصرف" in s) return true
        return BRANDS.keys.any { matches(it, sender) }
    }

    /**
     * The bank's own name for a sender id, for display on an account. Falls back to the
     * sender itself with camel-case split ("BankMuscat" → "Bank Muscat"), which reads
     * far better than the raw id and is still recognisably what the message came from.
     */
    fun displayName(sender: String): String {
        BRANDS.entries.firstOrNull { matches(it.key, sender) }?.let { return it.value }
        return sender.trim()
            .replace(CAMEL_BREAK, " ")
            .replace(RUN_OF_SPACE, " ")
            .ifBlank { sender }
    }
}

/**
 * Turns a scanned inbox into proposed [Account]s, so first-run setup starts from what
 * the bank already told you rather than from an empty form.
 *
 * The key trick is that banks quote a running balance in almost every message
 * ("Avl Bal OMR 1,240.500"). [SmsParser] captures the newest one it sees per account;
 * from there the opening balance is just that figure, valid from that moment on, and
 * every later message moves it. Accounts whose balance was never quoted come back with
 * [Account.needsBalance] set so the confirmation screen knows to ask for it.
 */
object AccountDiscovery {

    /** One parsed message, reduced to what account setup cares about. */
    /**
     * Bumped when the rules that tidy existing accounts change: it is in the scan's
     * fingerprint, so the next scan reads everything and the new rules see every message.
     * A bank newly named in [Banks] bumps it too: its older messages are read only then.
     *
     * 7: a number quoted once in messages without a balance is a reference, and a minority
     * account needs two messages on a line of its own to stay.
     */
    const val VERSION = 7

    /** A sender as one bank, however it is spelled: case, spaces and dots set aside. */
    fun senderKey(sender: String): String = sender.lowercase().filter { it.isLetterOrDigit() }

    data class Observation(
        val sender: String,
        val accountTail: String?,
        val currency: String,
        val balanceMinor: Long?,
        val atMillis: Long,
        /** Effect on the account: positive for money in, negative for money out. */
        val signedMinor: Long,
        /** The tail names a card, which is not an account number. */
        val tailIsCard: Boolean = false,
        /** The balance line it is on ([BalanceChain]); null when it quoted no balance. */
        val line: Int? = null,
        /** The account it already belongs to: a stored record, read back for context. */
        val accountId: String? = null,
        /** The digits before the mask of a masked account number ([SmsParser.Result.Parsed.accountHead]). */
        val head: String? = null,
        /** The digit groups of a masked account number ([SmsParser.Result.Parsed.accountGroups]). */
        val groups: List<String>? = null,
    ) {
        /**
         * Whether [digits] are one of this masked number's groups without being the one
         * it was settled on: where "00210" stands in "001 ###### 00210".
         */
        fun namesGroup(digits: String): Boolean =
            head?.endsWith(digits) == true || groups?.any { it.takeLast(4) == digits } == true

        /** The digits only when they name an account, which is what an account is keyed by. */
        val accountNumberTail: String? get() = accountTail?.takeUnless { tailIsCard }
    }

    /**
     * The number each balance line quotes most: the account that line is. Ties go to the
     * number quoted most recently.
     */
    fun lineTails(observations: List<Observation>): Map<Int, String> =
        observations.filter { it.line != null && it.accountNumberTail != null }
            .groupBy { it.line!! }
            .mapValues { (_, group) ->
                group.groupBy { it.accountNumberTail!! }
                    .maxWith(compareBy({ it.value.size }, { e -> e.value.maxOf { it.atMillis } }))
                    .key
            }

    /**
     * Which of the digits one sender's messages quote are account numbers.
     *
     * A bank does not only quote your account. A transfer quotes the other party's, and
     * some messages put a reference where the account usually goes; taken at their word,
     * one Bank Nizwa account became seven. The balances decide instead: a number is an
     * account when it is what some balance line mostly quotes, and it has to come up more
     * than once - a reference never repeats. A number in messages that quote no balance
     * has to come up twice as well, at a bank whose balances show its accounts: a
     * transfer quoting a reference without a balance founded an account of its own, a
     * new one for every transfer. A bank that quotes no balance at all keeps the old
     * reading, every number an account, because nothing says otherwise.
     *
     * A sender whose numbers all appear once still has an account; its best-quoted
     * number names it.
     */
    private fun accountTails(all: List<Observation>, tops: Map<Int, String>): List<String> {
        val counts = all.mapNotNull { it.accountNumberTail }.groupingBy { it }.eachCount()
        val onLines = all.mapNotNull { o -> o.line?.let { tops[it] } }.distinct()
        val unlined = all.filter { it.line == null }.mapNotNull { it.accountNumberTail }.distinct()
        val unlinedAccounts = if (onLines.isEmpty()) unlined else unlined.filter { (counts[it] ?: 0) >= 2 }
        val tails = (onLines.filter { (counts[it] ?: 0) >= 2 } + unlinedAccounts).distinct()
        if (tails.isNotEmpty() || onLines.isEmpty()) return tails
        return listOf(onLines.maxWith(compareBy { counts[it] ?: 0 }))
    }

    fun propose(observations: List<Observation>, colorOffset: Int = 0): List<Account> {
        if (observations.isEmpty()) return emptyList()

        // Banks are not consistent about how they spell their own sender id: the same
        // bank arrives as "BankMuscat", "BANKMUSCAT" and "Bank Muscat". Grouping on the
        // exact text gave every spelling an account of its own - a tester's two banks
        // came back as six - and since the id below is built from the lowercased sender,
        // those extra accounts all claimed the same id. Two rows sharing a key is what
        // brought the accounts screen down.
        val bySender = observations.groupBy { senderKey(it.sender) }
            .filterKeys { it.isNotBlank() }
        val tops = lineTails(observations)
        val out = ArrayList<Account>()

        for ((_, all) in bySender) {
            // The spelling the bank used most often speaks for the group; it is what the
            // account is named after and keyed by.
            val sender = all.groupingBy { it.sender.trim() }.eachCount()
                .maxByOrNull { it.value }?.key ?: continue
            if (!holdsAnAccount(sender, all)) continue
            // Card digits are not an account number, so they never define an account -
            // otherwise every card you carry becomes a bank account you don't have.
            val tails = accountTails(all, tops)
            // What to do with messages that never quote an account number:
            //  · sender names no account anywhere → it has one account, best effort
            //  · sender names exactly one → they belong to it
            //  · sender names several → a message goes where its own number or its
            //    balance line says. One that neither places cannot be attributed, and
            //    inventing an extra "Main" for it would invent an account the user
            //    doesn't have (Bank Muscat's three accounts became four this way). It is
            //    left unassigned instead, and can be placed by hand from the row.
            val groups: Map<String?, List<Observation>> = when (tails.size) {
                0 -> mapOf(null to all)
                1 -> mapOf(tails[0] as String? to all)
                else -> all.mapNotNull { o ->
                    val tail = o.accountNumberTail?.takeIf { it in tails }
                        ?: o.line?.let { tops[it] }?.takeIf { it in tails }
                    tail?.let { it to o }
                }.groupBy({ it.first }, { it.second })
            }
            for ((tail, group) in groups) {
                out += accountFor(sender, tail, group, indexHint = out.size + colorOffset)
            }
        }
        return out.sortedWith(compareBy({ it.bankName }, { it.last4 ?: "" }))
    }

    /**
     * The account each balance line belongs to, where something says: a stored record on
     * the line, or the number the line quotes most being one an account answers to.
     * Lines whose evidence points two ways are left out.
     */
    fun lineAccounts(accounts: List<Account>, observations: List<Observation>): Map<Int, String> {
        val tops = lineTails(observations)
        val out = HashMap<Int, String>()
        for ((line, group) in observations.filter { it.line != null }.groupBy { it.line!! }) {
            val sender = group.first().sender
            val byTail = tops[line]?.let { tail -> ownerOf(accounts, sender, tail) }
            val stored = group.mapNotNull { it.accountId }.distinct()
            val id = when {
                byTail != null && (stored.isEmpty() || stored == listOf(byTail)) -> byTail
                byTail == null && stored.size == 1 -> stored[0]
                else -> null
            }
            if (id != null) out[line] = id
        }
        return out
    }

    /** The account of [sender] that answers to [tail], by its own number or an alias. */
    fun ownerOf(accounts: List<Account>, sender: String, tail: String): String? {
        val s = senderKey(sender)
        return accounts.firstOrNull { a ->
            a.answersTo(tail) && a.senderIds.any { senderKey(it) == s }
        }?.id
    }

    /**
     * Accounts that the balances show were never accounts: every message quoting their
     * number sits on a line that another of the sender's accounts is mostly quoted on, so
     * the number was a reference or the other party's. Each comes back with the account
     * it really is, to be folded into it. Only a pass that read everything can say
     * "every message", and one the user named is left alone; a name means they meant it.
     */
    fun foreignAccounts(accounts: List<Account>, observations: List<Observation>): Map<String, String> {
        val tops = lineTails(observations)
        val lines = lineAccounts(accounts, observations)
        val out = HashMap<String, String>(minorityFolds(accounts, observations))
        for (account in accounts) {
            if (account.id in out) continue
            val tail = account.last4 ?: continue
            val senders = account.senderIds.mapTo(HashSet()) { senderKey(it) }
            val mine = observations.filter { senderKey(it.sender) in senders }
            val quoting = mine.filter { it.accountNumberTail == tail }
            headFoldOf(account, accounts, mine)?.let {
                out[account.id] = it
                continue
            }
            if (account.name.isNotBlank()) continue
            val owner = if (quoting.isEmpty()) {
                // Nothing quotes its number any more: an earlier reading took it from a
                // message that is now read better ("00210 ###### 001" was "0210"). The
                // message the account was opened from - the one whose balance it started
                // with - says which account that really was.
                if (account.needsBalance) continue
                val founding = mine.firstOrNull {
                    it.atMillis + 1 == account.openingAtMillis && it.balanceMinor == account.openingBalanceMinor
                } ?: continue
                founding.accountNumberTail?.let { ownerOf(accounts, founding.sender, it) }
                    ?: founding.line?.let { lines[it] }
                    ?: continue
            } else {
                if (quoting.any { it.line == null }) continue
                val owners = quoting.map { o ->
                    tops[o.line]?.takeIf { it != tail }?.let { ownerOf(accounts, o.sender, it) }
                }
                owners.distinct().singleOrNull() ?: continue
            }
            if (owner != account.id) out[account.id] = owner
        }
        return out
    }

    /**
     * Which group of a masked account number is the account, decided by the bank's
     * messages rather than by the order the digits happen to be written in.
     *
     * A masked number shows two groups of digits, and banks do not keep them in one
     * order: Bank Nizwa writes one account "002########001", "001 ###### 00210" and
     * "001######00210". So each number is taken as the pair it is, and the pairs are
     * joined into accounts by what the balances prove: numbers on one balance line are
     * one account, and so are two runs of numbers that share a group and never overlap
     * in time (the account renumbered, as Bank Nizwa's prefix went from "002" to
     * "00210" while the balance carried on). An account is then known by the group all
     * its numbers share; where two do, by the one no other account also has - two
     * accounts at one branch share the branch, never their ends - and failing that by
     * the shorter, an account's last digits being shorter than a branch.
     *
     * Every masked number's [Observation.accountTail] becomes its account's group.
     * Numbers nothing decides keep the parser's first answer: an account whose numbers
     * share no group at all among them.
     */
    fun resolveMaskedTails(observations: List<Observation>): List<Observation> {
        val out = observations.toMutableList()
        fun last4(g: String) = g.takeLast(4)
        val masked = observations.indices.filter { i ->
            val o = observations[i]
            !o.tailIsCard && (o.groups?.map(::last4)?.distinct()?.size ?: 0) >= 2
        }
        for ((_, idx) in masked.groupBy { senderKey(observations[it].sender) }) {
            val pairOf = idx.associateWith { i -> observations[i].groups!!.map(::last4).distinct().sorted() }
            val keyOf = pairOf.mapValues { it.value.joinToString("|") }
            val parent = HashMap<String, String>()
            fun find(x: String): String {
                var r = x
                while (parent[r] != null && parent[r] != r) r = parent.getValue(r)
                return r
            }
            fun union(a: String, b: String) {
                val ra = find(a)
                val rb = find(b)
                if (ra != rb) parent[ra] = rb
            }
            keyOf.values.forEach { parent.putIfAbsent(it, it) }
            // One balance line is one account, whatever its numbers look like - though a
            // number sharing no group with the one the line quotes most is someone else's,
            // quoted on a transfer, and is left to itself.
            idx.filter { observations[it].line != null }
                .groupBy { observations[it].line!! }
                .values.forEach { members ->
                    val keys = members.map(keyOf::getValue)
                    val top = keys.groupingBy { it }.eachCount().maxBy { it.value }.key
                    val topGroups = top.split("|")
                    keys.distinct()
                        .filter { k -> k != top && k.split("|").any { it in topGroups } }
                        .forEach { union(it, top) }
                }

            fun clusters() = keyOf.values.distinct().groupBy(::find)
            fun common(keys: List<String>) = keys.map { it.split("|").toSet() }.reduce { a, b -> a intersect b }
            fun span(keys: List<String>): LongRange {
                val times = idx.filter { keyOf.getValue(it) in keys }.map { observations[it].atMillis }
                return times.min()..times.max()
            }
            // Renumbered: two runs sharing a group whose times never overlap.
            var merged = true
            while (merged) {
                merged = false
                val list = clusters().values.toList()
                loop@ for (a in list.indices) for (b in a + 1 until list.size) {
                    val ka = list[a]
                    val kb = list[b]
                    if ((common(ka) intersect common(kb)).isEmpty()) continue
                    val sa = span(ka)
                    val sb = span(kb)
                    if (sa.last < sb.first || sb.last < sa.first) {
                        union(ka.first(), kb.first())
                        merged = true
                        break@loop
                    }
                }
            }

            val groups = clusters()
            val commons = groups.mapValues { common(it.value) }
            val rawLength = HashMap<String, Int>()
            idx.forEach { i -> observations[i].groups!!.forEach { g -> rawLength.merge(last4(g), g.length, ::maxOf) } }
            val identity = commons.mapValues { (root, shared) ->
                val own = shared.filter { g -> commons.none { (other, s) -> other != root && g in s } }
                when {
                    // Numbers joined by their balance that share no group: nothing decides.
                    shared.isEmpty() -> null
                    shared.size == 1 -> shared.single()
                    own.size == 1 -> own.single()
                    else -> (own.ifEmpty { shared.toList() }).let { candidates ->
                        val shortest = candidates.minOf { rawLength[it] ?: 4 }
                        candidates.filter { (rawLength[it] ?: 4) == shortest }.singleOrNull()
                    }
                }
            }
            for (i in idx) {
                val tail = identity[find(keyOf.getValue(i))] ?: continue
                out[i] = out[i].copy(accountTail = tail)
            }
        }
        return out
    }

    /**
     * The majority decides. Within one bank, the account most messages name is the main
     * one, and any other is folded into it unless it is plainly a second account in use
     * beside it: a balance of its own - a line it tops that the main account never
     * appears on - over the same months the main account was in use.
     *
     * So a few odd messages (a refund repeating the branch, the other party's number on a
     * transfer, a reference) fold even when they happen to top a short stretch of
     * balances, and so does a number whose messages all come before or after the main
     * account's - the same account under an older numbering.
     */
    fun minorityFolds(accounts: List<Account>, observations: List<Observation>): Map<String, String> {
        val tops = lineTails(observations)
        val out = HashMap<String, String>()
        val byBank = accounts.filter { it.last4 != null && !it.archived }
            .groupBy { a -> a.senderIds.map { senderKey(it) }.minOrNull() ?: senderKey(a.bankName) }
        for ((_, group) in byBank) {
            if (group.size < 2) continue
            val senders = group.flatMap { it.senderIds }.mapTo(HashSet()) { senderKey(it) }
            val mine = observations.filter { senderKey(it.sender) in senders }
            fun quotes(a: Account) = mine.count { o -> o.accountNumberTail?.let { a.answersTo(it) } == true }
            val counts = group.associateWith { quotes(it) }
            val main = counts.maxByOrNull { it.value }?.takeIf { it.value > 0 } ?: continue
            val mainAccount = main.key
            val mainTimes = mine.filter { o -> o.accountNumberTail?.let { mainAccount.answersTo(it) } == true }
                .map { it.atMillis }
            val mainFrom = mainTimes.min()
            val mainUntil = mainTimes.max()
            val linesWithMain = mine.filter { o -> o.line != null && o.accountNumberTail?.let { mainAccount.answersTo(it) } == true }
                .mapTo(HashSet()) { it.line!! }
            for ((account, q) in counts) {
                if (account.id == mainAccount.id || q == 0 || q > main.value) continue
                // Its own balance: lines it tops that the main account is never quoted on,
                // with messages from while the main account was in use too.
                val own = mine.filter { o ->
                    o.line != null && o.line !in linesWithMain &&
                        o.accountNumberTail?.let { account.answersTo(it) } == true &&
                        tops[o.line]?.let { account.answersTo(it) } == true
                }
                // A line of one message is no balance of its own: a reference's message
                // whose balance continued nothing makes one. It takes two.
                val alongside = own.size >= 2 && own.any { it.atMillis in mainFrom..mainUntil }
                if (!alongside) out[account.id] = mainAccount.id
            }
        }
        return out
    }

    /**
     * The head folds of [foreignAccounts] alone. They need no "every message", only one
     * message showing the account's digits where a masked number starts, so every scan
     * runs them - an incremental one included.
     */
    fun headFolds(accounts: List<Account>, observations: List<Observation>): Map<String, String> {
        val out = HashMap<String, String>()
        for (account in accounts) {
            val senders = account.senderIds.mapTo(HashSet()) { senderKey(it) }
            val mine = observations.filter { senderKey(it.sender) in senders }
            headFoldOf(account, accounts, mine)?.let { out[account.id] = it }
        }
        return out
    }

    /**
     * Its digits are where a masked number starts, not where it ends: "0210" from
     * "00210 ###### 001". That is the branch, so the account is whichever the number's end
     * names - even one the user has named since, because it never was an account. Nothing
     * may quote it as an end of its own.
     */
    private fun headFoldOf(account: Account, accounts: List<Account>, mine: List<Observation>): String? {
        val tail = account.last4 ?: return null
        if (mine.any { it.accountNumberTail == tail }) return null
        return mine.firstNotNullOfOrNull { o ->
            o.accountNumberTail?.takeIf { it != tail && o.namesGroup(tail) }
                ?.let { ownerOf(accounts, o.sender, it) }
                ?.takeIf { it != account.id }
        }
    }

    /**
     * Accounts known by digits no message ends with, though one of their aliases is: a
     * merge kept the wrong number on top - "Same account as…" picked the other way round
     * leaves the account that was made from where "00210 ###### 001" starts, with the real
     * "001" only an alias. Each comes back with the digits its bank does quote, the most
     * quoted where there are several; the old digits become an alias, so nothing routes
     * differently.
     */
    fun renumbered(accounts: List<Account>, observations: List<Observation>, full: Boolean = true): Map<String, String> {
        val out = HashMap<String, String>()
        for (account in accounts) {
            val tail = account.last4 ?: continue
            val senders = account.senderIds.mapTo(HashSet()) { senderKey(it) }
            val mine = observations.filter { senderKey(it.sender) in senders }
            val quoted = mine.mapNotNull { it.accountNumberTail }.groupingBy { it }.eachCount()
            if ((quoted[tail] ?: 0) > 0) continue
            // An alias quoted while its own number is not says something only of every
            // message: a few new ones may simply all be transfers quoting the other party.
            val alias = if (!full) null
            else account.aliases.filter { (quoted[it] ?: 0) > 0 }.maxByOrNull { quoted.getValue(it) }
            // Or the only account of its bank was made from where a masked number starts,
            // so there is no other account to fold into: it takes the number's end, where
            // no other account has it.
            val end = mine.filter { it.namesGroup(tail) }
                .mapNotNull { it.accountNumberTail }
                .groupingBy { it }.eachCount()
                .entries.sortedByDescending { it.value }
                .map { it.key }
                .firstOrNull { end -> accounts.none { it.id != account.id && it.answersTo(end) } }
            out[account.id] = alias ?: end ?: continue
        }
        return out
    }

    /**
     * The accounts these messages describe that [existing] does not cover yet - so an
     * account can appear on the day its bank first texts, rather than only on a first
     * run. That is the whole of "start fresh": the history begins empty and the banks
     * introduce themselves one at a time.
     *
     * The test for "already covered" is [routeTo]: if a message would land in an
     * account we have, it describes that account and nothing new. On top of that, a
     * sender we already know only earns another account when the bank quoted a number
     * for it - otherwise every message that happens to omit the account number would
     * mint a duplicate of a bank you already have.
     */
    fun proposeMissing(existing: List<Account>, observations: List<Observation>): List<Account> {
        if (observations.isEmpty()) return emptyList()
        if (existing.isEmpty()) return propose(observations)

        // A message on a balance line that already belongs to an account describes that
        // account, whatever digits it quotes: that is the reference or the other party's
        // number in a message about money that moved in yours.
        val placedLines = lineAccounts(existing, observations).keys
        val unplaced = observations.filter {
            it.accountId == null &&
                (it.line == null || it.line !in placedLines) &&
                routeTo(existing, it.sender, it.accountTail, it.tailIsCard) == null
        }
        if (unplaced.isEmpty()) return emptyList()

        val knownSenders = existing.flatMap { it.senderIds }.mapTo(HashSet()) { senderKey(it) }
        val existingIds = existing.mapTo(HashSet()) { it.id }
        // At a bank we already know, a number quoted once is not an account yet. It is as
        // likely a reference as a new account, and a new account quotes its number again
        // soon enough; until then its message waits unassigned rather than founding one.
        val quoted = observations.mapNotNull { o ->
            o.accountNumberTail?.let { senderKey(o.sender) to it }
        }.groupingBy { it }.eachCount()
        return propose(unplaced, colorOffset = existing.size).filter { candidate ->
            val known = candidate.senderIds.filter { senderKey(it) in knownSenders }
            candidate.id !in existingIds &&
                (known.isEmpty() ||
                    candidate.last4 != null &&
                    known.any { (quoted[senderKey(it) to candidate.last4] ?: 0) >= 2 })
        }
    }

    /**
     * Whether this sender's messages describe an account at all. Being wrong here is
     * expensive in both directions, so it takes either a recognisable bank name or the
     * bank-like habit of quoting a balance; a user whose bank does neither can still
     * add the account by hand.
     */
    private fun holdsAnAccount(sender: String, group: List<Observation>): Boolean =
        Banks.looksLikeBank(sender) || group.any { it.balanceMinor != null }

    private fun accountFor(
        sender: String,
        tail: String?,
        group: List<Observation>,
        indexHint: Int,
    ): Account {
        val currency = group.groupingBy { it.currency }.eachCount()
            .maxByOrNull { it.value }?.key ?: "OMR"
        val quoted = group.filter { it.balanceMinor != null && it.currency == currency }
            .maxByOrNull { it.atMillis }

        // A quoted balance already includes its own message's amount, so the opening
        // moment starts just after it and only later messages move the number.
        val openingBalance = quoted?.balanceMinor ?: 0L
        val openingAt = quoted?.let { it.atMillis + 1 }
            ?: (group.minOfOrNull { it.atMillis } ?: System.currentTimeMillis())

        return Account(
            id = Account.ID_PREFIX + Integer.toHexString((sender.lowercase() + "|" + tail).hashCode()),
            // No nickname: the account names itself from the bank and the digits the
            // bank quotes, and keeps following them if either is corrected later.
            name = "",
            bankName = Banks.displayName(sender),
            last4 = tail,
            currency = currency,
            openingBalanceMinor = openingBalance,
            openingAtMillis = openingAt,
            senderIds = setOf(sender),
            color = Categories.PALETTE[indexHint % Categories.PALETTE.size],
            needsBalance = quoted == null,
        )
    }

    /**
     * Which account a message belongs to, strongest signal first: the tail the bank
     * quoted, then the sender's only account, then - for a message that named no
     * account at all - the sender's one untailed account, which [propose] creates for
     * exactly these messages.
     *
     * A sender with several tailed accounts and no untailed one stays deliberately
     * unrouted: guessing would put the money in the wrong balance, and an unassigned
     * row is one tap away from being placed by hand.
     */
    /**
     * Whether this sender is one of the user's banks at all. A telecom, a broadcaster or
     * a shop can text about money - a bill, a prize draw, a package price - but it can
     * never move money in an account, so nothing it says belongs in a spending total.
     */
    fun isKnownSender(accounts: List<Account>, sender: String): Boolean {
        val s = senderKey(sender)
        if (s.isEmpty()) return false
        return accounts.any { account ->
            account.senderIds.any { senderKey(it) == s } ||
                account.bankName.trim().lowercase().let { it.isNotEmpty() && it == s }
        }
    }

    fun routeTo(
        accounts: List<Account>,
        sender: String,
        tail: String?,
        tailIsCard: Boolean = false,
    ): String? {
        if (accounts.isEmpty()) return null
        val s = senderKey(sender)
        fun ownsSender(a: Account) = a.senderIds.any { senderKey(it) == s }

        if (tail != null) {
            accounts.firstOrNull { it.answersTo(tail) && ownsSender(it) }?.let { return it.id }
            accounts.firstOrNull { it.answersTo(tail) }?.let { return it.id }
        }
        val bySender = accounts.filter { ownsSender(it) }
        // The bank named an account number and none of ours carries it. Dropping the
        // money into "the sender's only account" would put it in the wrong balance and
        // hide an account you actually have, so only an account whose number we never
        // learned may take it. A card's digits carry no such claim: the card belongs to
        // some account of that bank, so the old best-effort routing still applies.
        if (tail != null && !tailIsCard && bySender.any { it.last4 != null }) {
            return bySender.singleOrNull { it.last4 == null }?.id
        }
        if (bySender.size == 1) return bySender[0].id
        val untailed = bySender.filter { it.last4 == null }
        return if (untailed.size == 1) untailed[0].id else null
    }

    /**
     * Live balance of [account]: what it opened with, plus everything that touched it
     * from that moment on. Records before the opening moment are already baked into the
     * opening figure and must not be counted twice.
     */
    fun balanceOf(account: Account, txns: List<Txn>): Long {
        var balance = account.openingBalanceMinor
        for (t in txns) {
            if (t.atMillis < account.openingAtMillis) continue
            if (t.currency != account.currency) continue
            balance += t.signedFor(account.id)
        }
        return balance
    }
}
