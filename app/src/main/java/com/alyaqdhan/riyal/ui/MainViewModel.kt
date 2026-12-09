package com.alyaqdhan.riyal.ui

import android.os.Process
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.coroutines.cancellation.CancellationException
import com.alyaqdhan.riyal.data.RepairChanges
import com.alyaqdhan.riyal.data.Repair
import com.alyaqdhan.riyal.data.Store
import com.alyaqdhan.riyal.data.Goal
import kotlinx.coroutines.flow.update
import com.alyaqdhan.riyal.data.BinAccount
import com.alyaqdhan.riyal.data.BinRecord
import com.alyaqdhan.riyal.data.TemplateLabel
import com.alyaqdhan.riyal.data.TemplateFields
import com.alyaqdhan.riyal.data.SenderEvidence
import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alyaqdhan.riyal.R
import com.alyaqdhan.riyal.RiyalApp
import com.alyaqdhan.riyal.core.Currencies
import com.alyaqdhan.riyal.core.Money
import com.alyaqdhan.riyal.core.Verbose
import com.alyaqdhan.riyal.data.SenderLists
import com.alyaqdhan.riyal.data.SmsReader
import com.alyaqdhan.riyal.data.Account
import com.alyaqdhan.riyal.data.ApkInstaller
import com.alyaqdhan.riyal.data.reasonText
import com.alyaqdhan.riyal.data.AccountDiscovery
import com.alyaqdhan.riyal.data.Banks
import com.alyaqdhan.riyal.data.Backup
import com.alyaqdhan.riyal.data.BudgetPlan
import com.alyaqdhan.riyal.data.Categories
import com.alyaqdhan.riyal.data.Direction
import com.alyaqdhan.riyal.data.MessageKind
import com.alyaqdhan.riyal.data.MutedTemplate
import com.alyaqdhan.riyal.data.ReviewItem
import com.alyaqdhan.riyal.data.ScanEngine
import com.alyaqdhan.riyal.data.Stats
import com.alyaqdhan.riyal.data.ScanSummary
import com.alyaqdhan.riyal.data.Skeleton
import com.alyaqdhan.riyal.data.TransferProposal
import com.alyaqdhan.riyal.data.Tutor
import com.alyaqdhan.riyal.data.Txn
import com.alyaqdhan.riyal.data.TxnType
import com.alyaqdhan.riyal.data.UpdateApi
import com.alyaqdhan.riyal.data.Updates
import com.alyaqdhan.riyal.data.UserRule
import com.alyaqdhan.riyal.ui.compose.TimeSlice
import java.io.File
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val riyal = app as RiyalApp
    val prefs get() = riyal.prefs
    val store get() = riyal.store

    val txns = store.txns

    /** The records that count, archived ones left out. Every figure reads these. */
    val countedTxns = store.countedTxns
    val reviews = store.reviews
    val rules = store.rules

    /** Counterparties the user asked to be asked about every time, never rule-able. */
    val askEachTime = store.askEachTime

    /** Places the user merged into one. */
    val placeGroups = store.placeGroups

    fun mergePlaces(keys: Set<String>, name: String) = viewModelScope.launch(Dispatchers.IO) {
        store.mergePlaces(keys, name)
        Verbose.info(R.string.log_places_merged, name.trim())
        Verbose.flush()
    }

    fun renamePlace(id: String, name: String) = viewModelScope.launch(Dispatchers.IO) {
        store.renamePlace(id, name)
        Verbose.info(R.string.log_place_renamed, name.trim())
        Verbose.flush()
    }

    fun separatePlace(id: String, member: String, memberName: String, placeName: String) =
        viewModelScope.launch(Dispatchers.IO) {
            store.separatePlace(id, member)
            Verbose.info(R.string.log_place_separated, memberName, placeName)
            Verbose.flush()
        }
    val senders = store.senders
    val lastSummary = store.lastSummary
    val accounts = store.accounts
    val balances = store.balances
    val budgets = store.budgets
    val goals = store.goals
    val transfers = store.transfers

    val pendingTransfers: StateFlow<List<TransferProposal>> = store.transfers
        .map { list -> list.filter { it.state == TransferProposal.STATE_PENDING } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /**
     * What the Home card and the toolbar dot count: unreadable messages plus transfer
     * pairs waiting on an answer. Both are "the app needs you to decide something".
     */
    val pendingReviewCount: StateFlow<Int> =
        combine(store.reviews, store.transfers) { reviews, transfers ->
            reviews.count { it.state == ReviewItem.STATE_PENDING } +
                transfers.count { it.state == TransferProposal.STATE_PENDING }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    /**
     * Records the scan could not place and the user has not answered for. Counted for
     * the Home card the same way review items are: something the app needs a decision
     * on, said once, where it will be seen.
     */
    /**
     * How often the user has filed into each category. Every category picker reads it
     * to put the chips they actually use first; each picker freezes it for its own
     * lifetime, so this updating mid-edit never moves a chip under a finger.
     */
    val categoryUse: StateFlow<Map<String, Int>> = store.txns
        .map { Stats.categoryUse(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val needsCategoryCount: StateFlow<Int> =
        combine(store.txns, store.archivedIds, store.deferredIds) { txns, archived, deferred ->
            Stats.unfiled(txns, archived, deferred).size
        }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    /** Records left under Other for now. They come back on the next scan. */
    val deferredIds = store.deferredIds

    /** Accounts were proposed from SMS but the user hasn't checked them yet. */
    private val _accountsConfirmed = MutableStateFlow(prefs.accountsConfirmed)
    val accountsNeedConfirming: StateFlow<Boolean> =
        combine(store.accounts, _accountsConfirmed) { accounts, confirmed ->
            accounts.isNotEmpty() && !confirmed
        }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    // ─────────────────────────── scanning ───────────────────────────

    sealed interface ScanState {
        data object Idle : ScanState
        data class Running(
            val processed: Int,
            val total: Int,
            @param:StringRes val phase: Int = R.string.scan_phase_reading,
            @param:StringRes val noun: Int = R.string.scan_noun_messages,
        ) : ScanState
        data class Done(val summary: ScanSummary) : ScanState
        data class Failed(val message: String) : ScanState
    }

    private val _scanState = MutableStateFlow<ScanState>(ScanState.Idle)
    val scanState: StateFlow<ScanState> = _scanState

    /**
     * Whether a scan is reading, and nothing about how far: what every tab's pull to
     * refresh needs. Reading [scanState] there recomposed all five tabs at every step of
     * a scan, which on launch was most of why the app stuttered while it read.
     */
    val scanning: StateFlow<Boolean> = _scanState.map { it is ScanState.Running }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /**
     * Where scans run: one thread of their own at background priority, so reading the
     * inbox gives way to drawing the screen instead of competing with it for the phone.
     */
    private val scanDispatcher = Executors.newSingleThreadExecutor { r ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            r.run()
        }, "riyal-scan")
    }.asCoroutineDispatcher()

    val scanSheetVisible = MutableStateFlow(false)

    /**
     * The permanent Add FAB (in the bottom toolbar island) opens the manual-entry
     * dialog from any screen, so the request lives here rather than in one screen.
     */
    val manualAddVisible = MutableStateFlow(false)
    fun requestManualAdd() { manualAddVisible.value = true }
    fun dismissManualAdd() { manualAddVisible.value = false }

    private val _hasSmsPermission = MutableStateFlow(false)
    val hasSmsPermission: StateFlow<Boolean> = _hasSmsPermission
    private var lastLoggedPermission: Boolean? = null

    private val _storeReady = MutableStateFlow(false)

    /** Once the store has been read from disk. The launch splash stays until then. */
    val storeReady: StateFlow<Boolean> = _storeReady

    init {
        refreshPermission()
        viewModelScope.launch {
            store.awaitLoaded()
            _storeReady.value = true
        }
    }

    fun refreshPermission() {
        val granted = ContextCompat.checkSelfPermission(
            getApplication(), Manifest.permission.READ_SMS,
        ) == PackageManager.PERMISSION_GRANTED
        if (lastLoggedPermission != granted) {
            Verbose.info(
                if (granted) R.string.log_perm_granted else R.string.log_perm_denied
            )
            Verbose.flush()
            lastLoggedPermission = granted
        }
        _hasSmsPermission.value = granted
    }

    private var launchScanDone = false

    /**
     * Auto-scan when the app opens (Settings toggle, on by default). Quiet: no sheet pops up.
     *
     * @param fresh the app was opened, rather than its screen rebuilt (rotated, or the
     *   language changed). This view model lives as long as the app does, so leaving the
     *   app and opening it again is a launch it has to be told about.
     */
    fun autoScanOnLaunch(fresh: Boolean) {
        if (launchScanDone && !fresh) return
        launchScanDone = true
        refreshPermission()
        if (prefs.onboardingDone && prefs.scanOnLaunch && _hasSmsPermission.value) {
            Verbose.info(R.string.log_scan_on_launch)
            Verbose.flush()
            startScan(showSheet = false)
        }
    }

    // ─────────────────────────── repair ───────────────────────────

    /** Where Settings' Repair is: reading into its copy, or showing what it would change. */
    sealed interface RepairState {
        data object Idle : RepairState

        data class Checking(
            val processed: Int,
            val total: Int,
            @param:StringRes val noun: Int = R.string.scan_noun_messages,
        ) : RepairState

        data class Ready(val changes: RepairChanges) : RepairState

        data object Applying : RepairState
    }

    private val _repair = MutableStateFlow<RepairState>(RepairState.Idle)
    val repair: StateFlow<RepairState> = _repair

    /** A copy read and compared, waiting for the user's yes. */
    private class RepairCopy(val json: String, val readUpTo: Long, val writes: Long)

    private var repairCopy: RepairCopy? = null
    private var repairJob: Job? = null

    /**
     * Reads every message again into a copy of the store, from a clean start with only
     * what the user decided in it, and compares the two. Nothing here changes until
     * [applyRepair]: an update that changed how messages are read left the records read
     * the old way, and this is how they are read again, accounts and all.
     */
    fun checkRepair() {
        if (_repair.value != RepairState.Idle || _scanState.value is ScanState.Running) return
        refreshPermission()
        if (!_hasSmsPermission.value) return
        readForRepair()
    }

    private fun readForRepair() {
        _repair.value = RepairState.Checking(0, 0)
        repairJob = viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            var copy: Store? = null
            try {
                store.awaitLoaded()
                Verbose.info(R.string.log_repair_started)
                val writes = store.writes
                val accounts = store.accounts.value
                File(app.filesDir, Repair.FILE_NAME).writeText(store.repairSeed())
                val into = Store(app, prefs.autoConfirmTransfers, Repair.FILE_NAME)
                copy = into
                val engine = ScanEngine(app, prefs, into)
                engine.run(full = true, commit = false) { p ->
                    _repair.value = RepairState.Checking(p.processed, p.total, p.noun)
                }
                into.adoptAccounts(accounts, store.binAccounts.value.mapTo(HashSet()) { it.account.id })
                val changes = Repair.compare(
                    store.txns.value, into.txns.value,
                    accounts, into.accounts.value,
                    store.reversed.value.keys, into.reversed.value.keys,
                )
                repairCopy = RepairCopy(into.exportJson(), engine.readUpTo, writes)
                Verbose.info(
                    R.string.log_repair_ready,
                    changes.added, changes.removed, changes.changed,
                    changes.accountsRemoved.size, changes.accountsAdded.size,
                )
                _repair.value = RepairState.Ready(changes)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Verbose.fail(R.string.log_repair_failed, e.message ?: e.javaClass.simpleName)
                repairCopy = null
                _repair.value = RepairState.Idle
            } finally {
                copy?.deleteFile()
                Verbose.flush()
            }
        }
    }

    /** The copy takes the store's place, unless the store was written since it was read. */
    fun applyRepair() {
        val ready = repairCopy ?: return
        _repair.value = RepairState.Applying
        viewModelScope.launch(Dispatchers.IO) {
            repairCopy = null
            if (store.writes != ready.writes) {
                // An edit or a scan landed while the copy was read: it is out of date, so
                // it is read again rather than put over what changed.
                Verbose.info(R.string.log_repair_stale)
                Verbose.flush()
                readForRepair()
                return@launch
            }
            store.replaceWith(ready.json)
            prefs.scanHighWaterMillis = maxOf(prefs.scanHighWaterMillis, ready.readUpTo)
            prefs.scanFingerprint = ScanEngine(getApplication(), prefs, store).fingerprint()
            Verbose.ok(R.string.log_repair_applied)
            Verbose.flush()
            refreshSenderLists()
            _repair.value = RepairState.Idle
            com.alyaqdhan.riyal.ui.compose.Rolls.replay()
        }
    }

    /** Stops a repair, or turns down what it found. Nothing has changed either way. */
    fun cancelRepair() {
        repairJob?.cancel()
        repairJob = null
        repairCopy = null
        if (_repair.value != RepairState.Idle) {
            Verbose.info(R.string.log_repair_cancelled)
            Verbose.flush()
        }
        _repair.value = RepairState.Idle
    }

    /**
     * @param full read the whole range again instead of only what is new. Reserved for
     *   the user asking for it in Settings: it is the pass that reconciles records with
     *   an inbox that has had messages deleted from it, and on a large inbox it is the
     *   slow one. Launch and pull-to-refresh are always incremental.
     */
    fun startScan(showSheet: Boolean = true, full: Boolean = false) {
        // A repair is reading into its copy, and its comparison is with the store as it
        // stood: a scan now would change what it compares with.
        if (_repair.value != RepairState.Idle) return
        if (_scanState.value is ScanState.Running) {
            if (showSheet) scanSheetVisible.value = true
            return
        }
        refreshPermission()
        if (!_hasSmsPermission.value) {
            Verbose.fail(R.string.log_scan_no_permission)
            Verbose.flush()
            _scanState.value = ScanState.Failed(
                getApplication<Application>().getString(R.string.scan_permission_missing)
            )
            if (showSheet) scanSheetVisible.value = true
            return
        }
        _scanState.value = ScanState.Running(0, 0)
        // Set both ways. Leaving it alone let a request from a screen that no longer
        // renders the sheet sit there until some later screen did, which is a sheet
        // about a scan the user finished with minutes ago.
        scanSheetVisible.value = showSheet
        viewModelScope.launch(scanDispatcher) {
            try {
                // Often enough to move a bar, and no more: each step redraws what shows it.
                var shownAt = 0L
                val summary = ScanEngine(getApplication(), prefs, store).run(full = full) { p ->
                    val now = SystemClock.uptimeMillis()
                    val was = _scanState.value as? ScanState.Running
                    if (was == null || was.phase != p.phase || p.processed >= p.total || now - shownAt >= PROGRESS_EVERY_MS) {
                        shownAt = now
                        _scanState.value = ScanState.Running(p.processed, p.total, p.phase, p.noun)
                    }
                }
                prefs.lastScanAt = summary.at
                refreshSenderLists()
                _scanState.value = ScanState.Done(summary)
                // Anything that came in while it read.
                countNewMessages()
                // The figures roll again, changed or not: a refresh should be seen to land.
                com.alyaqdhan.riyal.ui.compose.Rolls.replay()
            } catch (e: SecurityException) {
                Verbose.fail(R.string.log_scan_aborted_permission)
                Verbose.flush()
                _scanState.value = ScanState.Failed(
                    getApplication<Application>().getString(R.string.scan_permission_refused)
                )
            } catch (e: Exception) {
                Verbose.fail(R.string.log_scan_failed, e.javaClass.simpleName, e.message)
                // Where in Riyal's own code it stopped: a copied log then says what broke,
                // where "NoSuchElementException: null" alone said nothing.
                e.stackTrace.filter { it.className.startsWith("com.alyaqdhan.riyal") }.take(3).forEach {
                    Verbose.fail(R.string.log_scan_failed_at, "${it.fileName}:${it.lineNumber}", it.methodName)
                }
                Verbose.flush()
                val unknown = getApplication<Application>().getString(R.string.scan_unknown_error)
                _scanState.value = ScanState.Failed(e.message ?: unknown)
            }
        }
    }

    /**
     * Messages the scan would read that have come in since it last read the inbox, so
     * Settings says "Up to date" only when there are none. Counted each time the app
     * comes to the front, whether or not it scans on launch, and after every scan; the
     * count asks the inbox only who sent what is newer than the last message read
     * ([SmsReader.sendersAfter]), never for a message's text.
     */
    private val _newMessages = MutableStateFlow(0)
    val newMessages: StateFlow<Int> = _newMessages

    fun countNewMessages() {
        val after = prefs.scanHighWaterMillis
        // Nothing read yet is a first scan, which Settings already asks for.
        if (!_hasSmsPermission.value || after <= 0L) {
            _newMessages.value = 0
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            store.awaitLoaded()
            val accounts = store.accounts.value
            val ignored = prefs.excludedSenders
            val added = prefs.senderAllowlist
            _newMessages.value = try {
                SmsReader.sendersAfter(getApplication(), after)
                    .count { SenderLists.reads(it, accounts, ignored, added) }
            } catch (e: SecurityException) {
                0
            }
        }
    }

    fun closeScanSheet() {
        scanSheetVisible.value = false
        if (_scanState.value !is ScanState.Running) _scanState.value = ScanState.Idle
    }

    // ─────────────────────────── accounts ───────────────────────────

    fun balanceOf(account: Account): Long = AccountDiscovery.balanceOf(account, countedTxns.value)

    fun saveAccount(account: Account) = viewModelScope.launch(Dispatchers.IO) {
        val existing = accounts.value.any { it.id == account.id }
        if (existing) store.updateAccount(account) else store.addAccount(account)
        Verbose.ok(
            if (existing) R.string.log_account_updated else R.string.log_account_added,
            account.displayName,
            Money.format(account.openingBalanceMinor, account.currency),
        )
        Verbose.flush()
    }

    /** The two were one account all along: [from] and its records fold into [into]. */
    fun mergeAccount(from: Account, into: Account) = viewModelScope.launch(Dispatchers.IO) {
        store.mergeAccount(from.id, into.id)
        Verbose.ok(R.string.log_account_merged, from.displayName, into.displayName)
        Verbose.flush()
    }

    fun deleteAccount(id: String) = viewModelScope.launch(Dispatchers.IO) {
        val name = accounts.value.firstOrNull { it.id == id }?.displayName ?: id
        store.deleteAccount(id)
        Verbose.info(R.string.log_account_deleted, name)
        Verbose.flush()
    }

    fun confirmAccounts() {
        prefs.accountsConfirmed = true
        _accountsConfirmed.value = true
        viewModelScope.launch(Dispatchers.IO) {
            // Confirming means the user vouched for these figures, so the "we never saw
            // a balance for this one" flag has served its purpose and comes off.
            accounts.value.filter { it.needsBalance }.forEach {
                store.updateAccount(it.copy(needsBalance = false))
            }
            Verbose.ok(
                R.string.log_accounts_confirmed,
                Verbose.count(R.plurals.count_accounts, accounts.value.size),
            )
            Verbose.flush()
        }
    }

    fun setTxnAccount(txn: Txn, accountId: String) = viewModelScope.launch(Dispatchers.IO) {
        store.setTxnAccount(txn.id, accountId)
        val name = accounts.value.firstOrNull { it.id == accountId }?.displayName ?: accountId
        Verbose.ok(
            R.string.log_account_set,
            Money.format(txn.amountMinor, txn.currency),
            name,
        )
        Verbose.flush()
    }

    // ─────────────────────────── transfers ───────────────────────────

    fun acceptTransfer(proposal: TransferProposal) = viewModelScope.launch(Dispatchers.IO) {
        store.acceptTransfer(proposal)
        Verbose.ok(
            R.string.log_transfer_confirmed,
            Money.format(proposal.amountMinor, proposal.currency),
        )
        Verbose.flush()
    }

    fun rejectTransfer(proposal: TransferProposal) = viewModelScope.launch(Dispatchers.IO) {
        store.rejectTransfer(proposal)
        Verbose.info(R.string.log_transfer_rejected)
        Verbose.flush()
    }

    /**
     * The Settings switch: whether a matched pair becomes a transfer without being
     * asked. Flipping it re-answers only the pairs the user never answered themselves.
     */
    var autoConfirmTransfers: Boolean
        get() = prefs.autoConfirmTransfers
        set(v) {
            prefs.autoConfirmTransfers = v
            _autoConfirmOn.value = v
            viewModelScope.launch(Dispatchers.IO) {
                store.setAutoConfirmTransfers(v)
                Verbose.info(
                    if (v) R.string.log_auto_confirm_on else R.string.log_auto_confirm_off
                )
                Verbose.flush()
            }
        }

    private val _autoConfirmOn = MutableStateFlow(prefs.autoConfirmTransfers)
    val autoConfirmOn: StateFlow<Boolean> = _autoConfirmOn

    fun splitTransfer(txn: Txn) = viewModelScope.launch(Dispatchers.IO) {
        store.splitTransfer(txn)
        Verbose.info(R.string.log_transfer_split)
        Verbose.flush()
    }

    fun markAsTransfer(txn: Txn, fromAccountId: String?, toAccountId: String?) =
        viewModelScope.launch(Dispatchers.IO) {
            store.markAsTransfer(txn, fromAccountId, toAccountId)
            Verbose.ok(
                R.string.log_marked_transfer,
                Money.format(txn.amountMinor, txn.currency),
            )
            Verbose.flush()
        }

    // ─────────────────────────── budgets ───────────────────────────

    var budgetsEnabled: Boolean
        get() = prefs.budgetsEnabled
        set(v) {
            prefs.budgetsEnabled = v
            _budgetsOn.value = v
        }

    private val _budgetsOn = MutableStateFlow(prefs.budgetsEnabled)
    val budgetsOn: StateFlow<Boolean> = _budgetsOn

    // ─────────────────────────── goals ───────────────────────────

    var goalsEnabled: Boolean
        get() = prefs.goalsEnabled
        set(v) {
            prefs.goalsEnabled = v
            _goalsOn.value = v
        }

    private val _goalsOn = MutableStateFlow(prefs.goalsEnabled)
    val goalsOn: StateFlow<Boolean> = _goalsOn

    // ─────────────────────────── updates ───────────────────────────

    /**
     * What the last look at GitHub found.
     *
     * Every answer is kept, not only a newer release: tapping Check now while already on
     * the latest has to say so, and the notes of the version you have are worth reading
     * whether or not anything is waiting.
     */
    sealed interface UpdateState {
        /** Nothing has been asked yet, and nothing was remembered. */
        data object Unknown : UpdateState
        /** A request is in flight. Only ever shown because someone tapped. */
        data object Checking : UpdateState
        /** A newer release on the chosen channel, not skipped. */
        data class Available(val release: Updates.Release) : UpdateState
        /** GitHub answered, and nothing on the channel is newer. */
        data class UpToDate(val release: Updates.Release?) : UpdateState
        /** Offline, rate-limited, nothing published, a body that would not parse. */
        data object Unreachable : UpdateState
    }

    private val _updateState = MutableStateFlow<UpdateState>(
        // A remembered answer means the notes are there the moment Settings opens.
        prefs.lastReleaseTag?.let { tag ->
            UpdateState.UpToDate(Updates.Release(tag = tag, notes = prefs.lastReleaseNotes))
        } ?: UpdateState.Unknown
    )
    val updateState: StateFlow<UpdateState> = _updateState

    private val _lastUpdateCheck = MutableStateFlow(prefs.lastUpdateCheckAt)
    val lastUpdateCheck: StateFlow<Long> = _lastUpdateCheck

    /** Every release GitHub listed on its last answer: the changelog. Null until asked. */
    private val _releases = MutableStateFlow<List<Updates.Release>?>(null)
    val releases: StateFlow<List<Updates.Release>?> = _releases

    private val _releasesFailed = MutableStateFlow(false)
    val releasesFailed: StateFlow<Boolean> = _releasesFailed

    /**
     * The release the update dialog is open on. The launch's check opens it whenever a
     * newer release is waiting that was not skipped, so Later means the next launch; the
     * Updates page shows the same release in its own card instead.
     */
    private val _updatePrompt = MutableStateFlow<Updates.Release?>(null)
    val updatePrompt: StateFlow<Updates.Release?> = _updatePrompt

    fun openUpdatePrompt(release: Updates.Release) {
        _updatePrompt.value = release
    }

    fun dismissUpdatePrompt() {
        _updatePrompt.value = null
    }

    private val _checkOnStart = MutableStateFlow(prefs.checkUpdatesOnStart)
    val checkOnStart: StateFlow<Boolean> = _checkOnStart

    fun setCheckOnStart(on: Boolean) {
        prefs.checkUpdatesOnStart = on
        _checkOnStart.value = on
        Verbose.info(
            Verbose.str(
                R.string.log_setting_changed,
                Verbose.str(if (on) R.string.log_note_update_check_on else R.string.log_note_update_check_off),
            )
        )
        Verbose.flush()
    }

    private val _includeBeta = MutableStateFlow(prefs.updateIncludeBeta)
    val includeBeta: StateFlow<Boolean> = _includeBeta

    private val _skipped = MutableStateFlow(prefs.skippedUpdates)
    val skippedUpdates: StateFlow<Set<String>> = _skipped

    /** Switching channels re-decides from the answer already in hand; no new request. */
    fun setIncludeBeta(on: Boolean, currentVersion: String) {
        prefs.updateIncludeBeta = on
        _includeBeta.value = on
        Verbose.info(
            Verbose.str(
                R.string.log_setting_changed,
                Verbose.str(if (on) R.string.log_note_beta_on else R.string.log_note_beta_off),
            )
        )
        _releases.value?.let { decide(it, currentVersion, prompt = false) }
        Verbose.flush()
    }

    /**
     * Asks GitHub for its releases: on each launch ([onStart]), and when Check now is
     * tapped ([force]).
     *
     * A failed check that nobody asked for changes nothing on screen: it is a line in the
     * log, and the next launch tries again. The launch's check is the one the "check on
     * start" switch turns off, and the only one that opens the dialog; Check now answers
     * in the Updates page's own card.
     *
     * It used to ask at most once a day, so a release published after the day's check
     * was not offered until the next day, however often the app was opened.
     */
    fun checkForUpdate(currentVersion: String, force: Boolean = false, onStart: Boolean = false) =
        viewModelScope.launch(Dispatchers.IO) {
            if (onStart && !prefs.checkUpdatesOnStart) return@launch
            if (force) _updateState.value = UpdateState.Checking
            val askedAt = SystemClock.uptimeMillis()

            val list = UpdateApi.releases()
            // A tap is answered after a second at least: a check that came back at once
            // flashed its spinner too quickly to read as having checked anything.
            if (force) delay(MIN_CHECK_MS - (SystemClock.uptimeMillis() - askedAt))
            if (list == null) {
                // Nothing is stamped on purpose, so the next launch tries again.
                if (force) _updateState.value = UpdateState.Unreachable
                Verbose.flush()
                return@launch
            }
            // The day starts from an answer, not from an attempt.
            val now = System.currentTimeMillis()
            prefs.lastUpdateCheckAt = now
            _lastUpdateCheck.value = now
            _releases.value = list
            _releasesFailed.value = false
            decide(list, currentVersion, prompt = onStart)
            Verbose.flush()
        }

    private fun decide(list: List<Updates.Release>, currentVersion: String, prompt: Boolean) {
        val newest = Updates.newest(list, prefs.updateIncludeBeta)
        newest?.let {
            prefs.lastReleaseTag = it.tag
            prefs.lastReleaseNotes = it.notes
        }
        val offer = Updates.pick(list, currentVersion, prefs.updateIncludeBeta, prefs.skippedUpdates)
        if (offer == null) {
            _updateState.value = UpdateState.UpToDate(newest)
            Verbose.info(R.string.log_update_latest, currentVersion, newest?.tag ?: "-")
            return
        }
        _updateState.value = UpdateState.Available(offer)
        Verbose.ok(
            if (offer.hasApk) R.string.log_update_newer_apk else R.string.log_update_newer_no_apk,
            offer.tag,
            currentVersion,
        )
        if (prompt) _updatePrompt.value = offer
    }

    /** The changelog page asking for the list when no check has fetched it yet. */
    fun loadReleases() = viewModelScope.launch(Dispatchers.IO) {
        _releasesFailed.value = false
        val list = UpdateApi.releases()
        if (list == null) _releasesFailed.value = true else _releases.value = list
        Verbose.flush()
    }

    /** "Not this version." A later release is still offered. */
    fun skipUpdate(release: Updates.Release) {
        prefs.skippedUpdates = prefs.skippedUpdates + release.tag
        _skipped.value = prefs.skippedUpdates
        cancelDownload()
        _updatePrompt.value = null
        _updateState.value = UpdateState.UpToDate(release)
        Verbose.info(R.string.log_update_skipped, release.tag)
        Verbose.flush()
    }

    fun clearSkippedUpdates() {
        prefs.skippedUpdates = emptySet()
        _skipped.value = emptySet()
    }

    sealed interface DownloadState {
        /** The release the download is for; none while idle. */
        val tag: String?

        data object Idle : DownloadState {
            override val tag: String? = null
        }
        data class Downloading(override val tag: String, val fraction: Float) : DownloadState
        data class Ready(override val tag: String, val file: File) : DownloadState
        data class Failed(override val tag: String) : DownloadState
    }

    private val _download = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val download: StateFlow<DownloadState> = _download
    private var downloadJob: Job? = null

    /**
     * Fetches the release's APK into the app's own cache, with the progress on screen, and
     * opens Android's installer on it the moment it is there ([installDownload]). Android
     * still asks before it installs anything.
     */
    fun startDownload(release: Updates.Release) {
        if (_download.value is DownloadState.Downloading) return
        val asset = release.apk ?: run {
            Verbose.fail(R.string.log_update_no_apk, release.tag)
            Verbose.flush()
            _download.value = DownloadState.Failed(release.tag)
            return
        }
        downloadJob = viewModelScope.launch(Dispatchers.IO) {
            _download.value = DownloadState.Downloading(release.tag, 0f)
            val context = getApplication<Application>()
            ApkInstaller.clearOld(context)
            val name = asset.name.replace(UNSAFE_FILE_CHARS, "_").ifBlank { "Riyal.apk" }
            val dest = File(ApkInstaller.updatesDir(context), name)
            val ok = UpdateApi.download(asset, dest) { fraction ->
                _download.value = DownloadState.Downloading(release.tag, fraction)
            }
            _download.value = if (ok) DownloadState.Ready(release.tag, dest) else DownloadState.Failed(release.tag)
            if (ok) withContext(Dispatchers.Main) { installDownload() }
        }
    }

    /**
     * A finished download waiting on Android's "install unknown apps" switch. The switch's
     * screen was opened for it; coming back with the switch on installs it ([resumeInstall]).
     */
    private val _awaitingInstallPermission = MutableStateFlow(false)
    val awaitingInstallPermission: StateFlow<Boolean> = _awaitingInstallPermission

    /**
     * Hands the finished download to Android's installer. Without the "install unknown
     * apps" permission it opens that switch instead, and the install goes on when the
     * user comes back with it on. The dialog closes once the installer is up; Install is
     * offered again only if the installer was backed out of.
     */
    fun installDownload(): InstallResult? {
        val ready = _download.value as? DownloadState.Ready ?: return null
        val result = install(ready.file)
        _awaitingInstallPermission.value = result == InstallResult.NEEDS_PERMISSION
        when (result) {
            InstallResult.NEEDS_PERMISSION -> openInstallPermission()
            InstallResult.STARTED -> _updatePrompt.value = null
            InstallResult.FAILED -> Unit
        }
        return result
    }

    /** Back on screen: if the switch was turned on for a waiting download, install it. */
    fun resumeInstall() {
        if (_awaitingInstallPermission.value && ApkInstaller.canInstall(getApplication())) installDownload()
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _awaitingInstallPermission.value = false
        if (_download.value is DownloadState.Downloading) _download.value = DownloadState.Idle
    }

    enum class InstallResult { STARTED, NEEDS_PERMISSION, FAILED }

    /**
     * Opens Android's installer on a finished download. Without the "install unknown
     * apps" permission it opens nothing and says so, so the caller can take the user to
     * the switch and back.
     */
    fun install(file: File): InstallResult {
        val context = getApplication<Application>()
        if (!ApkInstaller.canInstall(context)) return InstallResult.NEEDS_PERMISSION
        val started = ApkInstaller.install(context, file)
        Verbose.info(if (started) R.string.log_install_opened else R.string.log_install_failed)
        Verbose.flush()
        return if (started) InstallResult.STARTED else InstallResult.FAILED
    }

    fun openInstallPermission() = ApkInstaller.openInstallPermission(getApplication())

    /**
     * Saves a plan as the editor, or a copy of last period's caps, left it: a new one is
     * added, an existing one has its caps replaced. Each cap that changed is logged.
     */
    fun saveBudget(plan: BudgetPlan, copiedFrom: BudgetPlan? = null) =
        viewModelScope.launch(Dispatchers.IO) {
            val before = budgets.value.firstOrNull { plan.id.isNotBlank() && it.id == plan.id }
            if (before == null) {
                store.addBudget(plan.copy(id = BudgetPlan.ID_PREFIX + UUID.randomUUID().toString().take(8)))
            } else {
                store.updateBudget(plan)
            }
            when {
                copiedFrom != null -> Verbose.ok(R.string.log_budget_copied, copiedFrom.label, plan.label)
                before == null -> Verbose.ok(R.string.log_budget_created, plan.label)
            }
            val old = before?.lines.orEmpty()
            plan.lines.forEach { (categoryId, minor) ->
                if (old[categoryId] != minor) {
                    Verbose.info(R.string.log_budget_set, Categories.byId(categoryId).name, minor)
                }
            }
            (old.keys - plan.lines.keys).forEach {
                Verbose.info(R.string.log_budget_removed, Categories.byId(it).name)
            }
            Verbose.flush()
        }

    /** Saves a goal as its editor left it; a new one is given its id. */
    fun saveGoal(goal: Goal) = viewModelScope.launch(Dispatchers.IO) {
        val kept = if (goal.id.isBlank()) goal.copy(id = Goal.ID_PREFIX + UUID.randomUUID().toString().take(8)) else goal
        store.saveGoal(kept)
        Verbose.ok(R.string.log_goal_saved, kept.name, Money.format(kept.targetMinor, kept.currency))
        Verbose.flush()
    }

    fun deleteGoal(id: String) = viewModelScope.launch(Dispatchers.IO) {
        val name = goals.value.firstOrNull { it.id == id }?.name ?: id
        store.deleteGoal(id)
        Verbose.info(R.string.log_goal_deleted, name)
        Verbose.flush()
    }

    fun deleteBudget(id: String) = viewModelScope.launch(Dispatchers.IO) {
        val label = budgets.value.firstOrNull { it.id == id }?.label ?: id
        store.deleteBudget(id)
        Verbose.info(R.string.log_budget_deleted, label)
        Verbose.flush()
    }

    // ─────────────────────────── user edits ───────────────────────────

    fun setCategory(txn: Txn, categoryId: String, alsoRulePattern: String?) =
        viewModelScope.launch(Dispatchers.IO) {
            store.setCategory(txn.id, categoryId)
            Verbose.ok(
                R.string.log_category_set,
                txn.merchant ?: txn.sender,
                Categories.byId(categoryId).name,
            )
            if (!alsoRulePattern.isNullOrBlank()) {
                val changed = store.addRule(UserRule(alsoRulePattern.trim().lowercase(), categoryId))
                Verbose.ok(
                    R.string.log_rule_saved_recat,
                    alsoRulePattern.trim().lowercase(),
                    Categories.byId(categoryId).name,
                    Verbose.count(R.plurals.count_past_transactions, changed),
                )
            }
            Verbose.flush()
        }

    /**
     * Files every record of one merchant, and remembers the answer. The rule is what
     * makes it stick to messages that have not arrived yet; the explicit filing covers
     * the records in front of the user right now, so nothing they just answered for can
     * come back on the next scan.
     *
     * A name marked "ask me every time" is filed just the same and remembered not at
     * all: those records still need a category today, and answering four of them in one
     * tap is worth as much for a person as for a shop. Only the rule is skipped.
     */
    fun fileMerchant(
        group: Stats.MerchantGroup,
        categoryId: String,
        txnIds: Collection<String> = group.txnIds,
    ) =
        viewModelScope.launch(Dispatchers.IO) {
            if (txnIds.isEmpty()) return@launch
            val pattern = UserRule.patternOf(group.merchant)
            val filed = store.setCategories(txnIds, categoryId)
            Verbose.ok(
                R.string.log_filed,
                Verbose.count(R.plurals.count_records, txnIds.size),
                group.merchant,
                Categories.byId(categoryId).name,
            )
            // A rule is a statement about the name, so it may only be saved when the
            // answer was about the name. Picking four of a merchant's six records means
            // the other two are something else - a rule here would file them wrong, and
            // sweep in every future message besides.
            val wholeName = txnIds.toSet().containsAll(group.txnIds)
            when {
                !wholeName -> Verbose.info(
                    R.string.log_no_rule_partial,
                    pattern,
                    txnIds.size,
                    Verbose.count(R.plurals.count_records, group.count),
                )
                pattern in store.askEachTime.value ->
                    Verbose.info(R.string.log_no_rule_ask, pattern)
                else -> {
                    val byRule = store.addRule(UserRule(pattern, categoryId))
                    Verbose.ok(
                        R.string.log_rule_saved_filed,
                        pattern,
                        Categories.byId(categoryId).name,
                        Verbose.count(R.plurals.count_records, filed),
                        byRule,
                    )
                }
            }
            Verbose.flush()
        }

    /**
     * Clears the backlog without answering it. The records stay under the category they
     * fell back to, no rule is saved and nothing is marked as the user's answer, so the
     * next scan puts every one of them back - which is what the screen promises before
     * it does this.
     */
    fun deferAll(txnIds: Collection<String>) = viewModelScope.launch(Dispatchers.IO) {
        val set = store.deferCategory(txnIds)
        Verbose.info(
            R.string.log_left_under_other,
            Verbose.count(R.plurals.count_records, set),
        )
        Verbose.flush()
    }

    /**
     * The period the app is showing, as the filter is the app's one choice of accounts
     * and categories: dates chosen on Home are the dates Analysis and its Places read,
     * and theirs Home's. It lives here rather than in a screen because opening a category
     * destroys that screen's composition, and a rotation or a walk to another tab and
     * back should not quietly return it to this month.
     */
    private val _slice = MutableStateFlow(TimeSlice.thisMonth())
    val slice: StateFlow<TimeSlice> = _slice

    fun setSlice(slice: TimeSlice) {
        _slice.value = slice
    }

    /**
     * Set while Analysis has yet to show what Home's Top spending card asked for:
     * spending, and the overview from its top. The dates and the filter are already
     * the ones Home showed.
     */
    private val _analysisFromHome = MutableStateFlow(false)
    val analysisFromHome: StateFlow<Boolean> = _analysisFromHome

    fun showHomeSpendingInAnalysis() {
        _analysisFromHome.value = true
    }

    fun analysisFromHomeShown() {
        _analysisFromHome.value = false
    }

    val archivedIds = store.archivedIds

    /** Payments the bank took back, by payment id: counted in nothing, shown marked. */
    val reversed = store.reversed

    /**
     * Which accounts and categories the screens show: one choice for Home, Transactions and
     * Analysis alike. Made on any of them, it holds on all of them until cleared - a bank
     * chosen on Home is the bank Transactions lists and Analysis adds up. Empty is all.
     */
    data class RecordFilter(val accounts: Set<String> = emptySet(), val categories: Set<String> = emptySet()) {
        val count: Int get() = accounts.size + categories.size

        /** One account chosen: what the figures narrow to, its transfers in and out included. */
        val oneAccount: String? get() = accounts.singleOrNull()

        fun admits(t: Txn): Boolean =
            (categories.isEmpty() || t.categoryId in categories) && (accounts.isEmpty() || accounts.any(t::touches))

        fun apply(txns: List<Txn>): List<Txn> = if (count == 0) txns else txns.filter(::admits)
    }

    private val _filter = MutableStateFlow(RecordFilter())
    val filter: StateFlow<RecordFilter> = _filter

    init {
        // An account deleted while it was chosen would leave every screen empty, with
        // nothing to say why.
        viewModelScope.launch {
            store.accounts.collect { list ->
                val ids = list.mapTo(HashSet()) { it.id }
                _filter.update { f -> f.copy(accounts = f.accounts.filterTo(HashSet()) { it in ids }) }
            }
        }
    }

    fun toggleFilterAccount(id: String) =
        _filter.update { f -> f.copy(accounts = if (id in f.accounts) f.accounts - id else f.accounts + id) }

    fun toggleFilterCategory(id: String) =
        _filter.update { f -> f.copy(categories = if (id in f.categories) f.categories - id else f.categories + id) }

    fun clearFilter() {
        _filter.value = RecordFilter()
    }

    fun archiveTxn(txn: Txn, archive: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        store.archiveTxn(txn, archive)
        Verbose.info(
            if (archive) R.string.log_archived else R.string.log_unarchived,
            Money.format(txn.amountMinor, txn.currency),
        )
        Verbose.flush()
    }

    /** Records removed and accounts deleted, to be brought back (Settings › Deleted). */
    val bin = store.bin
    val binAccounts = store.binAccounts

    fun restoreRecord(entry: BinRecord) = viewModelScope.launch(Dispatchers.IO) {
        store.restoreRecord(entry)
        Verbose.info(R.string.log_record_restored, Money.format(entry.shown.amountMinor, entry.shown.currency), entry.shown.sender)
        Verbose.flush()
    }

    /**
     * A deleted account back. Deleted with a sender said not to be a bank, the sender is
     * read again too, or the account would never hear from it.
     */
    fun restoreAccount(entry: BinAccount) = viewModelScope.launch(Dispatchers.IO) {
        val senders = entry.account.senderIds.mapTo(HashSet()) { it.trim().lowercase() }
        val wasIgnored = prefs.excludedSenders.any { it.trim().lowercase() in senders }
        if (wasIgnored) {
            prefs.excludedSenders = prefs.excludedSenders.filterNot { it.trim().lowercase() in senders }.toSet()
            refreshSenderLists()
        }
        store.restoreAccount(entry)
        Verbose.info(R.string.log_account_restored, entry.account.displayName)
        Verbose.flush()
        if (wasIgnored) readAgainSoon()
    }

    fun ignoreTxn(txn: Txn) = viewModelScope.launch(Dispatchers.IO) {
        store.ignoreTxn(txn)
        Verbose.info(
            Verbose.str(
                R.string.log_removed,
                Money.format(txn.amountMinor, txn.currency),
                txn.sender,
            ) + if (!txn.manual) Verbose.str(R.string.log_removed_ignored) else ""
        )
        Verbose.flush()
    }

    fun addRule(pattern: String, categoryId: String) = viewModelScope.launch(Dispatchers.IO) {
        val key = UserRule.patternOf(pattern)
        // Reachable now that a keyword can be typed rather than only picked up from a
        // merchant: the store refuses a rule for a name marked "ask me every time", and
        // reporting "rule saved" for one it dropped would be a lie in the log.
        if (key in store.askEachTime.value) {
            Verbose.info(R.string.log_no_rule_ask_short, key)
            Verbose.flush()
            return@launch
        }
        val changed = store.addRule(UserRule(key, categoryId))
        Verbose.ok(
            R.string.log_rule_saved_recat,
            key,
            Categories.byId(categoryId).name,
            Verbose.count(R.plurals.count_transactions, changed),
        )
        Verbose.flush()
    }

    fun removeRule(pattern: String) = viewModelScope.launch(Dispatchers.IO) {
        val changed = store.removeRule(pattern)
        Verbose.info(
            Verbose.str(R.string.log_rule_removed, pattern) +
                if (changed > 0) {
                    Verbose.str(
                        R.string.log_rule_removed_undone,
                        Verbose.count(R.plurals.count_records, changed),
                    )
                } else {
                    ""
                }
        )
        Verbose.flush()
    }

    /**
     * Marks a counterparty as one to be asked about every time, or lets it be
     * remembered again. Marking is also an undo: whatever rule was already saved for
     * that name goes with it, along with the filings it made.
     */
    fun setAskEachTime(merchant: String, on: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        val pattern = UserRule.patternOf(merchant)
        if (pattern.isBlank()) return@launch
        val undone = store.setAskEachTime(pattern, on)
        Verbose.info(
            if (on) {
                Verbose.str(R.string.log_ask_each_on, pattern) +
                    if (undone > 0) {
                        Verbose.str(
                            R.string.log_ask_each_undone,
                            Verbose.count(R.plurals.count_records, undone),
                        )
                    } else {
                        ""
                    }
            } else {
                Verbose.str(R.string.log_ask_each_off, pattern)
            }
        )
        Verbose.flush()
    }

    // ─────────────────────────── custom categories ───────────────────────────

    val categories = store.categories

    fun addCategory(name: String, income: Boolean, color: Int, icon: String) = viewModelScope.launch(Dispatchers.IO) {
        store.addCategory(name.trim(), income, color, icon)
        Verbose.ok(
            R.string.log_category_added,
            name.trim(),
            Verbose.str(if (income) R.string.log_word_in else R.string.log_word_out),
        )
        Verbose.flush()
    }

    fun updateCategory(id: String, name: String, color: Int, icon: String) = viewModelScope.launch(Dispatchers.IO) {
        store.updateCategory(id, name.trim(), color, icon)
        Verbose.info(R.string.log_category_updated, name.trim())
        Verbose.flush()
    }

    fun deleteCategory(id: String) = viewModelScope.launch(Dispatchers.IO) {
        val name = Categories.byId(id).name
        store.deleteCategory(id)
        Verbose.info(R.string.log_category_deleted, name)
        Verbose.flush()
    }

    // ─────────────────────────── review ───────────────────────────

    fun dismissReview(item: ReviewItem, alsoSimilar: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        val extra = store.dismissReview(item, smart = alsoSimilar)
        Verbose.info(
            Verbose.str(R.string.log_review_dismissed, item.sender, reasonText(item.reason)) +
                if (alsoSimilar) {
                    Verbose.str(
                        R.string.log_review_dismissed_smart,
                        Verbose.count(R.plurals.count_similar_messages, extra),
                    )
                } else {
                    ""
                }
        )
        Verbose.flush()
    }

    fun restoreReview(item: ReviewItem) = viewModelScope.launch(Dispatchers.IO) {
        val extra = store.restoreReview(item)
        Verbose.info(
            Verbose.str(R.string.log_review_restored) +
                if (extra > 0) {
                    Verbose.str(
                        R.string.log_review_restored_extra,
                        Verbose.count(R.plurals.count_similar_messages, extra),
                    )
                } else {
                    ""
                }
        )
        Verbose.flush()
    }

    fun resolveReview(
        item: ReviewItem,
        amountMinor: Long,
        currency: String,
        type: TxnType,
        merchant: String?,
        categoryId: String,
        fromAccountId: String?,
        toAccountId: String?,
        learnSimilar: Boolean = true,
    ) = viewModelScope.launch(Dispatchers.IO) {
        val counted = countedIn(amountMinor, currency, if (type == TxnType.INCOME) toAccountId else fromAccountId)
        val txn = Txn(
            id = "man-${item.id}",
            atMillis = item.atMillis,
            amountMinor = counted.amountMinor,
            currency = counted.currency,
            originalAmountMinor = counted.originalAmountMinor,
            originalCurrency = counted.originalCurrency,
            type = type,
            fromAccountId = fromAccountId,
            toAccountId = toAccountId,
            merchant = merchant,
            sender = item.sender,
            body = item.body,
            categoryId = categoryId,
            categorySource = "user",
            confidence = 100,
            manual = true,
        )
        store.resolveReview(item.id, txn, learn = learnSimilar)
        Verbose.ok(
            Verbose.str(
                R.string.log_review_resolved,
                Money.format(amountMinor, currency),
                Categories.byId(categoryId).name,
            ) + if (learnSimilar) Verbose.str(R.string.log_review_resolved_learn) else ""
        )
        Verbose.flush()
    }

    // ─────────────────────────── setup ───────────────────────────

    /**
     * The setup's steps: read the inbox, check the banks and accounts it found, answer a
     * few questions about how their messages were read, done.
     */
    enum class SetupStep { READING, ACCOUNTS, QUESTIONS, DONE }

    /** One question: a real message, and what the app made of it. */
    data class SetupQuestion(
        val key: String,
        val sender: String,
        val body: String,
        val atMillis: Long,
        val guess: MessageKind,
        /** The record the message became, when it became one. */
        val txn: Txn?,
        val amountMinor: Long?,
        val currency: String?,
        /** Other messages of the same kind, which the answer decides as well. */
        val similar: Int,
    )

    private val _setupStep = MutableStateFlow(SetupStep.READING)
    val setupStep: StateFlow<SetupStep> = _setupStep

    private val _setupQuestion = MutableStateFlow<SetupQuestion?>(null)
    val setupQuestion: StateFlow<SetupQuestion?> = _setupQuestion

    private val _setupProgress = MutableStateFlow(0f)
    val setupProgress: StateFlow<Float> = _setupProgress

    private val _questionsLeft = MutableStateFlow(0)
    val questionsLeft: StateFlow<Int> = _questionsLeft

    private val _questionsAsked = MutableStateFlow(0)
    val questionsAsked: StateFlow<Int> = _questionsAsked

    private val _taughtCount = MutableStateFlow(0)
    val taughtCount: StateFlow<Int> = _taughtCount

    private var tutor: Tutor? = null
    private var setupJob: Job? = null

    /** One answered question, kept so the user can step back to it and change it. */
    data class SetupAnswer(
        val question: SetupQuestion,
        val kind: MessageKind,
        /** The category the record was filed under, for money in or out. */
        val categoryId: String?,
        /** "Yes", as asked. */
        val confirmed: Boolean,
    )

    // The tutor is rebuilt from these whenever an earlier answer changes: replaying the
    // answers in order gives exactly the state they would have produced.
    private var tutorCandidates: List<Tutor.Candidate> = emptyList()
    private var tutorRight = 0
    private var tutorWrong = 0
    private val setupAnswers = ArrayList<SetupAnswer>()

    /** Which answer is on screen; [setupAnswers]' size when it is a question not yet asked. */
    private var setupCursor = 0

    private val _setupAnswer = MutableStateFlow<SetupAnswer?>(null)

    /** What was answered for the question on screen, when the user stepped back to it. */
    val setupAnswer: StateFlow<SetupAnswer?> = _setupAnswer

    private val _canStepBack = MutableStateFlow(false)
    val canStepBack: StateFlow<Boolean> = _canStepBack

    /**
     * Whether a setup has been started in this process. A page restored after the
     * system reclaimed the app has a fresh view model with nothing under way, and has
     * to start again rather than wait on a read that is not happening.
     */
    val setupActive: Boolean get() = setupJob != null

    /** Whether the setup should be offered on Home: never finished, and messages can be read. */
    private val _setupDone = MutableStateFlow(prefs.setupDone)
    val setupDone: StateFlow<Boolean> = _setupDone

    /**
     * Starts the setup from the top: a full read of the inbox, so the accounts and the
     * questions are about everything, not only what arrived since the last scan.
     */
    fun startSetup() {
        setupJob?.cancel()
        tutor = null
        setupAnswers.clear()
        setupCursor = 0
        _setupAnswer.value = null
        _setupQuestion.value = null
        _taughtCount.value = 0
        _setupStep.value = SetupStep.READING
        setupJob = viewModelScope.launch {
            // Whatever scan is already running finishes first; then the full one.
            scanState.first { it !is ScanState.Running }
            startScan(showSheet = false, full = true)
            scanState.first { it !is ScanState.Running }
            _setupStep.value = SetupStep.ACCOUNTS
        }
    }

    /** The accounts step's "this is right": the questions come next. */
    fun confirmSetupAccounts() {
        confirmAccounts()
        val labels = store.labels.value
        val candidates = store.templates.value
            .filter { it.key !in labels && it.guess != null && it.count > 0 }
            .map {
                // A bank's codes and offers are often its most frequent message, but a
                // misreading there costs no money; the questions start with what does.
                val weight = if (it.guess == MessageKind.NONE) (it.count / 4).coerceAtLeast(1) else it.count
                Tutor.Candidate(it.key, it.sender, weight, it.confidence)
            }
        tutorCandidates = candidates
        tutorRight = prefs.teachRight
        tutorWrong = prefs.teachWrong
        setupAnswers.clear()
        setupCursor = 0
        tutor = Tutor(candidates, tutorRight, tutorWrong)
        _setupStep.value = SetupStep.QUESTIONS
        showSetupQuestion()
    }

    /** Back to the question before the one on screen, with its answer, to change it. */
    fun stepBackSetup() {
        if (setupCursor == 0) return
        setupCursor--
        showSetupQuestion()
    }

    private fun showSetupQuestion() {
        val t = tutor ?: return
        _setupProgress.value = t.progress
        _questionsAsked.value = setupCursor
        _canStepBack.value = setupCursor > 0
        if (setupCursor < setupAnswers.size) {
            val earlier = setupAnswers[setupCursor]
            _setupAnswer.value = earlier
            _setupQuestion.value = earlier.question
            _questionsLeft.value = t.questionsLeft() + (setupAnswers.size - setupCursor)
            return
        }
        _setupAnswer.value = null
        val next = t.next()
        if (next == null) {
            finishSetup()
            return
        }
        _questionsLeft.value = t.questionsLeft()
        val stat = store.templates.value.first { it.key == next.key }
        val txn = txns.value.firstOrNull { it.id == stat.sampleId || stat.sampleId in it.legIds }
        val review = reviews.value.firstOrNull { it.id == stat.sampleId }
        _setupQuestion.value = SetupQuestion(
            key = stat.key,
            sender = stat.sender,
            body = stat.sampleBody,
            atMillis = stat.sampleAt,
            guess = stat.guess ?: MessageKind.OUT,
            txn = txn,
            amountMinor = txn?.amountMinor ?: review?.amountMinor,
            currency = txn?.currency ?: review?.currency,
            similar = (stat.count - 1).coerceAtLeast(0),
        )
    }

    /**
     * An answer. "Right" confirms the reading - and the category, which is then
     * remembered for the shop. "Wrong" carries what it actually was: usually the same
     * kind in another category, sometimes another kind altogether. Either way the answer
     * is about the whole template, so every message written like this one is read that
     * way from now on.
     *
     * Only a wrong kind counts against the reading. A category is about the shop, not
     * about how the bank's message was read, so fixing one confirms the reading as much
     * as a "yes" does - and shouldn't buy more questions.
     *
     * Answering a question the user stepped back to replaces its answer and moves on to
     * the one after it.
     */
    fun answerSetup(right: Boolean, kind: MessageKind? = null, categoryId: String? = null) {
        val q = _setupQuestion.value ?: return
        if (tutor == null) return
        val taught = if (right) q.guess else kind ?: q.guess
        val answer = SetupAnswer(
            question = q,
            kind = taught,
            categoryId = if (right) q.txn?.categoryId else categoryId,
            confirmed = right,
        )
        if (setupCursor < setupAnswers.size) setupAnswers[setupCursor] = answer else setupAnswers += answer
        setupCursor++
        val t = Tutor(tutorCandidates, tutorRight, tutorWrong)
        setupAnswers.forEach { t.answer(it.question.key, wasRight = it.kind == it.question.guess) }
        tutor = t
        prefs.teachRight = t.right
        prefs.teachWrong = t.wrong
        _taughtCount.value = setupAnswers.size
        viewModelScope.launch(Dispatchers.IO) {
            store.setLabel(q.key, taught)
            Verbose.ok(
                R.string.log_taught,
                q.sender,
                Verbose.str(
                    when (taught) {
                        MessageKind.OUT -> R.string.log_word_out
                        MessageKind.IN -> R.string.log_word_in
                        MessageKind.TRANSFER -> R.string.label_transfer
                        MessageKind.NONE -> R.string.kind_none
                    }
                ),
                q.similar,
            )
            val txn = q.txn
            val merchant = txn?.merchant?.takeIf { it.isNotBlank() }
            val confirmed = answer.categoryId
            if (txn != null && confirmed != null && taught.direction != null &&
                !(right && confirmed == Categories.defaultFor(txn.type))
            ) {
                // The category answer is about the shop, so it is remembered as one.
                setCategory(txn, confirmed, merchant?.takeIf { prefs.smartRules })
            }
            Verbose.flush()
        }
        showSetupQuestion()
    }

    /**
     * Ends the setup, early or not. What was taught applies from the next read of the
     * inbox, so one is started now rather than left for the next launch.
     */
    fun finishSetup() {
        prefs.setupDone = true
        _setupDone.value = true
        _setupQuestion.value = null
        _setupAnswer.value = null
        _canStepBack.value = false
        _setupStep.value = SetupStep.DONE
        if (_taughtCount.value > 0) startScan(showSheet = false, full = true)
    }

    /**
     * The user says a sender is not their bank: it is never read again, and the accounts
     * that were made from its messages go with it.
     */
    fun excludeSender(sender: String) = viewModelScope.launch(Dispatchers.IO) {
        val key = sender.trim().lowercase()
        prefs.excludedSenders = prefs.excludedSenders + sender.trim()
        prefs.senderAllowlist = prefs.senderAllowlist.filterNot { it.trim().lowercase() == key }.toSet()
        refreshSenderLists()
        accounts.value.filter { a -> a.senderIds.any { it.trim().lowercase() == key } }
            .forEach { store.deleteAccount(it.id) }
        Verbose.info(R.string.log_sender_excluded, sender)
        Verbose.flush()
    }

    /** A bank the first read missed: its messages are read from now on. */
    fun includeSender(sender: String) {
        val key = sender.trim().lowercase()
        prefs.excludedSenders = prefs.excludedSenders.filterNot { it.trim().lowercase() == key }.toSet()
        prefs.senderAllowlist = prefs.senderAllowlist + sender.trim()
        refreshSenderLists()
        Verbose.info(R.string.log_sender_included, sender)
        Verbose.flush()
    }

    // ─────────────────────────── lists ───────────────────────────

    /** Senders the user ignored, and those they asked to be read: Settings › Lists. */
    private val _ignoredSenders = MutableStateFlow(prefs.excludedSenders)
    val ignoredSenders: StateFlow<Set<String>> = _ignoredSenders

    private val _addedSenders = MutableStateFlow(prefs.senderAllowlist)
    val addedSenders: StateFlow<Set<String>> = _addedSenders

    val labels = store.labels
    val templates = store.templates
    val muted = store.muted

    /**
     * Senders the gate leaves out whose messages look like a bank's or a wallet's
     * ([MoneySenders]), the strongest evidence first: Home, the setup and Lists ask about
     * them. Gone once the user has read, ignored or added the sender.
     */
    val moneySenders: StateFlow<List<SenderEvidence>> =
        combine(store.senderEvidence, _ignoredSenders, _addedSenders, store.accounts) { evidence, ignored, added, accounts ->
            evidence.filter { e ->
                e.looksLikeMoney && SenderLists.statusOf(e.sender, accounts, ignored, added) == SenderLists.Status.LEFT_OUT
            }.sortedWith(compareByDescending<SenderEvidence> { it.proofs }.thenByDescending { it.withBalance })
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private fun refreshSenderLists() {
        _ignoredSenders.value = prefs.excludedSenders
        _addedSenders.value = prefs.senderAllowlist
    }

    private var readAgain: Job? = null

    /**
     * A list changed what is read: the inbox is read again once the changes settle, so
     * a few quick ones cost one read. Changing them is in the scan's fingerprint, so
     * that read is a full one.
     */
    private fun readAgainSoon() {
        readAgain?.cancel()
        readAgain = viewModelScope.launch {
            delay(READ_AGAIN_AFTER_MS)
            scanState.first { it !is ScanState.Running }
            startScan(showSheet = false)
        }
    }

    /** Settings › Lists: never read [sender] again; its accounts go with it. */
    fun ignoreSender(sender: String) {
        excludeSender(sender)
        readAgainSoon()
    }

    /** Settings › Lists: read [sender], ignored or not a bank. */
    fun readSender(sender: String) {
        val key = sender.trim().lowercase()
        prefs.excludedSenders = prefs.excludedSenders.filterNot { it.trim().lowercase() == key }.toSet()
        if (!Banks.looksLikeBank(sender) && !AccountDiscovery.isKnownSender(accounts.value, sender)) {
            prefs.senderAllowlist = prefs.senderAllowlist + sender.trim()
        }
        refreshSenderLists()
        Verbose.info(R.string.log_sender_included, sender)
        Verbose.flush()
        readAgainSoon()
    }

    /** Settings › Lists: no longer ignored, so read or left out as the gate decides. */
    fun restoreSender(sender: String) {
        val key = sender.trim().lowercase()
        prefs.excludedSenders = prefs.excludedSenders.filterNot { it.trim().lowercase() == key }.toSet()
        refreshSenderLists()
        Verbose.info(R.string.log_sender_restored, sender)
        Verbose.flush()
        readAgainSoon()
    }

    /** Settings › Lists: back to what the gate decides by itself - not read, not a bank. */
    fun leaveOutSender(sender: String) {
        val key = sender.trim().lowercase()
        prefs.excludedSenders = prefs.excludedSenders.filterNot { it.trim().lowercase() == key }.toSet()
        prefs.senderAllowlist = prefs.senderAllowlist.filterNot { it.trim().lowercase() == key }.toSet()
        refreshSenderLists()
        Verbose.info(R.string.log_sender_left_out, sender)
        Verbose.flush()
        readAgainSoon()
    }

    /** Settings › Lists: forget what was taught about a kind of message. */
    fun forgetTaught(key: String) = viewModelScope.launch(Dispatchers.IO) {
        store.clearLabel(key)
        Verbose.info(R.string.log_taught_forgotten, key.substringBefore('|'))
        Verbose.flush()
        readAgainSoon()
    }

    /** Settings › Lists: a kind of message dismissed for good comes back to Review. */
    fun undismissKind(kind: MutedTemplate) = viewModelScope.launch(Dispatchers.IO) {
        val back = store.unmute(kind.template)
        Verbose.info(R.string.log_kind_undismissed, kind.sender, back)
        Verbose.flush()
    }

    /** The setup's accounts step after a sender was added: read again, then back here. */
    fun rereadForSetup() {
        setupJob?.cancel()
        _setupStep.value = SetupStep.READING
        setupJob = viewModelScope.launch {
            scanState.first { it !is ScanState.Running }
            startScan(showSheet = false, full = true)
            scanState.first { it !is ScanState.Running }
            _setupStep.value = SetupStep.ACCOUNTS
        }
    }

    /**
     * Review's "this is money out" outside the setup: the same lesson, about the whole
     * template, and a read of the inbox so every message like it is answered at once.
     */
    /**
     * What a kind of message is, answered in Review, and - for a sender that holds none of
     * the user's accounts - which account its money moved in ([accountId]); null leaves
     * the scan to give the sender an account of its own, as it would anyway.
     */
    fun teach(
        item: ReviewItem,
        kind: MessageKind,
        accountId: String? = null,
        fields: TemplateFields? = null,
    ) = viewModelScope.launch(Dispatchers.IO) {
        // Where its facts sit first, so the reading the label brings uses them.
        if (fields != null) store.setFields(Skeleton.of(item.sender, item.body), fields.taughtNow())
        store.setLabel(Skeleton.of(item.sender, item.body), kind, accountId)
        Verbose.ok(
            R.string.log_taught,
            item.sender,
            Verbose.str(
                when (kind) {
                    MessageKind.OUT -> R.string.log_word_out
                    MessageKind.IN -> R.string.log_word_in
                    MessageKind.TRANSFER -> R.string.label_transfer
                    MessageKind.NONE -> R.string.kind_none
                }
            ),
            0,
        )
        accountId?.let { id ->
            Verbose.ok(R.string.log_taught_account, accounts.value.firstOrNull { it.id == id }?.displayName ?: id)
        }
        Verbose.flush()
        startScan(showSheet = false, full = true)
    }

    /** What a kind of message was taught before an answer about it: Undo puts it back. */
    data class Taught(val label: TemplateLabel?, val fields: TemplateFields?)

    fun taughtAbout(item: ReviewItem): Taught {
        val key = Skeleton.of(item.sender, item.body)
        return Taught(store.labels.value[key], store.fields.value[key])
    }

    /**
     * Undo of an answer in Review: its kind goes back to what it was taught before, and the
     * inbox is read again with that - once the answer's own reading is done, which may
     * still be running.
     */
    fun untaught(item: ReviewItem, before: Taught) = viewModelScope.launch(Dispatchers.IO) {
        val key = Skeleton.of(item.sender, item.body)
        before.label?.let { store.setLabel(key, it.kind, it.accountId) } ?: store.clearLabel(key)
        before.fields?.let { store.setFields(key, it) } ?: store.clearFields(key)
        Verbose.info(R.string.log_taught_undone, item.sender)
        Verbose.flush()
        scanState.first { it !is ScanState.Running }
        startScan(showSheet = false, full = true)
    }

    /** Undo of a record added by hand in Review: the record goes, and its message waits again. */
    fun unresolveReview(item: ReviewItem) = viewModelScope.launch(Dispatchers.IO) {
        store.unresolveReview(item.id, "man-${item.id}")
        Verbose.info(R.string.log_review_unresolved, item.sender)
        Verbose.flush()
    }

    /**
     * The user showed where messages like [body] from [sender] keep their facts: which
     * amount moved, the balance after it, the shop. Every message of the kind is read
     * again with it.
     */
    fun teachReading(sender: String, body: String, fields: TemplateFields) = viewModelScope.launch(Dispatchers.IO) {
        store.setFields(Skeleton.of(sender, body), fields.taughtNow())
        Verbose.ok(R.string.log_reading_taught, sender)
        Verbose.flush()
        startScan(showSheet = false, full = true)
    }

    private fun TemplateFields.taughtNow() = copy(taught = true, atMillis = System.currentTimeMillis())

    fun addManual(
        amountMinor: Long,
        currency: String,
        type: TxnType,
        merchant: String?,
        categoryId: String,
        fromAccountId: String?,
        toAccountId: String?,
        atMillis: Long = System.currentTimeMillis(),
    ) = viewModelScope.launch(Dispatchers.IO) {
        val counted = countedIn(amountMinor, currency, if (type == TxnType.INCOME) toAccountId else fromAccountId)
        val txn = Txn(
            id = "man-${UUID.randomUUID().toString().take(8)}",
            atMillis = atMillis,
            amountMinor = counted.amountMinor,
            currency = counted.currency,
            originalAmountMinor = counted.originalAmountMinor,
            originalCurrency = counted.originalCurrency,
            type = type,
            fromAccountId = fromAccountId,
            toAccountId = toAccountId,
            merchant = merchant,
            sender = getApplication<Application>().getString(R.string.manual_entry_sender),
            body = getApplication<Application>().getString(R.string.manual_entry_body),
            categoryId = categoryId,
            categorySource = "user",
            confidence = 100,
            manual = true,
        )
        store.addManual(txn)
        Verbose.ok(
            R.string.log_manual_added,
            Money.format(amountMinor, currency),
            Categories.byId(categoryId).name,
        )
        Verbose.flush()
    }

    /** An amount as a record counts it, and what it was charged in when that differs. */
    private data class Counted(
        val amountMinor: Long,
        val currency: String,
        val originalAmountMinor: Long? = null,
        val originalCurrency: String? = null,
    )

    /**
     * A hand-entered amount is converted exactly as a scanned one is: into the currency
     * of the account it touches, or the app's own when it touches none.
     */
    private fun countedIn(amountMinor: Long, currency: String, accountId: String?): Counted {
        val home = accounts.value.firstOrNull { it.id == accountId }?.currency ?: prefs.defaultCurrency
        if (currency == home) return Counted(amountMinor, currency)
        val converted = Currencies.convert(amountMinor, currency, home) ?: return Counted(amountMinor, currency)
        return Counted(converted, home, amountMinor, currency)
    }

    // ─────────────────────────── currency ───────────────────────────

    private val _defaultCurrency = MutableStateFlow(prefs.defaultCurrency)
    val defaultCurrency: StateFlow<String> = _defaultCurrency

    fun setDefaultCurrency(code: String) {
        if (code == prefs.defaultCurrency) return
        prefs.defaultCurrency = code
        _defaultCurrency.value = code
        Verbose.info(Verbose.str(R.string.log_setting_changed, Verbose.str(R.string.log_note_currency, code)))
        Verbose.flush()
    }

    private val _fxOverrides = MutableStateFlow(Currencies.decode(prefs.fxRates))
    val fxOverrides: StateFlow<Map<String, BigDecimal>> = _fxOverrides

    /**
     * Corrects one floating rate, as rials per unit; null goes back to the built-in one.
     * Converted records were worked out at the old rate, so the next scan re-reads the
     * inbox - the rates are part of the scan's fingerprint.
     */
    fun setRate(code: String, omrPerUnit: BigDecimal?) {
        val next = _fxOverrides.value.toMutableMap().apply {
            if (omrPerUnit == null || omrPerUnit.signum() <= 0) remove(code) else put(code, omrPerUnit)
        }
        prefs.fxRates = Currencies.encode(next)
        Currencies.setOverrides(next)
        _fxOverrides.value = next
        Verbose.info(R.string.log_rate_changed, code, omrPerUnit?.toPlainString() ?: "-")
        Verbose.flush()
    }

    /**
     * Deletes everything and starts over: the records, what was learned, and the settings
     * with them, down to having been welcomed. [then] runs on the main thread once it is
     * all gone; that is where the app is sent back to the welcome, as on a first run.
     */
    fun wipeAll(then: () -> Unit = {}) = viewModelScope.launch(Dispatchers.IO) {
        setupJob?.cancel()
        setupJob = null
        store.wipe()
        prefs.wipe()
        // The view model outlives the wipe, so everything it keeps from the settings is
        // read again from settings that are now the defaults.
        _budgetsOn.value = prefs.budgetsEnabled
        _goalsOn.value = prefs.goalsEnabled
        _autoConfirmOn.value = prefs.autoConfirmTransfers
        store.setAutoConfirmTransfers(prefs.autoConfirmTransfers)
        _accountsConfirmed.value = prefs.accountsConfirmed
        _setupDone.value = prefs.setupDone
        _defaultCurrency.value = prefs.defaultCurrency
        _fxOverrides.value = emptyMap()
        Currencies.setOverrides(emptyMap())
        _checkOnStart.value = prefs.checkUpdatesOnStart
        _includeBeta.value = prefs.updateIncludeBeta
        _skipped.value = prefs.skippedUpdates
        _lastUpdateCheck.value = prefs.lastUpdateCheckAt
        refreshSenderLists()
        Verbose.info(R.string.log_wiped)
        Verbose.flush()
        withContext(Dispatchers.Main) { then() }
    }

    fun exportCsv(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        try {
            val list = txns.value
            val accountsById = accounts.value.associateBy { it.id }
            fun accountName(id: String?) = id?.let { accountsById[it]?.displayName ?: it } ?: ""
            getApplication<Application>().contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { w ->
                w.appendLine(
                    "id,datetime,type,amount,currency,from_account,to_account,merchant," +
                        "category,sender,description,confidence,manual,charged_amount,charged_currency"
                )
                val fmt = DateTimeFormatter.ISO_LOCAL_DATE_TIME
                for (t in list) {
                    val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(t.atMillis), ZoneId.systemDefault()).format(fmt)
                    w.appendLine(
                        listOf(
                            t.id, dt, t.type.name,
                            Money.toMajor(t.amountMinor, t.currency).toPlainString(), t.currency,
                            csv(accountName(t.fromAccountId)), csv(accountName(t.toAccountId)),
                            csv(t.merchant ?: ""), csv(Categories.byId(t.categoryId).name),
                            csv(t.sender), csv(t.body), t.confidence.toString(), t.manual.toString(),
                            t.originalAmountMinor?.let { minor ->
                                Money.toMajor(minor, t.originalCurrency!!).toPlainString()
                            }.orEmpty(),
                            t.originalCurrency.orEmpty(),
                        ).joinToString(",")
                    )
                }
            }
            Verbose.ok(
                R.string.log_exported,
                Verbose.count(R.plurals.count_transactions, list.size),
            )
        } catch (e: Exception) {
            Verbose.fail(R.string.log_export_failed, e.message)
        }
        Verbose.flush()
    }

    /** What Settings' backup saves, chosen in its dialog before the file is picked. */
    var backupParts: Set<Backup.Part> = Backup.Part.entries.toSet()

    /** The settings that travel with a backup's parts. */
    private fun backupSettings(): JSONObject = JSONObject()
        .put(Backup.IGNORED_SENDERS, JSONArray(prefs.excludedSenders.toList()))
        .put(Backup.ADDED_SENDERS, JSONArray(prefs.senderAllowlist.toList()))
        .put(Backup.BUDGETS_ON, prefs.budgetsEnabled)
        .put(Backup.GOALS_ON, prefs.goalsEnabled)

    private fun partsText(parts: Set<Backup.Part>): String =
        Backup.Part.entries.filter { it in parts }.joinToString(", ") { Verbose.str(it.label) }

    fun backup(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        val withMessages = prefs.backupIncludeMessages
        val parts = backupParts
        try {
            val json = Backup.write(store.fileJson(), backupSettings(), parts, withMessages)
            getApplication<Application>().contentResolver.openOutputStream(uri)
                ?.bufferedWriter()?.use { it.write(json) }
            Verbose.ok(
                if (withMessages) R.string.log_backup_saved else R.string.log_backup_saved_bare,
                partsText(parts),
            )
        } catch (e: Exception) {
            Verbose.fail(R.string.log_backup_failed, e.message)
        }
        Verbose.flush()
    }

    /** A backup picked to import from, and what is in it, waiting for the user to choose. */
    data class ImportOffer(val json: String, val contents: Map<Backup.Part, Int>)

    private val _importOffer = MutableStateFlow<ImportOffer?>(null)
    val importOffer: StateFlow<ImportOffer?> = _importOffer

    /** Reads a backup and offers what is in it; nothing changes until the user chooses. */
    fun openImport(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        try {
            val json = getApplication<Application>().contentResolver.openInputStream(uri)
                ?.bufferedReader()?.use { it.readText() }
            when {
                json.isNullOrBlank() -> Verbose.fail(R.string.log_restore_empty)
                !store.canImport(json) -> Unit
                else -> {
                    val contents = Backup.contents(json)
                    if (contents.isEmpty()) Verbose.fail(R.string.log_import_nothing)
                    else _importOffer.value = ImportOffer(json, contents)
                }
            }
        } catch (e: Exception) {
            Verbose.fail(R.string.log_restore_unreadable, e.message)
        }
        Verbose.flush()
    }

    fun dismissImport() {
        _importOffer.value = null
        Verbose.info(R.string.log_restore_cancelled)
        Verbose.flush()
    }

    /** Brings the chosen [parts] of the offered backup in. */
    fun importParts(parts: Set<Backup.Part>) = viewModelScope.launch(Dispatchers.IO) {
        val offer = _importOffer.value ?: return@launch
        _importOffer.value = null
        val after = try {
            store.importFrom(offer.json, parts, backupSettings())
        } catch (e: Exception) {
            Verbose.fail(R.string.log_restore_unreadable, e.message)
            null
        }
        if (after == null) {
            Verbose.flush()
            return@launch
        }
        fun strings(key: String): Set<String>? = after.optJSONArray(key)?.let { a ->
            (0 until a.length()).mapNotNull { a.optString(it).takeIf { s -> s.isNotBlank() } }.toSet()
        }
        strings(Backup.IGNORED_SENDERS)?.let { prefs.excludedSenders = it }
        strings(Backup.ADDED_SENDERS)?.let { prefs.senderAllowlist = it }
        if (after.has(Backup.BUDGETS_ON)) {
            prefs.budgetsEnabled = after.getBoolean(Backup.BUDGETS_ON)
            _budgetsOn.value = prefs.budgetsEnabled
        }
        if (after.has(Backup.GOALS_ON)) {
            prefs.goalsEnabled = after.getBoolean(Backup.GOALS_ON)
            _goalsOn.value = prefs.goalsEnabled
        }
        refreshSenderLists()
        _accountsConfirmed.value = prefs.accountsConfirmed
        Verbose.ok(R.string.log_import_done, partsText(parts))
        Verbose.flush()
        // Taught kinds and ignored senders change how the inbox reads.
        if (Backup.Part.LISTS in parts) readAgainSoon()
    }

    private fun csv(s: String) = "\"" + s.replace("\"", "\"\"") + "\""

    private companion object {
        val UNSAFE_FILE_CHARS = Regex("[^A-Za-z0-9._-]")

        /** The shortest a check someone asked for shows that it is checking. */
        const val MIN_CHECK_MS = 1_000L

        /** How long Lists waits for more changes before reading the inbox again. */
        const val READ_AGAIN_AFTER_MS = 1_500L

        /** The least time between two steps of a scan's progress being shown. */
        const val PROGRESS_EVERY_MS = 150L
    }
}
