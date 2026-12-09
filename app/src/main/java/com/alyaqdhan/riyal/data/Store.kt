package com.alyaqdhan.riyal.data

import android.content.Context
import com.alyaqdhan.riyal.core.Money
import com.alyaqdhan.riyal.core.Verbose
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import com.alyaqdhan.riyal.R

/**
 * On-device persistence: one JSON file in app-private storage, written atomically.
 * Scanned transactions are rebuilt from the inbox on every scan; what must survive a
 * rescan is the user's word - category overrides, account assignments, transfer
 * decisions, custom rules, manual entries and dismissed/resolved review items - and it does.
 *
 * Transfers are *derived*, never baked in: the file stores the raw two-legged scan
 * output plus a yes/no per proposal, and [txns] is recomputed from both. That is what
 * makes "actually, that wasn't a transfer" a one-tap undo rather than a rescan.
 */
class Store(
    context: Context,
    autoConfirmTransfers: Boolean = true,
    /** The file it keeps; a repair reads into a copy of its own before anything is replaced. */
    private val fileName: String = "riyal_store.json",
) {

    /**
     * Whether a freshly matched pair counts as a transfer straight away instead of
     * waiting in Review. Mirrors the Settings switch; a pair the user answered by hand
     * is never touched by it, in either direction.
     */
    private var autoConfirm: Boolean = autoConfirmTransfers

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val file: File by lazy { File(appContext.filesDir, fileName) }

    /** How many times the file has been written: a repair checks nothing changed under it. */
    @Volatile
    var writes = 0L
        private set

    /** What the scan produced plus manual entries, before transfer pairs are collapsed. */
    private var rawTxns: List<Txn> = emptyList()

    private val _txns = MutableStateFlow<List<Txn>>(emptyList())
    val txns: StateFlow<List<Txn>> = _txns

    private val _reviews = MutableStateFlow<List<ReviewItem>>(emptyList())
    val reviews: StateFlow<List<ReviewItem>> = _reviews

    private val _rules = MutableStateFlow<List<UserRule>>(emptyList())
    val rules: StateFlow<List<UserRule>> = _rules

    /**
     * Counterparties the user marked "ask me every time", keyed exactly like a rule.
     *
     * A rule assumes a name means a category, which is true of a shop and false of a
     * person: money from the same relative is a gift one month, a repayment the next,
     * a share of a bill after that. A rule keyed on their name would file every future
     * message into whichever answer happened to be given first, silently. These names
     * are the ones for which no rule may exist - [addRule] refuses them outright, so
     * the promise holds however the rule was going to be written.
     */
    private val _askEachTime = MutableStateFlow<Set<String>>(emptySet())
    val askEachTime: StateFlow<Set<String>> = _askEachTime

    /** Places the user merged into one, each under the name they gave it. */
    private val _placeGroups = MutableStateFlow<List<PlaceGroup>>(emptyList())
    val placeGroups: StateFlow<List<PlaceGroup>> = _placeGroups

    private val _senders = MutableStateFlow<Set<String>>(emptySet())
    val senders: StateFlow<Set<String>> = _senders

    /** Message kinds the user dismissed; similar future messages are auto-dismissed. */
    private val _muted = MutableStateFlow<List<MutedTemplate>>(emptyList())
    val muted: StateFlow<List<MutedTemplate>> = _muted

    /** Message kinds the user recorded from Review; similar ones always reach Review. */
    private val _needed = MutableStateFlow<Set<String>>(emptySet())
    val needed: StateFlow<Set<String>> = _needed

    /** User-created categories, merged into the [Categories] registry on every change. */
    private val _categories = MutableStateFlow<List<Category>>(emptyList())
    val categories: StateFlow<List<Category>> = _categories

    private val _accounts = MutableStateFlow<List<Account>>(emptyList())
    val accounts: StateFlow<List<Account>> = _accounts

    private val _budgets = MutableStateFlow<List<BudgetPlan>>(emptyList())
    val budgets: StateFlow<List<BudgetPlan>> = _budgets

    /** Amounts saved towards, in the order they were set. */
    private val _goals = MutableStateFlow<List<Goal>>(emptyList())
    val goals: StateFlow<List<Goal>> = _goals

    /** Candidate transfers, in every state; the UI shows the pending ones. */
    private val _transfers = MutableStateFlow<List<TransferProposal>>(emptyList())
    val transfers: StateFlow<List<TransferProposal>> = _transfers

    private val _lastSummary = MutableStateFlow<ScanSummary?>(null)
    val lastSummary: StateFlow<ScanSummary?> = _lastSummary

    /**
     * What the user taught about kinds of message, keyed by [Skeleton]: "messages written
     * like this are money out". The strongest thing a scan knows; it overrides the words.
     */
    private val _labels = MutableStateFlow<Map<String, TemplateLabel>>(emptyMap())
    val labels: StateFlow<Map<String, TemplateLabel>> = _labels

    /** What the last scans learned about every kind of message they read. */
    private val _templates = MutableStateFlow<List<TemplateStat>>(emptyList())
    val templates: StateFlow<List<TemplateStat>> = _templates

    /** Where kinds of message keep their facts, by template ([TemplateFields]). */
    private val _fields = MutableStateFlow<Map<String, TemplateFields>>(emptyMap())
    val fields: StateFlow<Map<String, TemplateFields>> = _fields

    /** What the senders the gate leaves out have shown of holding money ([MoneySenders]). */
    private val _senderEvidence = MutableStateFlow<List<SenderEvidence>>(emptyList())
    val senderEvidence: StateFlow<List<SenderEvidence>> = _senderEvidence

    /** txnId → categoryId chosen by the user; reapplied after every rescan. */
    private val overrides = HashMap<String, String>()

    /** txnId → accountId chosen by the user, for messages the scanner couldn't route. */
    private val accountOverrides = HashMap<String, String>()

    /** proposalId → accepted | rejected. The user is never asked the same pair twice. */
    private val transferDecisions = HashMap<String, String>()

    /**
     * txnId → the two ends of a transfer the user declared by hand (when only one bank
     * texted, so there was no second leg to pair with). Re-applied on every rescan, or
     * the record would silently revert to being counted as spending.
     */
    private val manualTransfers = HashMap<String, Pair<String?, String?>>()

    /**
     * Txn ids the user removed as "not a real transaction". Since scanned txns are
     * rebuilt from the inbox each scan and the id is a stable hash of the message,
     * these must be filtered out on every rescan or the message would just come back.
     */
    private val ignored = HashSet<String>()

    /**
     * Txn ids the user archived: out of the lists and counted in nothing, not a total, a
     * budget or a balance ([countedTxns]). Unlike [ignored] the record is kept, so
     * archiving is the safe half of a swipe and deleting is the deliberate one.
     */
    private val archived = HashSet<String>()

    private val _archivedIds = MutableStateFlow<Set<String>>(emptySet())
    val archivedIds: StateFlow<Set<String>> = _archivedIds

    /** Records removed and accounts deleted, kept to be brought back (Settings › Deleted). */
    private val _bin = MutableStateFlow<List<BinRecord>>(emptyList())
    val bin: StateFlow<List<BinRecord>> = _bin
    private val _binAccounts = MutableStateFlow<List<BinAccount>>(emptyList())
    val binAccounts: StateFlow<List<BinAccount>> = _binAccounts

    /** Payments the bank took back, as the scans found them ([Reversals]). */
    private val _reversals = MutableStateFlow<List<Reversal>>(emptyList())

    /**
     * Payment id to the reversal that took it back. Counted in nothing, as an archived
     * record is, but shown where it was, marked.
     */
    private val _reversed = MutableStateFlow<Map<String, Reversal>>(emptyMap())
    val reversed: StateFlow<Map<String, Reversal>> = _reversed

    /**
     * The records that count: all of them but the archived. Every figure on every screen
     * reads this; [txns] is for what has to see an archived record, which is the archive's
     * own list, a scan, the export and a backup.
     */
    val countedTxns: StateFlow<List<Txn>> =
        combine(_txns, _archivedIds, _reversed) { txns, archived, reversed ->
            Stats.counted(
                txns,
                if (reversed.isEmpty()) archived
                else archived + reversed.keys + reversed.values.mapNotNull { it.recordId },
            )
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Live balance per account id, the one place every screen reads a balance from. */
    val balances: StateFlow<Map<String, Long>> =
        combine(_accounts, countedTxns) { accounts, txns ->
            accounts.associate { it.id to AccountDiscovery.balanceOf(it, txns) }
        }.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /**
     * Txn ids the user left under Other for now rather than answering. Not an answer -
     * the record keeps the category it fell back to and its "auto" source - so the only
     * thing this changes is that the backlog stops offering it. Cleared by the next
     * scan, which is the promise the screen makes when it asks.
     */
    private val deferred = HashSet<String>()

    private val _deferredIds = MutableStateFlow<Set<String>>(emptySet())
    val deferredIds: StateFlow<Set<String>> = _deferredIds

    /**
     * Completes once the saved file has been read.
     *
     * Loading is asynchronous, and a scan starts the moment the app opens, so the two
     * used to race: the scanner read [accounts], [rules] and [muted] while they were
     * still empty and behaved as if this were a first run. It re-proposed every account
     * on every launch and wrote the whole store back each time - 2.3 seconds of a 2.6
     * second scan on a large inbox, spent rediscovering what it already knew.
     *
     * Writes were never at risk: they take the same mutex as the load, so they queue
     * behind it. It was only these reads, which take no lock at all.
     */
    private val loaded = CompletableDeferred<Unit>()

    suspend fun awaitLoaded() = loaded.await()

    init {
        scope.launch {
            mutex.withLock { loadLocked() }
            loaded.complete(Unit)
        }
    }

    // ─────────────────────────── scanning ───────────────────────────

    /**
     * Takes the result of one pass over the inbox.
     *
     * [examinedIds] is what makes an incremental pass safe: it names the messages this
     * pass actually read. Anything it read is replaced by what it found this time -
     * including being dropped, if it found nothing - and anything it never looked at is
     * left exactly as it was. Null means the pass read the whole range and so is the
     * truth about everything, which is also the only way a record belonging to a message
     * since deleted from the inbox goes away.
     */
    suspend fun applyScan(
        scanned: List<Txn>,
        proposals: List<TransferProposal>,
        newReviews: List<ReviewItem>,
        seenSenders: Set<String>,
        summary: ScanSummary,
        examinedIds: Set<String>? = null,
        templates: List<TemplateStat> = emptyList(),
        senderEvidence: List<SenderEvidence>? = null,
        learnedFields: Map<String, TemplateFields> = emptyMap(),
        reversals: List<Reversal> = emptyList(),
    ) = mutex.withLock {
        // A message answered by hand can become readable later: adopting a gate keyword
        // is exactly that, and so is a parser fix. The scan then produces a record for a
        // message that already has one, and one purchase is counted twice - which is the
        // one thing every total on every screen depends on not happening.
        //
        // The parsed record wins, because it knows the merchant and the account the hand
        // entry never did. It inherits the category the user chose, so being read
        // properly at last does not quietly undo their answer.
        val superseded = HashMap<String, Txn>()
        rawTxns.filter { it.manual }.forEach { m ->
            // Records made from a review carry "man-" in front of the message id; ones
            // typed from scratch have no message and match nothing here.
            val parsed = scanned.firstOrNull { it.id == m.id || "man-" + it.id == m.id }
            if (parsed != null) superseded[parsed.id] = m
        }
        superseded.forEach { (parsedId, manual) ->
            if (parsedId !in overrides) overrides[parsedId] = manual.categoryId
            Verbose.info(
                R.string.log_store_manual_kept,
                Money.format(manual.amountMinor, manual.currency),
                Categories.byId(manual.categoryId).name,
            )
        }
        val withOverrides = scanned.asSequence()
            .filter { it.id !in ignored }
            .map { applyUserEdits(it) }
            .toList()
        val before = rawTxns
        val beforeReviews = _reviews.value
        val beforeTransfers = _transfers.value
        val beforeSenders = _senders.value
        val manuals = rawTxns.filter { m ->
            m.manual && superseded.none { (_, s) -> s.id == m.id }
        }
        rawTxns = ScanMerge.records(rawTxns, withOverrides, examinedIds, manuals)
            .sortedByDescending { it.atMillis }

        // A proposal the user already answered keeps that answer; only genuinely new
        // pairs arrive as pending, so a rescan never re-asks a settled question.
        //
        // An incremental pass only nominated pairs among the messages it read, so pairs
        // it never looked at have to be carried over. A pair with even one leg in this
        // pass was re-decided by it, and the overlap window is wider than the matcher's
        // own, so both legs of anything matchable are always read together.
        val keptProposals = ScanMerge.keepUnexamined(_transfers.value, examinedIds) {
            // Either leg being in this pass means the pair was re-decided by it, and the
            // overlap window is wider than the matcher's own, so both legs of anything
            // matchable are always read together.
            if (examinedIds != null && it.outTxnId in examinedIds) it.outTxnId else it.inTxnId
        }
        _transfers.value = (proposals + keptProposals).distinctBy { it.id }.map { p ->
            transferDecisions[p.id]?.let { p.copy(state = it) } ?: p
        }.sortedByDescending { it.atMillis }
        applyAutoConfirmLocked()
        recomputeTxnsLocked()

        val previous = _reviews.value.associateBy { it.id }
        val keptReviews = ScanMerge.keepUnexamined(_reviews.value, examinedIds) { it.id }
        // Two byte-identical messages hash to one id, and a list rendered by id must
        // not contain it twice - that crashes the Review page rather than degrading.
        _reviews.value = (newReviews + keptReviews).distinctBy { it.id }.map { r ->
            val old = previous[r.id]
            if (old != null && old.state != ReviewItem.STATE_PENDING) r.copy(state = old.state) else r
        }.sortedByDescending { it.atMillis }

        _senders.value = _senders.value + seenSenders
        _lastSummary.value = summary
        val beforeTemplates = _templates.value
        // A full pass knows every template there is; a short one only the ones it met,
        // which are refreshed without forgetting the rest.
        _templates.value = if (examinedIds == null) {
            templates
        } else {
            val fresh = templates.associateBy { it.key }
            val kept = _templates.value.map { old ->
                fresh[old.key]?.let { TemplateInference.merge(old, it) } ?: old
            }
            kept + templates.filter { t -> kept.none { it.key == t.key } }
        }
        // The counts move with every message a telecom sends, which is not worth writing
        // the file for: only a sender coming to look like money, or no longer, is. Until
        // then the counts ride along with the next write.
        fun offered() = _senderEvidence.value.filter { it.looksLikeMoney }.mapTo(HashSet()) { it.sender.lowercase() }
        val offeredBefore = offered()
        if (senderEvidence != null) _senderEvidence.value = senderEvidence
        val offeredChanged = offered() != offeredBefore
        // What the balances placed, over what they placed before, never over what the
        // user showed.
        // Reversals the pass read replace their earlier selves; the rest are kept, as Review's are.
        val beforeReversals = _reversals.value
        _reversals.value = (reversals + ScanMerge.keepUnexamined(_reversals.value, examinedIds) { it.id })
            .distinctBy { it.id }
        if (_reversals.value != beforeReversals) recomputeTxnsLocked()
        val beforeFields = _fields.value
        if (learnedFields.isNotEmpty()) {
            _fields.value = _fields.value + learnedFields.filterKeys { _fields.value[it]?.taught != true }
        }
        // "You'll be asked about these again next time" was the deal. This is next time.
        if (deferred.isNotEmpty()) {
            Verbose.info(
                R.string.log_store_deferred_back,
                Verbose.count(R.plurals.count_records, deferred.size),
            )
            deferred.clear()
            _deferredIds.value = emptySet()
        }
        // The common case for an incremental scan is that nothing arrived, and writing
        // the whole file to say so cost more than everything else in the scan put
        // together. The summary is the one thing that always changes, and it is kept in
        // memory until something real is written with it; the time of the last scan
        // lives in preferences either way, so the card above Settings stays right.
        val changed = rawTxns != before ||
            _reviews.value != beforeReviews ||
            _transfers.value != beforeTransfers ||
            _senders.value != beforeSenders ||
            _templates.value != beforeTemplates ||
            _fields.value != beforeFields ||
            _reversals.value != beforeReversals ||
            offeredChanged
        if (changed) {
            persistLocked()
        } else {
            Verbose.info(R.string.log_store_nothing_changed)
        }
    }

    private fun applyUserEdits(t: Txn): Txn {
        var out = t
        overrides[t.id]?.let { out = out.copy(categoryId = it, categorySource = "user") }
        accountOverrides[t.id]?.let { acc ->
            out = if (out.type == TxnType.INCOME) {
                out.copy(toAccountId = acc)
            } else {
                out.copy(fromAccountId = acc)
            }
        }
        return out
    }

    /** Applies a hand-declared transfer mark to one record. */
    private fun asMarkedTransfer(t: Txn, ends: Pair<String?, String?>): Txn = t.copy(
        type = TxnType.TRANSFER,
        fromAccountId = ends.first,
        toAccountId = ends.second,
        categoryId = Categories.TRANSFER_ID,
        categorySource = "user",
        // One leg, not two: enough to mark it as derived from a real record, which is
        // what tells the UI this transfer can be split back apart.
        legIds = listOf(t.id),
    )

    /**
     * Rebuilds [txns] from the raw scan output by collapsing every accepted transfer
     * pair into one record. Called after anything that could change either input.
     */
    private fun recomputeTxnsLocked() {
        val accepted = _transfers.value.filter { it.state == TransferProposal.STATE_ACCEPTED }
        val byId = rawTxns.associateBy { it.id }
        val consumed = HashSet<String>()
        val merged = ArrayList<Txn>()
        for (p in accepted) {
            val out = byId[p.outTxnId] ?: continue
            val income = byId[p.inTxnId] ?: continue
            if (out.id in consumed || income.id in consumed) continue
            consumed += out.id
            consumed += income.id
            merged += TransferMatcher.merge(p, out, income)
        }
        _txns.value = (
            rawTxns
                .filter { it.id !in consumed }
                .map { t -> manualTransfers[t.id]?.let { asMarkedTransfer(t, it) } ?: t } + merged
            ).sortedByDescending { it.atMillis }
        // After the merges: a payment that became half of a transfer is not one to take back.
        // Taken back by a message of its own first, then by money written as coming back.
        val byMessage = Reversals.pair(_txns.value, _reversals.value)
        _reversed.value = byMessage + Reversals.returned(_txns.value, byMessage.keys)
    }

    // ─────────────────────────── learning ───────────────────────────

    /**
     * Teaches what a kind of message means, and with [accountId] which account its money
     * moved in. The next scan re-reads with it.
     */
    /** The user showed where messages of [key]'s kind keep their facts. */
    suspend fun setFields(key: String, fields: TemplateFields) = mutex.withLock {
        _fields.value = _fields.value + (key to fields)
        persistLocked()
    }

    /** What the user showed about a kind of message, taken back. */
    suspend fun clearFields(key: String) = mutex.withLock {
        if (key !in _fields.value) return@withLock
        _fields.value = _fields.value - key
        persistLocked()
    }

    suspend fun setLabel(key: String, kind: MessageKind, accountId: String? = null) = mutex.withLock {
        _labels.value = _labels.value + (key to TemplateLabel(kind, System.currentTimeMillis(), accountId))
        persistLocked()
    }

    suspend fun clearLabel(key: String) = mutex.withLock {
        if (key !in _labels.value) return@withLock
        _labels.value = _labels.value - key
        persistLocked()
    }

    // ─────────────────────────── transfers ───────────────────────────

    /** Confirms a pair really was one movement between the user's own accounts. */
    suspend fun acceptTransfer(proposal: TransferProposal) = mutex.withLock {
        transferDecisions[proposal.id] = TransferProposal.STATE_ACCEPTED
        setTransferStateLocked(proposal.id, TransferProposal.STATE_ACCEPTED)
        recomputeTxnsLocked()
        persistLocked()
    }

    /** Keeps both legs as a real expense and a real income, and stops asking. */
    suspend fun rejectTransfer(proposal: TransferProposal) = mutex.withLock {
        transferDecisions[proposal.id] = TransferProposal.STATE_REJECTED
        setTransferStateLocked(proposal.id, TransferProposal.STATE_REJECTED)
        recomputeTxnsLocked()
        persistLocked()
    }

    /** Undoes an earlier answer, putting the pair back in the queue. */
    suspend fun reopenTransfer(proposalId: String) = mutex.withLock {
        // Pending is recorded as a decision of its own: the user asked to be asked, and
        // auto-confirm must not quietly answer for them on the next scan.
        transferDecisions[proposalId] = TransferProposal.STATE_PENDING
        setTransferStateLocked(proposalId, TransferProposal.STATE_PENDING)
        recomputeTxnsLocked()
        persistLocked()
    }

    /**
     * Undoes a transfer from a transaction row, whichever way it became one: a
     * confirmed pair goes back to two records, a hand-declared one goes back to the
     * expense or income the scanner originally read.
     */
    suspend fun splitTransfer(txn: Txn) = mutex.withLock {
        if (txn.legIds.size == 2) {
            val id = TransferProposal.idFor(txn.legIds[0], txn.legIds[1])
            transferDecisions[id] = TransferProposal.STATE_REJECTED
            setTransferStateLocked(id, TransferProposal.STATE_REJECTED)
        }
        // A mark is an overlay, so dropping it restores the record the scanner read.
        txn.legIds.forEach { manualTransfers.remove(it) }
        manualTransfers.remove(txn.id)
        recomputeTxnsLocked()
        persistLocked()
    }

    /**
     * Records a transfer the user declared by hand, e.g. when only one of the two banks
     * texted. The chosen expense row becomes the single transfer record.
     */
    suspend fun markAsTransfer(txn: Txn, fromAccountId: String?, toAccountId: String?) = mutex.withLock {
        manualTransfers[txn.id] = fromAccountId to toAccountId
        recomputeTxnsLocked()
        persistLocked()
    }

    /**
     * Turns auto-confirm on or off. Only pairs the user never answered move: switching
     * it on confirms the ones still waiting, switching it off puts them back in the
     * queue, and a hand-made yes or no survives both.
     */
    suspend fun setAutoConfirmTransfers(enabled: Boolean) = mutex.withLock {
        if (autoConfirm == enabled) return@withLock
        autoConfirm = enabled
        applyAutoConfirmLocked()
        recomputeTxnsLocked()
        persistLocked()
    }

    /**
     * Applies the auto-confirm setting to every proposal the user has not answered.
     * Kept separate from the decision map so that "the app decided this" and "you
     * decided this" never get confused: only the former is reversible by the switch.
     */
    private fun applyAutoConfirmLocked() {
        var changed = 0
        _transfers.value = _transfers.value.map { p ->
            if (p.id in transferDecisions) return@map p
            when {
                autoConfirm && p.state == TransferProposal.STATE_PENDING -> {
                    changed++
                    p.copy(state = TransferProposal.STATE_ACCEPTED)
                }
                !autoConfirm && p.state == TransferProposal.STATE_ACCEPTED -> {
                    changed++
                    p.copy(state = TransferProposal.STATE_PENDING)
                }
                else -> p
            }
        }
        if (changed > 0) {
            if (autoConfirm) {
                Verbose.info(
                    R.string.log_store_auto_confirmed,
                    Verbose.count(R.plurals.count_matching_pairs, changed),
                )
            } else {
                Verbose.info(
                    R.string.log_store_auto_unconfirmed,
                    Verbose.count(R.plurals.count_confirmed_transfers, changed),
                )
            }
        }
    }

    private fun setTransferStateLocked(proposalId: String, state: String) {
        _transfers.value = _transfers.value.map {
            if (it.id == proposalId) it.copy(state = state) else it
        }
    }

    // ─────────────────────────── accounts ───────────────────────────

    /**
     * Replaces the account list wholesale, used by first-run confirmation. Ids are made
     * unique on the way in, as reviews and transfer proposals already are: the accounts
     * screen keys its rows by id, and a repeated key takes the screen down rather than
     * merely drawing something odd.
     */
    suspend fun replaceAccounts(list: List<Account>) = mutex.withLock {
        _accounts.value = list.distinctBy { it.id }
        recomputeTxnsLocked()
        persistLocked()
    }

    suspend fun addAccount(account: Account): String = mutex.withLock {
        val taken = _accounts.value.mapTo(HashSet()) { it.id }
        var id = account.id.ifBlank { Account.ID_PREFIX + UUID.randomUUID().toString().take(8) }
        while (id in taken) id = Account.ID_PREFIX + UUID.randomUUID().toString().take(8)
        _accounts.value = _accounts.value + account.copy(id = id)
        persistLocked()
        id
    }

    suspend fun updateAccount(account: Account) = mutex.withLock {
        _accounts.value = _accounts.value.map { if (it.id == account.id) account else it }
        persistLocked()
    }

    /**
     * Deletes an account. Records that pointed at it are detached rather than removed:
     * the money still moved, we just no longer know which account it moved through.
     */
    suspend fun deleteAccount(id: String) = mutex.withLock {
        // Kept to be brought back, with the records that pointed at it.
        _accounts.value.firstOrNull { it.id == id }?.let { gone ->
            val links = rawTxns.mapNotNull { t ->
                when (id) {
                    t.fromAccountId -> t.id to true
                    t.toAccountId -> t.id to false
                    else -> null
                }
            }
            _binAccounts.value = listOf(BinAccount(gone, System.currentTimeMillis(), links)) +
                _binAccounts.value.filter { it.account.id != id }
        }
        _accounts.value = _accounts.value.filter { it.id != id }
        rawTxns = rawTxns.map {
            when (id) {
                it.fromAccountId -> it.copy(fromAccountId = null)
                it.toAccountId -> it.copy(toAccountId = null)
                else -> it
            }
        }
        for ((k, v) in accountOverrides.toMap()) if (v == id) accountOverrides.remove(k)
        // A kind of message taught to go to it goes nowhere in particular again.
        _labels.value = _labels.value.mapValues { (_, l) -> if (l.accountId == id) l.copy(accountId = null) else l }
        recomputeTxnsLocked()
        persistLocked()
    }

    /**
     * Folds one account into another: they were the same account all along. Its records
     * move across, and its digits stay with the survivor as an alias, so a message
     * quoting them is routed there from now on instead of founding the account again.
     */
    suspend fun mergeAccount(fromId: String, intoId: String) = mutex.withLock {
        if (mergeAccountLocked(fromId, intoId)) {
            recomputeTxnsLocked()
            persistLocked()
        }
    }

    /** [mergeAccount] under the lock, leaving the recompute and the write to the caller. */
    private fun mergeAccountLocked(fromId: String, intoId: String): Boolean {
        if (fromId == intoId) return false
        val from = _accounts.value.firstOrNull { it.id == fromId } ?: return false
        val into = _accounts.value.firstOrNull { it.id == intoId } ?: return false
        val digits = (from.aliases + listOfNotNull(from.last4)) - listOfNotNull(into.last4).toSet()
        // The balance starts from whichever of the two was quoted last. That figure
        // already counts everything before it; keeping the other's older or missing one
        // added every record since on top, and the merged balance came out as their sum.
        val opening = listOf(into, from).filter { !it.needsBalance }.maxByOrNull { it.openingAtMillis } ?: into
        val merged = into.copy(
            aliases = into.aliases + digits,
            senderIds = into.senderIds + from.senderIds,
            openingBalanceMinor = opening.openingBalanceMinor,
            openingAtMillis = opening.openingAtMillis,
            needsBalance = opening.needsBalance,
        )
        _accounts.value = _accounts.value.mapNotNull {
            when (it.id) {
                fromId -> null
                intoId -> merged
                else -> it
            }
        }
        rawTxns = rawTxns.map {
            it.copy(
                fromAccountId = if (it.fromAccountId == fromId) intoId else it.fromAccountId,
                toAccountId = if (it.toAccountId == fromId) intoId else it.toAccountId,
            )
        }
        for ((k, v) in accountOverrides.toMap()) if (v == fromId) accountOverrides[k] = intoId
        _labels.value = _labels.value.mapValues { (_, l) -> if (l.accountId == fromId) l.copy(accountId = intoId) else l }
        return true
    }

    /** [last4] becomes the account's number; the number it had becomes an alias. */
    suspend fun renumberAccount(id: String, last4: String) = mutex.withLock {
        _accounts.value = _accounts.value.map {
            if (it.id != id || it.last4 == last4) it
            else it.copy(last4 = last4, aliases = it.aliases - last4 + listOfNotNull(it.last4))
        }
        recomputeTxnsLocked()
        persistLocked()
    }

    /** Routes one record to an account by hand, and remembers it across rescans. */
    suspend fun setTxnAccount(txnId: String, accountId: String) = mutex.withLock {
        accountOverrides[txnId] = accountId
        rawTxns = rawTxns.map { if (it.id == txnId) applyUserEdits(it) else it }
        recomputeTxnsLocked()
        persistLocked()
    }

    // ─────────────────────────── budgets ───────────────────────────

    suspend fun addBudget(plan: BudgetPlan): String = mutex.withLock {
        val id = plan.id.ifBlank { BudgetPlan.ID_PREFIX + UUID.randomUUID().toString().take(8) }
        _budgets.value = (_budgets.value + plan.copy(id = id)).sortedByDescending { it.startMillis }
        persistLocked()
        id
    }

    suspend fun updateBudget(plan: BudgetPlan) = mutex.withLock {
        _budgets.value = _budgets.value
            .map { if (it.id == plan.id) plan else it }
            .sortedByDescending { it.startMillis }
        persistLocked()
    }

    suspend fun deleteBudget(id: String) = mutex.withLock {
        _budgets.value = _budgets.value.filter { it.id != id }
        persistLocked()
    }

    // ─────────────────────────── goals ───────────────────────────

    /** Saves [goal] in place of the one with its id, or after the others when it is new. */
    suspend fun saveGoal(goal: Goal) = mutex.withLock {
        val goals = _goals.value
        _goals.value = if (goals.any { it.id == goal.id }) goals.map { if (it.id == goal.id) goal else it } else goals + goal
        persistLocked()
    }

    suspend fun deleteGoal(id: String) = mutex.withLock {
        _goals.value = _goals.value.filter { it.id != id }
        persistLocked()
    }

    // ─────────────────────────── repair ───────────────────────────

    /**
     * The store as a repair starts it: everything the user decided, and nothing the inbox
     * was read into. A pass over everything builds the rest again with this version's
     * reading. Kept: records made by hand, accounts made by hand or that a taught kind of
     * message is routed to, what the user showed about where a kind keeps its facts, and
     * every answer, edit, list, budget and goal.
     */
    suspend fun repairSeed(): String = mutex.withLock {
        val root = jsonLocked()
        val routed = _labels.value.values.mapNotNullTo(HashSet()) { it.accountId }
        root.put("txns", JSONArray().apply { rawTxns.filter { it.manual }.forEach { put(txnToJson(it)) } })
        root.put("accounts", JSONArray().apply {
            _accounts.value.filter { it.senderIds.isEmpty() || it.id in routed }.forEach { put(accountToJson(it)) }
        })
        root.put("fields", JSONObject().apply {
            _fields.value.filterValues { it.taught }.forEach { (key, f) -> put(key, fieldsToJson(f)) }
        })
        for (key in listOf("transfers", "templates", "moneySenders", "reversals", "summary", "senders")) root.remove(key)
        root.toString()
    }

    /** The whole store as its file would hold it now. */
    suspend fun exportJson(): String = mutex.withLock { jsonLocked().toString() }

    /** Everything replaced by [json], a store's whole file: a repair's copy, once it is accepted. */
    suspend fun replaceWith(json: String) = mutex.withLock {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json)
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
        writes++
        clearLocked()
        loadLocked()
    }

    /** This store's file deleted: a repair's copy, once it has been compared. */
    fun deleteFile() {
        file.delete()
    }

    /**
     * After a repair's reading, what the user did to the accounts it found again: their
     * names, kinds and colours, a balance they gave one the bank never quotes, the digits
     * they merged into one (whose account, made again by this reading, is merged into it
     * again), and the ones they deleted. [old] is the accounts before the repair; one
     * found again has the same id, which is made from its sender and its number.
     */
    suspend fun adoptAccounts(old: List<Account>, deletedIds: Set<String>) = mutex.withLock {
        val before = old.associateBy { it.id }
        // Deleted, and found again only because its messages are still in the inbox.
        val unwanted = _accounts.value.filter { it.id in deletedIds && it.id !in before }.mapTo(HashSet()) { it.id }
        _accounts.value = _accounts.value.filter { it.id !in unwanted }.map { a ->
            val was = before[a.id] ?: return@map a
            val opening = if (a.needsBalance && !was.needsBalance) was else a
            a.copy(
                name = was.name,
                kind = was.kind,
                color = was.color,
                archived = was.archived,
                aliases = a.aliases + was.aliases - listOfNotNull(a.last4).toSet(),
                openingBalanceMinor = opening.openingBalanceMinor,
                openingAtMillis = opening.openingAtMillis,
                needsBalance = opening.needsBalance,
            )
        }
        for (was in old) {
            for (tail in was.aliases) {
                val into = _accounts.value.firstOrNull { it.id == was.id } ?: break
                val senders = into.senderIds.mapTo(HashSet()) { it.lowercase() }
                val other = _accounts.value.firstOrNull { a ->
                    a.id != into.id && a.last4 == tail && a.senderIds.any { it.lowercase() in senders }
                } ?: continue
                mergeAccountLocked(other.id, into.id)
            }
        }
        // Whatever pointed at an account that is gone points nowhere in particular.
        val ids = _accounts.value.mapTo(HashSet()) { it.id }
        rawTxns = rawTxns.map {
            it.copy(
                fromAccountId = it.fromAccountId?.takeIf { id -> id in ids },
                toAccountId = it.toAccountId?.takeIf { id -> id in ids },
            )
        }
        for ((k, v) in accountOverrides.toMap()) if (v !in ids) accountOverrides.remove(k)
        _labels.value = _labels.value.mapValues { (_, l) ->
            if (l.accountId != null && l.accountId !in ids) l.copy(accountId = null) else l
        }
        recomputeTxnsLocked()
        persistLocked()
    }

    // ─────────────────────────── user edits ───────────────────────────

    /**
     * Files a whole batch under one category in a single write. Used when a merchant is
     * filed at once: the rule saved alongside catches everything it matches, and this
     * makes sure the records the user was actually looking at are filed whether it did
     * or not - being asked again about a merchant you just answered for is the bug this
     * whole flow exists to remove.
     */
    suspend fun setCategories(txnIds: Collection<String>, categoryId: String): Int = mutex.withLock {
        val ids = txnIds.toHashSet()
        if (ids.isEmpty()) return@withLock 0
        var changed = 0
        for (id in ids) {
            if (overrides[id] != categoryId) changed++
            overrides[id] = categoryId
        }
        rawTxns = rawTxns.map {
            if (it.id in ids) it.copy(categoryId = categoryId, categorySource = "user") else it
        }
        recomputeTxnsLocked()
        persistLocked()
        changed
    }

    /**
     * Leaves records where they already are - under the category they fell back to -
     * and takes them out of the backlog until the next scan. Deliberately not
     * [setCategories] with Other: that would mark them answered by the user, and an
     * answer is never asked about again. Returns how many were newly set aside.
     */
    suspend fun deferCategory(txnIds: Collection<String>): Int = mutex.withLock {
        val added = txnIds.filter { deferred.add(it) }.size
        if (added == 0) return@withLock 0
        _deferredIds.value = deferred.toSet()
        persistLocked()
        added
    }

    suspend fun setCategory(txnId: String, categoryId: String) = mutex.withLock {
        overrides[txnId] = categoryId
        rawTxns = rawTxns.map {
            if (it.id == txnId) it.copy(categoryId = categoryId, categorySource = "user") else it
        }
        recomputeTxnsLocked()
        persistLocked()
    }

    /**
     * Removes a transaction the user says isn't a real one. A scanned transaction is
     * also remembered as ignored so future rescans keep dropping the same message; a
     * manual transaction is simply deleted (there's no inbox message to re-parse).
     */
    /** Puts a record out of the lists without pretending it never happened. */
    suspend fun archiveTxn(txn: Txn, archive: Boolean) = mutex.withLock {
        val ids = (txn.legIds + txn.id).toSet()
        if (archive) archived += ids else archived -= ids
        _archivedIds.value = archived.toSet()
        persistLocked()
    }

    suspend fun ignoreTxn(txn: Txn) = mutex.withLock {
        if (!txn.manual) {
            ignored.add(txn.id)
            overrides.remove(txn.id)
        }
        // A confirmed transfer stands for two messages; ignoring it must ignore both.
        txn.legIds.forEach { if (!txn.manual) ignored.add(it) }
        val gone = (txn.legIds + txn.id).toSet()
        // Kept to be brought back: the record as it was shown, and what it was made of.
        _bin.value = (
            listOf(BinRecord(txn, rawTxns.filter { it.id in gone }, System.currentTimeMillis())) +
                _bin.value.filter { it.shown.id != txn.id }
            ).take(BIN_SIZE)
        gone.forEach { manualTransfers.remove(it) }
        rawTxns = rawTxns.filter { it.id !in gone }
        recomputeTxnsLocked()
        persistLocked()
    }

    /** Adds/replaces a rule and re-categorizes auto-categorized transactions. Returns how many changed. */
    suspend fun addRule(rule: UserRule): Int = mutex.withLock {
        // A name the user asked to be asked about never gets a rule, whoever is asking
        // for one. Enforcing it here rather than in each screen is what makes the mark
        // a fact about the data instead of a habit of the UI.
        if (rule.pattern in _askEachTime.value) {
            Verbose.info(R.string.log_store_rule_not_saved, rule.pattern)
            Verbose.flush()
            return@withLock 0
        }
        // Replacing by pattern alone would let a rule for money in delete the one for
        // money out under the same name, since a counterparty can be both. One rule
        // per pattern per side of the ledger.
        val incoming = Categories.byId(rule.categoryId).income
        _rules.value = _rules.value.filterNot {
            it.pattern == rule.pattern && Categories.byId(it.categoryId).income == incoming
        } + rule
        val changed = recategorizeAutoLocked()
        recomputeTxnsLocked()
        persistLocked()
        changed
    }

    /**
     * Forgets a rule, and undoes what it did. Dropping the rule alone would leave every
     * record it had already mis-filed sitting under the wrong category with no rule left
     * to explain it, so the auto-filed ones are answered again without it. Records the
     * user filed by hand are untouched - their source is "user", not "auto".
     */
    suspend fun removeRule(pattern: String): Int = mutex.withLock {
        if (_rules.value.none { it.pattern == pattern }) return@withLock 0
        _rules.value = _rules.value.filter { it.pattern != pattern }
        val changed = recategorizeAutoLocked()
        recomputeTxnsLocked()
        persistLocked()
        changed
    }

    /**
     * Answers every auto-filed record again against the current rules. Returns how many
     * landed somewhere new.
     */
    private fun recategorizeAutoLocked(): Int {
        var changed = 0
        rawTxns = rawTxns.map { t ->
            if (t.categorySource == "auto" && t.type != TxnType.TRANSFER) {
                val direction = if (t.type == TxnType.INCOME) Direction.INCOME else Direction.EXPENSE
                val match = Categorizer.categorize(direction, t.merchant, t.body, _rules.value, t.sender)
                if (match.categoryId != t.categoryId) {
                    changed++
                    t.copy(categoryId = match.categoryId)
                } else t
            } else t
        }
        return changed
    }

    /**
     * Marks (or unmarks) a counterparty as one to ask about every time. Marking deletes
     * any rule already saved for that name and undoes its filings, because the moment
     * this gets used is the moment a rule turns out to have been a mistake. Returns how
     * many records the deleted rule had claimed.
     */
    /**
     * Makes the places with [keys] one, under [name]. A key is a place's own or a merged
     * place's id, whose names come along; a merged place keeps its id when it takes more
     * in, so a page open on it still finds it. No name is ever in two merged places.
     */
    suspend fun mergePlaces(keys: Set<String>, name: String) = mutex.withLock {
        val groups = _placeGroups.value
        val joining = groups.filter { it.id in keys }
        val members = keys.filterNot { it.startsWith(PlaceGroup.ID_PREFIX) }.toSet() +
            joining.flatMap { it.members }
        if (members.size < 2 || name.isBlank()) return@withLock
        val merged = PlaceGroup(
            id = joining.firstOrNull()?.id ?: (PlaceGroup.ID_PREFIX + UUID.randomUUID()),
            name = name.trim(),
            members = members,
        )
        _placeGroups.value = groups.filter { it !in joining }
            .map { it.copy(members = it.members - members) }
            .filter { it.members.size >= 2 } + merged
        persistLocked()
    }

    suspend fun renamePlace(id: String, name: String) = mutex.withLock {
        if (name.isBlank()) return@withLock
        _placeGroups.value = _placeGroups.value.map { if (it.id == id) it.copy(name = name.trim()) else it }
        persistLocked()
    }

    /** Takes [member] back out of a merged place; one left on its own is no merge at all. */
    suspend fun separatePlace(id: String, member: String) = mutex.withLock {
        _placeGroups.value = _placeGroups.value
            .map { if (it.id == id) it.copy(members = it.members - member) else it }
            .filter { it.members.size >= 2 }
        persistLocked()
    }

    suspend fun setAskEachTime(pattern: String, on: Boolean): Int = mutex.withLock {
        val key = UserRule.patternOf(pattern)
        if (key.isBlank()) return@withLock 0
        _askEachTime.value = if (on) _askEachTime.value + key else _askEachTime.value - key
        var undone = 0
        if (on && _rules.value.any { it.pattern == key }) {
            _rules.value = _rules.value.filter { it.pattern != key }
            undone = recategorizeAutoLocked()
            recomputeTxnsLocked()
        }
        persistLocked()
        undone
    }

    // ─────────────────────────── custom categories ───────────────────────────

    /** Creates a new user category and returns its generated id. */
    suspend fun addCategory(name: String, income: Boolean, color: Int, icon: String): String = mutex.withLock {
        val id = Categories.CUSTOM_ID_PREFIX + System.currentTimeMillis().toString(36)
        _categories.value = _categories.value + Category(id, name, income, color, custom = true, icon = icon)
        Categories.setCustom(_categories.value)
        persistLocked()
        id
    }

    suspend fun updateCategory(id: String, name: String, color: Int, icon: String) = mutex.withLock {
        _categories.value = _categories.value.map {
            if (it.id == id) it.copy(name = name, color = color, icon = icon) else it
        }
        Categories.setCustom(_categories.value)
        persistLocked()
    }

    /**
     * Deletes a user category. Any transactions, rules, budget lines and overrides still
     * pointing at it are re-homed to the default so nothing dangles at an unknown id.
     */
    suspend fun deleteCategory(id: String) = mutex.withLock {
        val removed = _categories.value.firstOrNull { it.id == id } ?: return@withLock
        _categories.value = _categories.value.filter { it.id != id }
        Categories.setCustom(_categories.value)
        val fallback = if (removed.income) Categories.DEFAULT_INCOME else Categories.DEFAULT_EXPENSE
        rawTxns = rawTxns.map { if (it.categoryId == id) it.copy(categoryId = fallback) else it }
        _rules.value = _rules.value.map { if (it.categoryId == id) it.copy(categoryId = fallback) else it }
        _budgets.value = _budgets.value.map { it.copy(lines = it.lines - id) }
        for ((k, v) in overrides.toMap()) if (v == id) overrides[k] = fallback
        recomputeTxnsLocked()
        persistLocked()
    }

    suspend fun addManual(txn: Txn) = mutex.withLock {
        rawTxns = (rawTxns + txn).sortedByDescending { it.atMillis }
        recomputeTxnsLocked()
        persistLocked()
    }

    // ─────────────────────────── review ───────────────────────────

    /**
     * Dismisses [item]. With [smart], similar pending items go with it and the message
     * kind is muted so future scans auto-dismiss it too. Returns how many other items
     * were dismissed alongside.
     */
    suspend fun dismissReview(item: ReviewItem, smart: Boolean): Int = mutex.withLock {
        val template = Skeleton.of(item.sender, item.body)
        var extra = 0
        _reviews.value = _reviews.value.map { r ->
            when {
                r.id == item.id -> r.copy(state = ReviewItem.STATE_DISMISSED)
                smart && r.state == ReviewItem.STATE_PENDING &&
                    Skeleton.of(r.sender, r.body) == template -> {
                    extra++
                    r.copy(state = ReviewItem.STATE_DISMISSED)
                }
                else -> r
            }
        }
        if (smart && _muted.value.none { it.template == template }) {
            _muted.value = _muted.value +
                MutedTemplate(template, item.sender, item.body, System.currentTimeMillis())
        }
        persistLocked()
        extra
    }

    /**
     * Brings a dismissed [item] back to pending. If its kind was muted, the mute is
     * lifted and every similarly dismissed item comes back too (the whole group was
     * hidden as one decision, it is restored as one). Returns how many others returned.
     */
    suspend fun restoreReview(item: ReviewItem): Int = mutex.withLock {
        val template = Skeleton.of(item.sender, item.body)
        val wasMuted = _muted.value.any { it.template == template }
        if (wasMuted) _muted.value = _muted.value.filter { it.template != template }
        var extra = 0
        _reviews.value = _reviews.value.map { r ->
            when {
                r.id == item.id -> r.copy(state = ReviewItem.STATE_PENDING)
                wasMuted && r.state == ReviewItem.STATE_DISMISSED &&
                    Skeleton.of(r.sender, r.body) == template -> {
                    extra++
                    r.copy(state = ReviewItem.STATE_PENDING)
                }
                else -> r
            }
        }
        persistLocked()
        extra
    }

    /**
     * Lifts a dismissal for good: the kind is no longer muted, and every message of it
     * that was set aside comes back to Review. Returns how many came back.
     */
    suspend fun unmute(template: String): Int = mutex.withLock {
        _muted.value = _muted.value.filter { it.template != template }
        var back = 0
        _reviews.value = _reviews.value.map { r ->
            if (r.state == ReviewItem.STATE_DISMISSED && Skeleton.of(r.sender, r.body) == template) {
                back++
                r.copy(state = ReviewItem.STATE_PENDING)
            } else {
                r
            }
        }
        persistLocked()
        back
    }

    suspend fun resolveReview(reviewId: String, txn: Txn, learn: Boolean = true) = mutex.withLock {
        val item = if (learn) _reviews.value.firstOrNull { it.id == reviewId } else null
        if (item != null) {
            // Recording it is the opposite signal of dismissing: this kind of message
            // matters, keep showing similar ones and drop any mute on them.
            val template = Skeleton.of(item.sender, item.body)
            _needed.value = _needed.value + template
            _muted.value = _muted.value.filter { it.template != template }
        }
        _reviews.value = _reviews.value.map {
            if (it.id == reviewId) it.copy(state = ReviewItem.STATE_RESOLVED) else it
        }
        rawTxns = (rawTxns + txn).sortedByDescending { it.atMillis }
        recomputeTxnsLocked()
        persistLocked()
    }

    /**
     * A removed record back: its message is read again from now on, and the record is
     * there at once rather than at the next scan that happens to reach its message.
     */
    suspend fun restoreRecord(entry: BinRecord) = mutex.withLock {
        val ids = (entry.raw.map { it.id } + entry.shown.id + entry.shown.legIds).toSet()
        ignored.removeAll(ids)
        val have = rawTxns.mapTo(HashSet()) { it.id }
        rawTxns = (rawTxns + entry.raw.filter { it.id !in have }).sortedByDescending { it.atMillis }
        _bin.value = _bin.value.filter { it.shown.id != entry.shown.id }
        recomputeTxnsLocked()
        persistLocked()
    }

    /** A deleted account back, and the records it had point at it again where they point nowhere. */
    suspend fun restoreAccount(entry: BinAccount) = mutex.withLock {
        val id = entry.account.id
        if (_accounts.value.none { it.id == id }) _accounts.value = _accounts.value + entry.account
        val links = entry.links.toMap()
        rawTxns = rawTxns.map { t ->
            when (links[t.id]) {
                true -> if (t.fromAccountId == null) t.copy(fromAccountId = id) else t
                false -> if (t.toAccountId == null) t.copy(toAccountId = id) else t
                null -> t
            }
        }
        _binAccounts.value = _binAccounts.value.filter { it.account.id != id }
        recomputeTxnsLocked()
        persistLocked()
    }

    /** A record added from Review taken back: it goes, and its message is waiting again. */
    suspend fun unresolveReview(reviewId: String, txnId: String) = mutex.withLock {
        rawTxns = rawTxns.filter { it.id != txnId }
        _reviews.value = _reviews.value.map {
            if (it.id == reviewId) it.copy(state = ReviewItem.STATE_PENDING) else it
        }
        recomputeTxnsLocked()
        persistLocked()
    }

    suspend fun wipe() = mutex.withLock {
        clearLocked()
        file.delete()
        Verbose.info(R.string.log_store_wiped)
        Verbose.flush()
    }

    /** Everything in memory back to empty, the file left alone. */
    private fun clearLocked() {
        rawTxns = emptyList()
        _txns.value = emptyList()
        _reviews.value = emptyList()
        _rules.value = emptyList()
        _askEachTime.value = emptySet()
        _placeGroups.value = emptyList()
        _senders.value = emptySet()
        _muted.value = emptyList()
        _needed.value = emptySet()
        _categories.value = emptyList()
        Categories.setCustom(emptyList())
        _accounts.value = emptyList()
        _budgets.value = emptyList()
        _goals.value = emptyList()
        _transfers.value = emptyList()
        _lastSummary.value = null
        _labels.value = emptyMap()
        _templates.value = emptyList()
        _senderEvidence.value = emptyList()
        _fields.value = emptyMap()
        _reversals.value = emptyList()
        _reversed.value = emptyMap()
        overrides.clear()
        accountOverrides.clear()
        transferDecisions.clear()
        archived.clear()
        _archivedIds.value = emptySet()
        deferred.clear()
        _deferredIds.value = emptySet()
        manualTransfers.clear()
        ignored.clear()
        _bin.value = emptyList()
        _binAccounts.value = emptyList()
    }

    /** The store's file as it stands now, for [Backup.write]. */
    suspend fun fileJson(): String = mutex.withLock {
        persistLocked()
        if (file.exists()) file.readText() else JSONObject().put("v", SCHEMA_VERSION).toString()
    }

    /** Whether [json] is a backup this version reads; says why not in the log. */
    fun canImport(json: String): Boolean {
        val version = try {
            Backup.versionOf(json)
        } catch (e: Exception) {
            Verbose.fail(R.string.log_restore_unreadable, e.message)
            Verbose.flush()
            return false
        }
        if (version != SCHEMA_VERSION) {
            Verbose.fail(R.string.log_restore_wrong_version, version, SCHEMA_VERSION)
            Verbose.flush()
            return false
        }
        return true
    }

    /**
     * Brings [parts] of the backup [json] in, as [Backup.merge] decides: its records
     * replace these, the rest is added to what is here. [settings] are the
     * [Backup.SETTINGS_KEYS] as they stand; they come back as they should be after the
     * import, for the caller to write. Null when the file could not be read.
     */
    suspend fun importFrom(json: String, parts: Set<Backup.Part>, settings: JSONObject): JSONObject? = mutex.withLock {
        if (!canImport(json)) return@withLock null
        persistLocked()
        val mine = if (file.exists()) JSONObject(file.readText()) else JSONObject().put("v", SCHEMA_VERSION)
        for (key in settings.keys()) mine.put(key, settings.get(key))
        // Built-ins in English and in the language on screen: a friend's "Food" is ours.
        val builtIn = Categories.BUILTIN + Categories.ALL.filter { !it.custom }
        val merged = Backup.merge(mine, JSONObject(json), parts, builtIn)
        val after = JSONObject()
        for (key in Backup.SETTINGS_KEYS) {
            merged.opt(key)?.let { after.put(key, it) }
            merged.remove(key)
        }
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(merged.toString())
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
        // What was in memory goes first: loading only adds to some of it.
        clearLocked()
        loadLocked()
        after
    }

    // ─────────────────────────── persistence ───────────────────────────

    private fun loadLocked() {
        if (!file.exists()) {
            Verbose.info(R.string.log_store_first_run)
            Verbose.flush()
            return
        }
        try {
            val root = JSONObject(file.readText())
            val version = root.optInt("v", 1)
            if (version != SCHEMA_VERSION) {
                // Accounts, transfer types and dated budgets changed the shape of every
                // record. Transactions are rebuilt from the inbox anyway, so the honest
                // move is to start clean rather than guess at half-formed old rows.
                file.delete()
                Verbose.info(R.string.log_store_old_version, version)
                Verbose.flush()
                return
            }
            rawTxns = root.optJSONArray("txns").toListOf(::txnFromJson).sortedByDescending { it.atMillis }
            _reviews.value = root.optJSONArray("reviews").toListOf(::reviewFromJson).sortedByDescending { it.atMillis }
            _rules.value = root.optJSONArray("rules").toListOf(::ruleFromJson)
            _askEachTime.value = root.optJSONArray("askEachTime").toStringSet()
            _placeGroups.value = root.optJSONArray("placeGroups").toListOf(::placeGroupFromJson)
            _senders.value = root.optJSONArray("senders").toStringSet()
            // Keyed afresh from the message each time: a kind dismissed under an older
            // fingerprint (names and all) still matches its messages under this one.
            _muted.value = root.optJSONArray("muted").toListOf(::mutedFromJson)
                .map { m -> if (m.sample.isBlank()) m else m.copy(template = Skeleton.of(m.sender, m.sample)) }
                .distinctBy { it.template }
            _needed.value = root.optJSONArray("needed").toStringSet()
            _senderEvidence.value = root.optJSONArray("moneySenders").toListOf(::evidenceFromJson)
            _reversals.value = root.optJSONArray("reversals").toListOf(::reversalFromJson)
            _categories.value = root.optJSONArray("categories").toListOf(::categoryFromJson)
            Categories.setCustom(_categories.value)
            _accounts.value = root.optJSONArray("accounts").toListOf(::accountFromJson).distinctBy { it.id }
            _budgets.value = root.optJSONArray("budgets").toListOf(::budgetFromJson)
                .sortedByDescending { it.startMillis }
            _goals.value = root.optJSONArray("goals").toListOf(::goalFromJson).distinctBy { it.id }
            _transfers.value = root.optJSONArray("transfers").toListOf(::transferFromJson)
                .sortedByDescending { it.atMillis }
            root.optJSONObject("overrides")?.let { o ->
                for (key in o.keys()) overrides[key] = o.getString(key)
            }
            root.optJSONObject("accountOverrides")?.let { o ->
                for (key in o.keys()) accountOverrides[key] = o.getString(key)
            }
            root.optJSONObject("transferDecisions")?.let { o ->
                for (key in o.keys()) transferDecisions[key] = o.getString(key)
            }
            root.optJSONObject("manualTransfers")?.let { o ->
                for (key in o.keys()) {
                    val ends = o.getJSONObject(key)
                    manualTransfers[key] = ends.optNullableString("from") to ends.optNullableString("to")
                }
            }
            root.optJSONArray("archivedTxns")?.let { a ->
                for (i in 0 until a.length()) archived.add(a.getString(i))
            }
            _archivedIds.value = archived.toSet()
            root.optJSONArray("deferred")?.let { a ->
                for (i in 0 until a.length()) deferred.add(a.getString(i))
            }
            _deferredIds.value = deferred.toSet()
            root.optJSONArray("ignored")?.let { a ->
                for (i in 0 until a.length()) ignored.add(a.getString(i))
            }
            _bin.value = root.optJSONArray("bin").toListOf(::binRecordFromJson)
            _binAccounts.value = root.optJSONArray("binAccounts").toListOf(::binAccountFromJson)
            val labels = root.optJSONObject("labels")?.let { o ->
                buildMap {
                    for (key in o.keys()) {
                        val l = o.optJSONObject(key) ?: continue
                        val kind = runCatching { MessageKind.valueOf(l.getString("k")) }.getOrNull() ?: continue
                        put(key, TemplateLabel(kind, l.optLong("at"), l.optString("acc").ifBlank { null }))
                    }
                }
            }.orEmpty()
            val templates = root.optJSONArray("templates").toListOf(::templateFromJson)
            when (root.optInt("skeleton", Skeleton.VERSION)) {
                Skeleton.VERSION -> {
                    _labels.value = labels
                    _templates.value = templates
                    // Keyed by template like the labels; a new shape drops them, and the
                    // balances place the kinds again.
                    _fields.value = root.optJSONObject("fields")?.let { o ->
                        o.keys().asSequence().associateWith { fieldsFromJson(o.getJSONObject(it)) }
                    }.orEmpty()
                }
                // The shape before shop names were set aside. What was taught is carried
                // over through the stored messages it applies to - each kind of message's
                // sample, every record and every Review item - instead of being dropped;
                // the templates themselves are rebuilt by the next scan, which reads
                // everything because the shape is in its fingerprint.
                Skeleton.LEGACY_VERSION -> {
                    _labels.value = Skeleton.carryOver(
                        labels,
                        templates.asSequence().map { it.sender to it.sampleBody } +
                            rawTxns.asSequence().map { it.sender to it.body } +
                            _reviews.value.asSequence().map { it.sender to it.body },
                    )
                    if (labels.isNotEmpty()) {
                        Verbose.info(R.string.log_labels_carried, _labels.value.size, labels.size)
                    }
                }
                // Older shapes no longer match anything; their labels are dropped rather
                // than kept as keys that can never be looked up again.
                else -> Unit
            }
            root.optJSONObject("summary")?.let { s ->
                _lastSummary.value = ScanSummary(
                    at = s.getLong("at"), tookMs = s.getLong("took"),
                    scanned = s.getInt("scanned"), matched = s.getInt("matched"),
                    parsed = s.getInt("parsed"), review = s.getInt("review"),
                    skipped = s.getInt("skipped"), transfers = s.optInt("transfers", 0),
                )
            }
            // A pair saved before auto-confirm was on is answered now, on the way in.
            applyAutoConfirmLocked()
            recomputeTxnsLocked()
            Verbose.info(
                R.string.log_store_loaded,
                Verbose.count(R.plurals.count_transactions, _txns.value.size),
                Verbose.count(R.plurals.count_accounts, _accounts.value.size),
                Verbose.count(
                    R.plurals.count_transfers,
                    _transfers.value.count { it.state == TransferProposal.STATE_PENDING },
                ),
                Verbose.count(
                    R.plurals.count_review_items,
                    _reviews.value.count { it.state == ReviewItem.STATE_PENDING },
                ),
                Verbose.count(R.plurals.count_rules, _rules.value.size),
            )
        } catch (e: Exception) {
            Verbose.fail(R.string.log_store_unreadable, e.message)
        }
        Verbose.flush()
    }

    private fun persistLocked() {
        try {
            val root = jsonLocked()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
            writes++
        } catch (e: Exception) {
            Verbose.fail(R.string.log_store_save_failed, e.message)
        }
    }

    /** Everything the file holds, as it would be written now. */
    private fun jsonLocked(): JSONObject {
        val root = JSONObject()
        root.put("v", SCHEMA_VERSION)
        root.put("txns", JSONArray().apply { rawTxns.forEach { put(txnToJson(it)) } })
        root.put("reviews", JSONArray().apply { _reviews.value.forEach { put(reviewToJson(it)) } })
        root.put("rules", JSONArray().apply { _rules.value.forEach { put(ruleToJson(it)) } })
        root.put("askEachTime", JSONArray().apply { _askEachTime.value.forEach { put(it) } })
        root.put("placeGroups", JSONArray().apply { _placeGroups.value.forEach { put(placeGroupToJson(it)) } })
        root.put("senders", JSONArray().apply { _senders.value.forEach { put(it) } })
        root.put("muted", JSONArray().apply { _muted.value.forEach { put(mutedToJson(it)) } })
        root.put("needed", JSONArray().apply { _needed.value.forEach { put(it) } })
        root.put("moneySenders", JSONArray().apply { _senderEvidence.value.forEach { put(evidenceToJson(it)) } })
        root.put("reversals", JSONArray().apply { _reversals.value.forEach { put(reversalToJson(it)) } })
        root.put("categories", JSONArray().apply { _categories.value.forEach { put(categoryToJson(it)) } })
        root.put("accounts", JSONArray().apply { _accounts.value.forEach { put(accountToJson(it)) } })
        root.put("budgets", JSONArray().apply { _budgets.value.forEach { put(budgetToJson(it)) } })
        root.put("goals", JSONArray().apply { _goals.value.forEach { put(goalToJson(it)) } })
        root.put("transfers", JSONArray().apply { _transfers.value.forEach { put(transferToJson(it)) } })
        root.put("overrides", JSONObject().apply { overrides.forEach { (k, v) -> put(k, v) } })
        root.put("accountOverrides", JSONObject().apply { accountOverrides.forEach { (k, v) -> put(k, v) } })
        root.put("transferDecisions", JSONObject().apply { transferDecisions.forEach { (k, v) -> put(k, v) } })
        root.put("manualTransfers", JSONObject().apply {
            manualTransfers.forEach { (id, ends) ->
                put(id, JSONObject().apply {
                    put("from", ends.first ?: JSONObject.NULL)
                    put("to", ends.second ?: JSONObject.NULL)
                })
            }
        })
        root.put("ignored", JSONArray().apply { ignored.forEach { put(it) } })
        root.put("bin", JSONArray().apply { _bin.value.forEach { put(binRecordToJson(it)) } })
        root.put("binAccounts", JSONArray().apply { _binAccounts.value.forEach { put(binAccountToJson(it)) } })
        root.put("archivedTxns", JSONArray().apply { archived.forEach { put(it) } })
        root.put("deferred", JSONArray().apply { deferred.forEach { put(it) } })
        root.put("skeleton", Skeleton.VERSION)
        root.put("labels", JSONObject().apply {
            _labels.value.forEach { (key, l) ->
                put(key, JSONObject().apply {
                    put("k", l.kind.name)
                    put("at", l.atMillis)
                    l.accountId?.let { put("acc", it) }
                })
            }
        })
        root.put("templates", JSONArray().apply { _templates.value.forEach { put(templateToJson(it)) } })
        root.put("fields", JSONObject().apply { _fields.value.forEach { (key, f) -> put(key, fieldsToJson(f)) } })
        _lastSummary.value?.let { s ->
            root.put("summary", JSONObject().apply {
                put("at", s.at); put("took", s.tookMs); put("scanned", s.scanned)
                put("matched", s.matched); put("parsed", s.parsed)
                put("review", s.review); put("skipped", s.skipped)
                put("transfers", s.transfers)
            })
        }
        return root
    }

    private fun <T> JSONArray?.toListOf(mapper: (JSONObject) -> T): List<T> {
        if (this == null) return emptyList()
        val out = ArrayList<T>(length())
        for (i in 0 until length()) {
            try {
                out += mapper(getJSONObject(i))
            } catch (_: Exception) {
                // one corrupt row never takes the rest down
            }
        }
        return out
    }

    private fun JSONArray?.toStringList(): List<String> = buildList {
        val a = this@toStringList ?: return@buildList
        for (i in 0 until a.length()) a.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
    }

    private fun JSONArray?.toStringSet(): Set<String> = buildSet {
        if (this@toStringSet != null) {
            for (i in 0 until this@toStringSet.length()) add(this@toStringSet.getString(i))
        }
    }

    private fun txnToJson(t: Txn) = JSONObject().apply {
        put("id", t.id); put("at", t.atMillis); put("amt", t.amountMinor)
        put("cur", t.currency); put("type", t.type.name)
        put("from", t.fromAccountId ?: JSONObject.NULL)
        put("to", t.toAccountId ?: JSONObject.NULL)
        put("mer", t.merchant ?: JSONObject.NULL); put("sen", t.sender); put("body", t.body)
        put("cat", t.categoryId); put("src", t.categorySource)
        put("conf", t.confidence); put("man", t.manual)
        if (t.legIds.isNotEmpty()) put("legs", JSONArray().apply { t.legIds.forEach { put(it) } })
        // Only on a converted record, so a file without them reads exactly as before.
        if (t.isConverted) {
            put("oamt", t.originalAmountMinor); put("ocur", t.originalCurrency)
        }
    }

    private fun txnFromJson(o: JSONObject) = Txn(
        id = o.getString("id"),
        atMillis = o.getLong("at"),
        amountMinor = o.getLong("amt"),
        currency = o.getString("cur"),
        type = TxnType.valueOf(o.getString("type")),
        fromAccountId = o.optNullableString("from"),
        toAccountId = o.optNullableString("to"),
        merchant = o.optNullableString("mer"),
        sender = o.getString("sen"),
        body = o.getString("body"),
        categoryId = o.getString("cat"),
        categorySource = o.getString("src"),
        confidence = o.getInt("conf"),
        manual = o.optBoolean("man", false),
        legIds = o.optJSONArray("legs").toStringSet().toList(),
        originalAmountMinor = if (o.has("oamt")) o.getLong("oamt") else null,
        originalCurrency = o.optNullableString("ocur"),
    )

    private fun accountToJson(a: Account) = JSONObject().apply {
        put("id", a.id); put("name", a.name); put("bank", a.bankName)
        put("last4", a.last4 ?: JSONObject.NULL); put("cur", a.currency)
        put("open", a.openingBalanceMinor); put("openAt", a.openingAtMillis)
        put("senders", JSONArray().apply { a.senderIds.forEach { put(it) } })
        put("color", a.color); put("archived", a.archived); put("needsBal", a.needsBalance)
        put("kind", a.kind.name)
        if (a.aliases.isNotEmpty()) put("alias", JSONArray().apply { a.aliases.forEach { put(it) } })
    }

    /**
     * Accounts discovered before accounts named themselves carry a placeholder nickname
     * ("Main", "Account ···0019"). Dropping it lets [Account.displayName] show the bank
     * and the digits instead; a nickname the user actually typed is left alone.
     */
    private fun legacyAutoName(stored: String): String =
        if (stored == "Main" || LEGACY_AUTO_NAME.matches(stored)) "" else stored

    private fun accountFromJson(o: JSONObject) = Account(
        id = o.getString("id"),
        name = legacyAutoName(o.getString("name")),
        bankName = o.optString("bank", ""),
        last4 = o.optNullableString("last4"),
        currency = o.getString("cur"),
        openingBalanceMinor = o.getLong("open"),
        openingAtMillis = o.getLong("openAt"),
        senderIds = o.optJSONArray("senders").toStringSet(),
        color = o.optInt("color", 0),
        archived = o.optBoolean("archived", false),
        needsBalance = o.optBoolean("needsBal", false),
        kind = runCatching { AccountKind.valueOf(o.optString("kind")) }.getOrDefault(AccountKind.CURRENT),
        aliases = o.optJSONArray("alias").toStringSet(),
    )

    private fun budgetToJson(b: BudgetPlan) = JSONObject().apply {
        put("id", b.id); put("label", b.label)
        put("start", b.startMillis); put("end", b.endExclusiveMillis)
        put("lines", JSONObject().apply { b.lines.forEach { (k, v) -> put(k, v) } })
    }

    private fun budgetFromJson(o: JSONObject) = BudgetPlan(
        id = o.getString("id"),
        label = o.getString("label"),
        startMillis = o.getLong("start"),
        endExclusiveMillis = o.getLong("end"),
        lines = o.optJSONObject("lines")?.let { l ->
            buildMap { for (k in l.keys()) l.optLong(k).takeIf { it > 0 }?.let { put(k, it) } }
        } ?: emptyMap(),
    )

    private fun goalToJson(g: Goal) = JSONObject().apply {
        put("id", g.id); put("name", g.name)
        put("target", g.targetMinor); put("cur", g.currency)
        put("start", g.startMinor); put("since", g.sinceMillis)
    }

    private fun goalFromJson(o: JSONObject) = Goal(
        id = o.getString("id"),
        name = o.optString("name"),
        targetMinor = o.getLong("target"),
        currency = o.getString("cur"),
        startMinor = o.optLong("start"),
        sinceMillis = o.optLong("since"),
    )

    private fun transferToJson(t: TransferProposal) = JSONObject().apply {
        put("id", t.id); put("out", t.outTxnId); put("in", t.inTxnId)
        put("from", t.fromAccountId ?: JSONObject.NULL)
        put("to", t.toAccountId ?: JSONObject.NULL)
        put("amt", t.amountMinor); put("cur", t.currency)
        put("at", t.atMillis); put("state", t.state)
    }

    private fun transferFromJson(o: JSONObject) = TransferProposal(
        id = o.getString("id"),
        outTxnId = o.getString("out"),
        inTxnId = o.getString("in"),
        fromAccountId = o.optNullableString("from"),
        toAccountId = o.optNullableString("to"),
        amountMinor = o.getLong("amt"),
        currency = o.getString("cur"),
        atMillis = o.getLong("at"),
        state = o.optString("state", TransferProposal.STATE_PENDING),
    )

    private fun reviewToJson(r: ReviewItem) = JSONObject().apply {
        put("id", r.id); put("at", r.atMillis); put("sen", r.sender)
        put("body", r.body); put("reason", r.reason); put("state", r.state)
        // Written only when there is something to write, so a file from before these
        // existed and a file with nothing readable in it look the same.
        r.amountMinor?.let { put("amt", it) }
        r.currency?.let { put("cur", it) }
        if (r.suggestedWords.isNotEmpty()) {
            put("words", JSONArray().apply { r.suggestedWords.forEach { put(it) } })
        }
    }

    private fun reviewFromJson(o: JSONObject) = ReviewItem(
        id = o.getString("id"),
        atMillis = o.getLong("at"),
        sender = o.getString("sen"),
        body = o.getString("body"),
        reason = o.getString("reason"),
        state = o.optString("state", ReviewItem.STATE_PENDING),
        amountMinor = if (o.has("amt")) o.getLong("amt") else null,
        currency = o.optString("cur").takeIf { it.isNotBlank() },
        suggestedWords = o.optJSONArray("words").toStringList(),
    )

    private fun templateToJson(t: TemplateStat) = JSONObject().apply {
        put("key", t.key); put("sen", t.sender); put("n", t.count)
        put("sid", t.sampleId); put("body", t.sampleBody); put("at", t.sampleAt)
        put("guess", t.guess?.name ?: JSONObject.NULL); put("conf", t.confidence.toDouble())
        put("pout", t.provenOut); put("pin", t.provenIn)
    }

    private fun templateFromJson(o: JSONObject) = TemplateStat(
        key = o.getString("key"),
        sender = o.getString("sen"),
        count = o.getInt("n"),
        sampleId = o.getString("sid"),
        sampleBody = o.optString("body"),
        sampleAt = o.optLong("at"),
        guess = o.optNullableString("guess")?.let { runCatching { MessageKind.valueOf(it) }.getOrNull() },
        confidence = o.optDouble("conf", 0.0).toFloat(),
        provenOut = o.optInt("pout"),
        provenIn = o.optInt("pin"),
    )

    private fun binRecordToJson(b: BinRecord) = JSONObject().apply {
        put("at", b.atMillis)
        put("shown", txnToJson(b.shown))
        put("raw", JSONArray().apply { b.raw.forEach { put(txnToJson(it)) } })
    }

    private fun binRecordFromJson(o: JSONObject) = BinRecord(
        shown = txnFromJson(o.getJSONObject("shown")),
        raw = o.optJSONArray("raw").toListOf(::txnFromJson),
        atMillis = o.optLong("at"),
    )

    private fun binAccountToJson(b: BinAccount) = JSONObject().apply {
        put("at", b.atMillis)
        put("acc", accountToJson(b.account))
        put("links", JSONArray().apply { b.links.forEach { (id, out) -> put(id + if (out) "|f" else "|t") } })
    }

    private fun binAccountFromJson(o: JSONObject) = BinAccount(
        account = accountFromJson(o.getJSONObject("acc")),
        atMillis = o.optLong("at"),
        links = o.optJSONArray("links").toStringSet().map { it.substringBeforeLast('|') to it.endsWith("|f") },
    )

    private fun reversalToJson(r: Reversal) = JSONObject().apply {
        put("id", r.id); put("s", r.sender); put("at", r.atMillis); put("a", r.amountMinor); put("c", r.currency)
    }

    private fun reversalFromJson(o: JSONObject) = Reversal(
        id = o.getString("id"),
        sender = o.getString("s"),
        atMillis = o.getLong("at"),
        amountMinor = o.getLong("a"),
        currency = o.getString("c"),
    )

    private fun fieldsToJson(f: TemplateFields) = JSONObject().apply {
        f.amount?.let { put("a", it) }
        f.balance?.let { put("b", it) }
        f.shopAfter?.let { put("sa", it); put("sn", f.shopAfterNth) }
        f.shopUntil?.let { put("su", it) }
        if (f.noShop) put("ns", true)
        if (f.taught) put("t", true)
        put("at", f.atMillis)
    }

    private fun fieldsFromJson(o: JSONObject) = TemplateFields(
        amount = if (o.has("a")) o.getInt("a") else null,
        balance = if (o.has("b")) o.getInt("b") else null,
        shopAfter = o.optNullableString("sa"),
        shopAfterNth = o.optInt("sn"),
        shopUntil = o.optNullableString("su"),
        noShop = o.optBoolean("ns"),
        taught = o.optBoolean("t"),
        atMillis = o.optLong("at"),
    )

    private fun evidenceToJson(e: SenderEvidence) = JSONObject().apply {
        put("s", e.sender); put("n", e.messages); put("b", e.withBalance); put("p", e.proofs)
        put("at", e.newestAt); put("la", e.lastAt)
        e.lastBalanceMinor?.let { put("lb", it) }
        e.lastBalanceCurrency?.let { put("lc", it) }
    }

    private fun evidenceFromJson(o: JSONObject) = SenderEvidence(
        sender = o.getString("s"),
        messages = o.optInt("n"),
        withBalance = o.optInt("b"),
        proofs = o.optInt("p"),
        newestAt = o.optLong("at"),
        lastBalanceMinor = if (o.has("lb")) o.getLong("lb") else null,
        lastBalanceCurrency = o.optNullableString("lc"),
        lastAt = o.optLong("la"),
    )

    private fun ruleToJson(r: UserRule) = JSONObject().apply {
        put("p", r.pattern); put("c", r.categoryId)
    }

    private fun ruleFromJson(o: JSONObject) = UserRule(o.getString("p"), o.getString("c"))

    private fun placeGroupToJson(g: PlaceGroup) = JSONObject().apply {
        put("id", g.id); put("n", g.name); put("m", JSONArray().apply { g.members.forEach { put(it) } })
    }

    private fun placeGroupFromJson(o: JSONObject) = PlaceGroup(
        id = o.getString("id"),
        name = o.getString("n"),
        members = o.optJSONArray("m").toStringSet(),
    )

    private fun categoryToJson(c: Category) = JSONObject().apply {
        put("id", c.id); put("name", c.name); put("income", c.income); put("color", c.color)
        put("icon", c.icon)
    }

    // optString, not getString: a category saved before icons existed has no such key,
    // and a row that threw here would be dropped by toListOf and the category would
    // vanish along with the name and colour the user chose. Hence no schema bump.
    private fun categoryFromJson(o: JSONObject) = Category(
        id = o.getString("id"),
        name = o.getString("name"),
        income = o.optBoolean("income", false),
        color = o.optInt("color", 0),
        custom = true,
        icon = o.optString("icon", ""),
    )

    private fun mutedToJson(m: MutedTemplate) = JSONObject().apply {
        put("t", m.template); put("sen", m.sender); put("sample", m.sample); put("at", m.at)
    }

    private fun mutedFromJson(o: JSONObject) = MutedTemplate(
        template = o.getString("t"),
        sender = o.getString("sen"),
        sample = o.getString("sample"),
        at = o.getLong("at"),
    )

    private fun JSONObject.optNullableString(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private companion object {
        /** The most removed records kept to be brought back; the oldest go first. */
        const val BIN_SIZE = 500

        /** Bumped for accounts + transfer types + dated budgets; older files are discarded. */
        const val SCHEMA_VERSION = 2

        /** The placeholder nickname discovery used to write, e.g. "Account ···0019". */
        val LEGACY_AUTO_NAME = Regex("^Account [·.]{0,3}\\d{2,6}$")
    }
}
