@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.alyaqdhan.riyal.ui.screens

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.FilledTonalButton
import com.alyaqdhan.riyal.ui.compose.SearchTitle
import com.alyaqdhan.riyal.data.Stats
import com.alyaqdhan.riyal.data.SenderLists
import com.alyaqdhan.riyal.ui.compose.moneyEvidence
import com.alyaqdhan.riyal.data.Banks
import androidx.compose.foundation.lazy.rememberLazyListState
import com.alyaqdhan.riyal.ui.compose.ScrollThumb
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.animateFloatingActionButton
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alyaqdhan.riyal.R
import com.alyaqdhan.riyal.core.Dates
import com.alyaqdhan.riyal.data.Account
import com.alyaqdhan.riyal.data.Categories
import com.alyaqdhan.riyal.data.MessageKind
import com.alyaqdhan.riyal.data.TxnType
import com.alyaqdhan.riyal.ui.MainViewModel
import com.alyaqdhan.riyal.ui.MainViewModel.SetupStep
import com.alyaqdhan.riyal.ui.compose.popIn
import com.alyaqdhan.riyal.ui.compose.rememberDialogPop
import com.alyaqdhan.riyal.ui.compose.ConfirmDeleteButton
import com.alyaqdhan.riyal.ui.compose.CategoryChips
import com.alyaqdhan.riyal.ui.compose.CategoryIcon
import com.alyaqdhan.riyal.ui.compose.FlatBar
import com.alyaqdhan.riyal.ui.compose.ScanBar
import com.alyaqdhan.riyal.ui.compose.FlatWheel
import com.alyaqdhan.riyal.ui.compose.MoneySign
import com.alyaqdhan.riyal.ui.compose.MoneyText
import com.alyaqdhan.riyal.ui.compose.counted
import com.alyaqdhan.riyal.ui.compose.iconFor
import com.alyaqdhan.riyal.ui.compose.labelFor
import com.alyaqdhan.riyal.ui.compose.rememberCategoryOrder
import com.alyaqdhan.riyal.ui.compose.unmasked
import com.alyaqdhan.riyal.ui.theme.successColor
import java.time.Instant
import java.time.ZoneId

/**
 * Teaching Riyal how the user's banks write, in three steps: read the inbox, check the
 * banks and accounts it found, then confirm or correct a few messages. Each answer is
 * about every message written the same way, and the questions stop as soon as the
 * answers say the reading can be trusted - so a user whose banks it reads well is done
 * in a handful of taps, and one whose banks it misreads is asked until it reads them
 * right.
 */
@Composable
fun SetupScreen(vm: MainViewModel, onFinished: () -> Unit) {
    val step by vm.setupStep.collectAsState()
    var started by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!started || !vm.setupActive) {
            started = true
            vm.startSetup()
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.setup_title)) },
                subtitle = {
                    val index = when (step) {
                        SetupStep.READING, SetupStep.ACCOUNTS -> 1
                        SetupStep.QUESTIONS -> 2
                        SetupStep.DONE -> 3
                    }
                    Text(stringResource(R.string.setup_step_of, index, 3))
                },
                // The inbox is read and the accounts checked before the app opens, but the
                // questions can wait: Skip ends the setup there. It is about the whole step,
                // so it sits with the step's name, out of the way of the answers below.
                actions = {
                    if (step == SetupStep.QUESTIONS) {
                        TextButton(onClick = { vm.finishSetup() }, shapes = ButtonDefaults.shapes()) {
                            Text(stringResource(R.string.setup_skip))
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            when (step) {
                SetupStep.READING -> ReadingStep(vm)
                SetupStep.ACCOUNTS -> AccountsStep(vm)
                SetupStep.QUESTIONS -> QuestionsStep(vm)
                SetupStep.DONE -> DoneStep(vm, onFinished)
            }
        }
    }
}

/** Room at the end of a step for the buttons floating over it. */
private val FLOATING_CLEARANCE = 96.dp

@Composable
private fun ReadingStep(vm: MainViewModel) {
    val scan by vm.scanState.collectAsState()
    val running = scan as? MainViewModel.ScanState.Running
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FlatWheel(Modifier.size(56.dp))
        Text(stringResource(R.string.setup_reading_title), style = MaterialTheme.typography.titleLarge)
        Text(
            if (running != null && running.total > 0) {
                stringResource(
                    R.string.scan_progress,
                    running.processed,
                    running.total,
                    stringResource(running.noun),
                )
            } else {
                stringResource(R.string.scan_querying)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ScanBar(
            progress = if (running != null && running.total > 0) ({ running.processed / running.total.toFloat() }) else null,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            stringResource(R.string.setup_reading_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * "Are these your banks and accounts?" Each bank is a group, each account a row that
 * opens the full editor. A sender that is not a bank at all can be dropped, and one the
 * first read missed can be added.
 */
@Composable
private fun AccountsStep(vm: MainViewModel) {
    val accounts by vm.accounts.collectAsState()
    val balances by vm.balances.collectAsState()
    val senders by vm.senders.collectAsState()
    val moneySenders by vm.moneySenders.collectAsState()
    var editing by remember { mutableStateOf<Account?>(null) }
    var dropping by remember { mutableStateOf<String?>(null) }
    val live = remember(accounts) { accounts.filter { !it.archived } }
    val byBank = remember(live) {
        live.groupBy { it.senderIds.firstOrNull()?.trim().orEmpty().ifEmpty { it.bankName } }
    }
    // Every sender that could be a bank the first read missed: none holding an account or
    // offered above, and never a phone number or an advertiser. All of them, searchable,
    // rather than the first sixteen by name - which was mostly advertisers.
    val missing = remember(senders, accounts, moneySenders) {
        val held = accounts.flatMap { it.senderIds }.mapTo(HashSet()) { it.trim().lowercase() }
        val money = moneySenders.mapTo(HashSet()) { it.sender.trim().lowercase() }
        senders.filter { s ->
            s.trim().lowercase().let { it !in held && it !in money } && s.any(Char::isLetter) &&
                !SenderLists.isAdvertSender(s) && !SenderLists.isPhoneNumber(s)
        }.distinctBy { it.trim().lowercase() }.sortedBy { it.lowercase() }
    }
    var addingSender by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        val list = rememberLazyListState()
        ScrollThumb(list, Modifier.fillMaxSize(), bottom = FLOATING_CLEARANCE) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = list,
            contentPadding = PaddingValues(bottom = FLOATING_CLEARANCE),
        ) {
            item(key = "intro") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.setup_accounts_title), style = MaterialTheme.typography.headlineSmall)
                    Text(
                        if (live.isEmpty()) {
                            stringResource(R.string.setup_accounts_none)
                        } else {
                            stringResource(
                                R.string.setup_accounts_found,
                                counted(R.plurals.count_accounts, live.size),
                                counted(R.plurals.count_banks, byBank.size),
                            )
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            byBank.forEach { (sender, group) ->
                item(key = "bank-$sender") {
                    ListItem(
                        supportingContent = { Text(stringResource(R.string.setup_bank_sender, sender)) },
                        leadingContent = {
                            Icon(painterResource(R.drawable.ic_sym_account_balance), contentDescription = null)
                        },
                        trailingContent = {
                            TextButton(onClick = { dropping = sender }, shapes = ButtonDefaults.shapes()) {
                                Text(stringResource(R.string.setup_not_my_bank))
                            }
                        },
                    ) {
                            Text(
                                Account.bankLabel(group.first().bankName).ifEmpty { sender },
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                }
                items(group, key = { it.id }) { account ->
                    ListItem(
                        onClick = { editing = account },
                        supportingContent = {
                            Text(
                                if (account.needsBalance) stringResource(R.string.acct_needs_balance)
                                else stringResource(labelFor(account.kind))
                            )
                        },
                        leadingContent = {
                            Icon(
                                painterResource(iconFor(account.kind)),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 16.dp),
                            )
                        },
                        trailingContent = {
                            val balance = balances[account.id] ?: account.openingBalanceMinor
                            MoneyText(
                                balance,
                                account.currency,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (balance < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            )
                        },
                    ) { Text(account.shortName) }
                }
                item(key = "div-$sender") { HorizontalDivider(Modifier.padding(horizontal = 16.dp)) }
            }
            // Named like no bank, but their balances move with their amounts: shown first,
            // with why, rather than as one more name among sixteen.
            if (moneySenders.isNotEmpty()) {
                item(key = "money") {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.setup_money_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.setup_money_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                moneySenders.forEach { e ->
                    item(key = "money-" + e.sender.lowercase()) {
                        ListItem(
                            leadingContent = { Icon(painterResource(R.drawable.ic_sym_wallet), contentDescription = null) },
                            supportingContent = { Text(moneyEvidence(e)) },
                            trailingContent = {
                                TextButton(
                                    onClick = {
                                        vm.includeSender(e.sender)
                                        vm.rereadForSetup()
                                    },
                                    shapes = ButtonDefaults.shapes(),
                                ) { Text(stringResource(R.string.money_read)) }
                            },
                        ) { Text(Banks.displayName(e.sender)) }
                    }
                }
            }
            if (missing.isNotEmpty()) {
                item(key = "missing") {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.setup_missing_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.setup_missing_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FilledTonalButton(onClick = { addingSender = true }, shapes = ButtonDefaults.shapes()) {
                            Text(stringResource(R.string.setup_add_sender))
                        }
                    }
                }
            }
        }
        }
        ExtendedFloatingActionButton(
            onClick = { vm.confirmSetupAccounts() },
            icon = { Icon(painterResource(R.drawable.ic_sym_check), contentDescription = null) },
            text = { Text(stringResource(if (live.isEmpty()) R.string.setup_continue else R.string.setup_accounts_right)) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }

    if (addingSender) {
        SenderPickerSheet(
            senders = missing,
            onPick = { sender ->
                addingSender = false
                vm.includeSender(sender)
                vm.rereadForSetup()
            },
            onDismiss = { addingSender = false },
        )
    }

    editing?.let { account ->
        AccountEditorDialog(
            account = account,
            isNew = false,
            onSave = {
                vm.saveAccount(it)
                editing = null
            },
            onDelete = {
                vm.deleteAccount(account.id)
                editing = null
            },
            onDismiss = { editing = null },
            mergeTargets = mergeTargetsFor(account, accounts),
            onMerge = { target ->
                vm.mergeAccount(account, target)
                editing = null
            },
        )
    }

    dropping?.let { sender ->
        val pop = rememberDialogPop()
        AlertDialog(
            onDismissRequest = { pop.leave { dropping = null } },
            modifier = Modifier.popIn(pop),
            title = { Text(stringResource(R.string.setup_not_my_bank_title, sender)) },
            text = { Text(stringResource(R.string.setup_not_my_bank_body)) },
            confirmButton = {
                ConfirmDeleteButton(stringResource(R.string.setup_not_my_bank)) {
                    pop.leave {
                        vm.excludeSender(sender)
                        dropping = null
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { pop.leave { dropping = null } }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

/**
 * One message at a time: what the bank wrote, what Riyal made of it, yes or no. "No"
 * opens the answer, category first - a bank's message is far more often read the right
 * way round and filed under the wrong category than the other way about. Every answer
 * stays in a history the user can step back through, by the arrow or the back gesture,
 * to change one.
 */
@Composable
private fun QuestionsStep(vm: MainViewModel) {
    val question by vm.setupQuestion.collectAsState()
    val previous by vm.setupAnswer.collectAsState()
    val canStepBack by vm.canStepBack.collectAsState()
    val progress by vm.setupProgress.collectAsState()
    val left by vm.questionsLeft.collectAsState()
    val asked by vm.questionsAsked.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val categoryUse by vm.categoryUse.collectAsState()
    val q = question ?: return
    var correcting by remember(q.key, asked) { mutableStateOf(false) }
    BackHandler(enabled = canStepBack) { vm.stepBackSetup() }

    Box(Modifier.fillMaxSize()) {
        val scroll = rememberScrollState()
        ScrollThumb(scroll, Modifier.fillMaxSize(), bottom = FLOATING_CLEARANCE) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(16.dp)
                .padding(bottom = FLOATING_CLEARANCE),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            FlatBar(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Text(
                stringResource(R.string.setup_question_count, asked + 1, left.coerceAtLeast(1)),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(stringResource(R.string.setup_question_title), style = MaterialTheme.typography.headlineSmall)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            Account.bankLabel(q.sender).ifEmpty { q.sender },
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            Dates.pattern("d MMM uuuu").format(Instant.ofEpochMilli(q.atMillis).atZone(ZoneId.systemDefault())),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Text(q.body, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
                    }
                    HorizontalDivider()
                    Text(
                        stringResource(R.string.setup_read_as),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val tint = when (q.guess) {
                            MessageKind.OUT -> MaterialTheme.colorScheme.error
                            MessageKind.IN -> successColor()
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Icon(painterResource(iconFor(q.guess)), contentDescription = null, tint = tint)
                        Text(
                            stringResource(labelFor(q.guess)),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        if (q.amountMinor != null && q.currency != null) {
                            MoneyText(
                                q.amountMinor,
                                q.currency,
                                sign = when (q.guess) {
                                    MessageKind.OUT -> MoneySign.OUT
                                    MessageKind.IN -> MoneySign.IN
                                    else -> MoneySign.NONE
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = tint,
                            )
                        }
                    }
                    val txn = q.txn
                    if (txn != null && q.guess.direction != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CategoryIcon(txn.categoryId, size = 22.dp)
                            Text(Categories.byId(txn.categoryId).name, style = MaterialTheme.typography.bodyLarge)
                        }
                        val details = listOfNotNull(
                            txn.merchant?.let(::unmasked),
                            accounts.firstOrNull { it.id == txn.accountId }?.displayName,
                        )
                        if (details.isNotEmpty()) {
                            Text(
                                details.joinToString(" Â· "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (q.similar > 0) {
                        Text(
                            counted(R.plurals.setup_similar, q.similar),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            // Stepped back to: what was answered, so the user can see what they are changing.
            previous?.let { answer ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_sym_history),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        if (answer.confirmed) {
                            stringResource(R.string.setup_you_said_yes)
                        } else {
                            stringResource(
                                R.string.setup_you_said,
                                listOfNotNull(
                                    stringResource(labelFor(answer.kind)),
                                    answer.categoryId?.let { Categories.byId(it).name },
                                ).joinToString(" Â· "),
                            )
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (correcting) {
                Correction(
                    question = q,
                    previous = previous?.takeUnless { it.confirmed },
                    categoryUse = categoryUse,
                    onSave = { kind, category -> vm.answerSetup(right = false, kind = kind, categoryId = category) },
                    onCancel = { correcting = false },
                )
            }
        }
        }
        if (!correcting) {
            // The way back sits opposite the answers, so it is never hit by mistake for
            // one, and only once there is an answer to go back to.
            FloatingActionButton(
                onClick = { vm.stepBackSetup() },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(16.dp)
                    .animateFloatingActionButton(visible = canStepBack, alignment = Alignment.Center),
            ) {
                Icon(
                    painterResource(R.drawable.ic_sym_arrow_back),
                    contentDescription = stringResource(R.string.setup_previous),
                )
            }
            Row(
                Modifier.align(Alignment.BottomEnd).padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ExtendedFloatingActionButton(
                    onClick = { correcting = true },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.primary,
                    icon = { Icon(painterResource(R.drawable.ic_sym_close), contentDescription = null) },
                    text = { Text(stringResource(R.string.setup_no)) },
                )
                ExtendedFloatingActionButton(
                    onClick = { vm.answerSetup(right = true) },
                    icon = { Icon(painterResource(R.drawable.ic_sym_check), contentDescription = null) },
                    text = { Text(stringResource(R.string.setup_yes)) },
                )
            }
        }
    }
}

/**
 * What the message really was. The reading stays as it was unless the user changes it:
 * a "no" is usually about the category, so the categories come first, and the other
 * kinds are a tap away for the time the money went the other way, or never moved.
 * A reading with no category of its own - a transfer, not a transaction - can only be
 * wrong in its kind, so that opens on the kinds.
 */
@Composable
private fun Correction(
    question: MainViewModel.SetupQuestion,
    previous: MainViewModel.SetupAnswer?,
    categoryUse: Map<String, Int>,
    onSave: (MessageKind, String?) -> Unit,
    onCancel: () -> Unit,
) {
    var kind by remember(question.key) { mutableStateOf(previous?.kind ?: question.guess) }
    var choosingKind by remember(question.key) {
        mutableStateOf(question.guess.direction == null || (previous != null && previous.kind != question.guess))
    }
    val type = when (kind) {
        MessageKind.OUT -> TxnType.EXPENSE
        MessageKind.IN -> TxnType.INCOME
        else -> null
    }
    var category by remember(question.key, kind) {
        val fits = { id: String -> type != null && Categories.byId(id).income == (type == TxnType.INCOME) }
        mutableStateOf(
            previous?.categoryId?.takeIf(fits)
                ?: question.txn?.categoryId?.takeIf(fits)
                ?: type?.let { Categories.defaultFor(it) }
        )
    }
    val order = rememberCategoryOrder(categoryUse)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (type != null) {
                Text(stringResource(R.string.setup_which_category), style = MaterialTheme.typography.titleMedium)
                CategoryChips(
                    type = type,
                    selectedId = category ?: Categories.defaultFor(type),
                    onSelect = { category = it },
                    order = order,
                )
            }
            if (choosingKind) {
                Text(stringResource(R.string.setup_what_was_it), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MessageKind.entries.forEach { option ->
                        FilterChip(
                            selected = kind == option,
                            onClick = { kind = option },
                            label = { Text(stringResource(labelFor(option))) },
                            leadingIcon = {
                                Icon(painterResource(iconFor(option)), contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                        )
                    }
                }
            } else {
                TextButton(onClick = { choosingKind = true }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.setup_kind_wrong, stringResource(labelFor(question.guess))))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onCancel, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_cancel)) }
                Button(onClick = { onSave(kind, category.takeIf { type != null }) }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.setup_save_answer))
                }
            }
        }
    }
}

/**
 * Done: a tick draws itself, what was learned is said once, and the app opens by itself
 * two seconds on. A button here only asked for a tap that meant nothing.
 */
@Composable
private fun DoneStep(vm: MainViewModel, onFinished: () -> Unit) {
    val accounts by vm.accounts.collectAsState()
    val txns by vm.countedTxns.collectAsState()
    val taught by vm.taughtCount.collectAsState()
    val ring = remember { Animatable(0f) }
    val tick = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch {
            ring.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow))
        }
        launch {
            delay(220)
            tick.animateTo(1f, tween(durationMillis = 420, easing = FastOutSlowInEasing))
        }
        delay(2_000)
        onFinished()
    }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DoneMark(ring = { ring.value }, tick = { tick.value }, modifier = Modifier.size(96.dp))
        Text(stringResource(R.string.setup_done_title), style = MaterialTheme.typography.headlineSmall)
        Text(
            listOf(
                counted(R.plurals.count_accounts, accounts.count { !it.archived }),
                counted(R.plurals.count_records, txns.size),
                counted(R.plurals.setup_kinds_taught, taught),
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.setup_done_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** A filled circle that springs in, and a tick drawn along its stroke over it. */
@Composable
private fun DoneMark(ring: () -> Float, tick: () -> Float, modifier: Modifier) {
    val fill = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onPrimary
    val measure = remember { PathMeasure() }
    val part = remember { Path() }
    Canvas(modifier) {
        val r = size.minDimension / 2 * ring().coerceAtLeast(0f)
        drawCircle(fill, radius = r)
        val t = tick()
        if (t <= 0f) return@Canvas
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.29f, h * 0.52f)
            lineTo(w * 0.44f, h * 0.67f)
            lineTo(w * 0.72f, h * 0.37f)
        }
        measure.setPath(path, false)
        part.reset()
        measure.getSegment(0f, measure.length * t, part, true)
        drawPath(part, ink, style = Stroke(width = w * 0.075f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Every sender that could be a bank the first read missed, searchable, one tap to read it. */
@Composable
private fun SenderPickerSheet(senders: List<String>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val search = rememberTextFieldState()
    var searching by rememberSaveable { mutableStateOf(false) }
    val query = Stats.searchKey(search.text.toString())
    val shown = remember(senders, query) { if (query.isEmpty()) senders else senders.filter { query in Stats.searchKey(it) } }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden),
    ) {
        Column(Modifier.fillMaxHeight(0.9f)) {
            Box(Modifier.padding(start = 24.dp, end = 12.dp, bottom = 8.dp)) {
                SearchTitle(
                    title = stringResource(R.string.setup_add_sender),
                    searchable = true,
                    open = searching,
                    field = search,
                    placeholder = stringResource(R.string.lists_search),
                    onOpen = { searching = true },
                    onClose = {
                        searching = false
                        search.clearText()
                    },
                    titleStyle = MaterialTheme.typography.titleLarge,
                )
            }
            if (shown.isEmpty()) {
                Text(
                    stringResource(R.string.lists_no_match, search.text.toString().trim()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
            LazyColumn {
                items(shown, key = { it.lowercase() }) { sender ->
                    ListItem(
                        onClick = { onPick(sender) },
                        leadingContent = { Icon(painterResource(R.drawable.ic_sym_sms), contentDescription = null) },
                    ) { Text(sender) }
                }
            }
        }
    }
}
