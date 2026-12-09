@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.alyaqdhan.riyal.ui.screens

import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.IconButton
import com.alyaqdhan.riyal.ui.compose.GoalsCard
import androidx.compose.runtime.saveable.rememberSaveable
import com.alyaqdhan.riyal.ui.compose.FilterSheet
import com.alyaqdhan.riyal.ui.compose.ActiveFilters
import com.alyaqdhan.riyal.ui.compose.FilterButton
import com.alyaqdhan.riyal.ui.compose.moneyEvidence
import com.alyaqdhan.riyal.ui.compose.MoneySenderDialog
import com.alyaqdhan.riyal.data.Banks
import com.alyaqdhan.riyal.data.SenderEvidence
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.text.font.FontWeight
import com.alyaqdhan.riyal.ui.compose.ScrollThumb
import com.alyaqdhan.riyal.ui.compose.title
import androidx.compose.foundation.layout.size
import com.alyaqdhan.riyal.ui.theme.onSuccessContainer
import com.alyaqdhan.riyal.ui.theme.successContainer
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.alyaqdhan.riyal.R
import com.alyaqdhan.riyal.data.Categories
import com.alyaqdhan.riyal.data.ReviewItem
import com.alyaqdhan.riyal.data.Stats
import com.alyaqdhan.riyal.ui.MainViewModel
import com.alyaqdhan.riyal.ui.compose.BudgetCard
import com.alyaqdhan.riyal.ui.compose.CategoryBadge
import com.alyaqdhan.riyal.ui.compose.EmptyState
import com.alyaqdhan.riyal.ui.compose.MatchedIcon
import com.alyaqdhan.riyal.ui.compose.FlatBar
import com.alyaqdhan.riyal.ui.compose.MoneySign
import com.alyaqdhan.riyal.ui.compose.MoneyText
import com.alyaqdhan.riyal.ui.compose.PeriodBar
import com.alyaqdhan.riyal.ui.compose.ScanRefresh
import com.alyaqdhan.riyal.ui.compose.counted
import com.alyaqdhan.riyal.ui.compose.toolbarSpace
import com.alyaqdhan.riyal.ui.compose.categoryColor

/**
 * The dashboard, laid out the way people already read one in every finance app they
 * use: the period, then what came in, went out and is left over, then anything waiting
 * on them, where the money sits, where it went, and the latest records.
 *
 * Every section is one card with one job. The things that need the user are counted on
 * a bell in the bar and listed in its tray, rather than stacked as banners competing with
 * the figures; the records themselves are the Transactions tab's.
 */
@Composable
fun HomeScreen(
    vm: MainViewModel,
    onRequestPermission: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenNeedsCategory: () -> Unit,
    onOpenSetup: () -> Unit,
    onOpenAnalysis: () -> Unit,
) {
    val txns by vm.countedTxns.collectAsState()
    val hasPerm by vm.hasSmsPermission.collectAsState()
    val reviews by vm.reviews.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val categoryUse by vm.categoryUse.collectAsState()
    val budgets by vm.budgets.collectAsState()
    val budgetsOn by vm.budgetsOn.collectAsState()
    val goals by vm.goals.collectAsState()
    val goalsOn by vm.goalsOn.collectAsState()
    val needsCategory by vm.needsCategoryCount.collectAsState()
    val needsAccountCheck by vm.accountsNeedConfirming.collectAsState()
    val setupDone by vm.setupDone.collectAsState()
    val pendingTransfers by vm.pendingTransfers.collectAsState()
    val slice by vm.slice.collectAsState()
    val moneySenders by vm.moneySenders.collectAsState()
    var askingAbout by remember { mutableStateOf<SenderEvidence?>(null) }

    // The app's one filter: a bank or a category chosen here holds on Transactions and
    // Analysis too, and theirs here. The budget and the goals are plans for everything,
    // so they are not.
    val filter by vm.filter.collectAsState()
    var showFilters by rememberSaveable { mutableStateOf(false) }
    val shown = remember(txns, filter) { filter.apply(txns) }
    val currency = remember(txns) { Stats.primaryCurrency(txns, vm.prefs.defaultCurrency) }
    val totals = remember(shown, currency, slice, filter) {
        Stats.totalsIn(shown, slice.start, slice.endExclusive, currency, filter.oneAccount)
    }
    val topSpending = remember(shown, currency, slice, filter) {
        Stats.breakdownIn(shown, slice.start, slice.endExclusive, currency, filter.oneAccount).take(4)
    }
    val pending = remember(reviews) { reviews.filter { it.state == ReviewItem.STATE_PENDING } }
    var showAttention by rememberSaveable { mutableStateOf(false) }

    val attention = buildList {
        if (hasPerm && !setupDone) {
            add(
                Attention(
                    R.drawable.ic_sym_school,
                    stringResource(R.string.home_setup_title),
                    stringResource(R.string.home_setup_subtitle),
                    onOpenSetup,
                )
            )
        }
        if (pending.isNotEmpty() || pendingTransfers.isNotEmpty()) {
            val parts = buildList {
                if (pendingTransfers.isNotEmpty()) add(counted(R.plurals.home_possible_transfers, pendingTransfers.size))
                if (pending.isNotEmpty()) add(counted(R.plurals.home_unreadable_messages, pending.size))
            }
            add(
                Attention(
                    R.drawable.ic_sym_inbox,
                    stringResource(R.string.review_title),
                    parts.joinToString(" · "),
                    onOpenReview,
                )
            )
        }
        // Like the row above: the page it opens, and how much is waiting there.
        if (needsCategory > 0) {
            add(
                Attention(
                    R.drawable.ic_sym_category,
                    stringResource(R.string.needs_title),
                    counted(R.plurals.count_records, needsCategory),
                    onOpenNeedsCategory,
                )
            )
        }
        // A wallet or card whose name is like no bank's: its messages are left out until
        // the user says they are theirs. A few at a time; the rest wait in Lists.
        moneySenders.take(MONEY_SENDERS_SHOWN).forEach { e ->
            add(
                Attention(
                    R.drawable.ic_sym_wallet,
                    stringResource(R.string.money_title, Banks.displayName(e.sender)),
                    moneyEvidence(e),
                ) { askingAbout = e }
            )
        }
        // The setup checks the accounts too, so this is only for someone who skipped it.
        if (needsAccountCheck && setupDone) {
            add(
                Attention(
                    R.drawable.ic_sym_account_balance,
                    stringResource(R.string.home_check_accounts_title),
                    stringResource(R.string.home_check_accounts_subtitle, counted(R.plurals.count_accounts, accounts.size)),
                    onOpenAccounts,
                )
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                // The app's name, large and bold in its own colour, the way a messaging
                // app heads its home: this screen is the app, where the other tabs are
                // one thing each.
                title = {
                    Text(
                        stringResource(R.string.tab_home),
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                },
                actions = {
                    AttentionBell(attention.size) { showAttention = true }
                    FilterButton(filter.count) { showFilters = true }
                },
            )
        },
    ) { padding ->
        ScanRefresh(vm, Modifier.padding(padding)) {
            val list = rememberLazyListState()
            ScrollThumb(list, bottom = toolbarSpace) {
            LazyColumn(
                state = list,
                contentPadding = PaddingValues(bottom = toolbarSpace),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "period") {
                    PeriodBar(
                        slice = slice,
                        onChange = { vm.setSlice(it) },
                        txns = txns,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
                if (filter.count > 0) {
                    item(key = "filters") {
                        ActiveFilters(
                            accounts = accounts,
                            accountIds = filter.accounts,
                            categoryIds = filter.categories,
                            onRemoveAccount = vm::toggleFilterAccount,
                            onRemoveCategory = vm::toggleFilterCategory,
                        )
                    }
                }
                item(key = "summary") { SummaryCard(totals, currency) }
                if (budgetsOn) {
                    item(key = "budget") {
                        BudgetCard(
                            slice = slice,
                            plans = budgets,
                            txns = txns,
                            currency = currency,
                            onSave = { plan, from -> vm.saveBudget(plan, from) },
                            onDelete = { vm.deleteBudget(it) },
                            categoryUse = categoryUse,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
                if (goalsOn) {
                    item(key = "goals") {
                        GoalsCard(
                            goals = goals,
                            txns = txns,
                            currency = currency,
                            onSave = { vm.saveGoal(it) },
                            onDelete = { vm.deleteGoal(it) },
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
                if (!hasPerm) {
                    item(key = "permission") { PermissionCard(onRequestPermission) }
                }
                if (topSpending.isNotEmpty()) {
                    item(key = "top") { TopSpendingCard(topSpending, currency, onOpenAnalysis) }
                }
                // Nothing read yet: what the cards above are waiting for.
                if (txns.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(
                            title = stringResource(R.string.home_empty_title),
                            subtitle = stringResource(
                                if (hasPerm) R.string.home_empty_with_permission
                                else R.string.home_empty_without_permission
                            ),
                            icon = R.drawable.ic_nav_records,
                        )
                    }
                }
            }
            }
        }
    }

    if (showFilters) {
        FilterSheet(
            categories = remember(txns) { Categories.ALL.filter { cat -> txns.any { it.categoryId == cat.id } } },
            accounts = accounts,
            selectedCategoryIds = filter.categories,
            selectedAccountIds = filter.accounts,
            onToggleCategory = vm::toggleFilterCategory,
            onToggleAccount = vm::toggleFilterAccount,
            onClearAll = vm::clearFilter,
            onDismiss = { showFilters = false },
        )
    }

    askingAbout?.let { e ->
        MoneySenderDialog(
            evidence = e,
            onRead = { vm.readSender(e.sender) },
            onNotMine = { vm.excludeSender(e.sender) },
            onDismiss = { askingAbout = null },
        )
    }

    if (showAttention) {
        AttentionTray(attention, onDismiss = { showAttention = false })
    }
    // Answered or opened from elsewhere: an empty tray has nothing to show.
    LaunchedEffect(attention.isEmpty()) { if (attention.isEmpty()) showAttention = false }
}

/** How many senders that look like money Home asks about at once. */
private const val MONEY_SENDERS_SHOWN = 3

/** One thing waiting on the user. */
private data class Attention(
    @param:DrawableRes val icon: Int,
    val title: String,
    val subtitle: String,
    val onClick: () -> Unit,
)


/**
 * What the period came to: what is left, large, with what went out and what came in as
 * two pills under it. Net is the one figure people open a money app to read, so it is
 * the one shown big; the two that make it up stay a glance away.
 */
@Composable
private fun SummaryCard(totals: Stats.MonthTotals, currency: String) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(Modifier.padding(20.dp)) {
            Text(
                stringResource(R.string.home_net),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            MoneyText(
                totals.net,
                currency,
                sign = MoneySign.NEGATIVE,
                roll = true,
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                color = if (totals.net < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = 20.sp,
                    maxFontSize = MaterialTheme.typography.displaySmall.fontSize,
                ),
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TotalPill(
                    R.drawable.ic_sym_arrow_up,
                    stringResource(R.string.label_expense),
                    totals.spent,
                    currency,
                    MaterialTheme.colorScheme.errorContainer,
                    MaterialTheme.colorScheme.onErrorContainer,
                    Modifier.weight(1f),
                )
                TotalPill(
                    R.drawable.ic_sym_arrow_down,
                    stringResource(R.string.label_income),
                    totals.received,
                    currency,
                    successContainer(),
                    onSuccessContainer(),
                    Modifier.weight(1f),
                )
            }
            if (totals.otherCurrencyCount > 0) {
                Text(
                    stringResource(
                        R.string.home_other_currencies,
                        counted(R.plurals.count_transactions, totals.otherCurrencyCount),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

/**
 * One side of the net, on a tile of its own colour: an arrow and its name, small, over
 * its total. The figure is what the tile is for, so it has the line to itself and the
 * larger type; side by side with its name, it was the figure that shrank to fit.
 */
@Composable
private fun TotalPill(
    @DrawableRes icon: Int,
    label: String,
    minor: Long,
    currency: String,
    container: Color,
    content: Color,
    modifier: Modifier,
) {
    Surface(shape = MaterialTheme.shapes.large, color = container, contentColor = content, modifier = modifier) {
        // The tile's ends are round: its start keeps the name and figure clear of the curve.
        Column(Modifier.padding(start = 24.dp, end = 16.dp, top = 6.dp, bottom = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                MatchedIcon(icon, MaterialTheme.typography.labelMedium, Modifier.size(14.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
            MoneyText(
                minor,
                currency,
                sign = MoneySign.NONE,
                roll = true,
                style = MaterialTheme.typography.titleMedium,
                color = content,
                modifier = Modifier.fillMaxWidth(),
                autoSize = TextAutoSize.StepBased(
                    minFontSize = 11.sp,
                    maxFontSize = MaterialTheme.typography.titleMedium.fontSize,
                ),
            )
        }
    }
}

@Composable
private fun PermissionCard(onRequestPermission: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_sym_lock), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.home_sms_off_title), style = MaterialTheme.typography.titleMedium)
            }
            Text(
                stringResource(R.string.home_sms_off_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onRequestPermission, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.home_sms_allow))
            }
        }
    }
}

/**
 * What is waiting on the user, as a bell in the bar with how many things it is: kept out
 * of the way of the figures, and said in the colour that means "for you to look at".
 */
@Composable
private fun AttentionBell(count: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = count > 0) {
        BadgedBox(badge = { if (count > 0) Badge { Text(count.toString()) } }) {
            Icon(
                painterResource(R.drawable.ic_sym_notifications),
                contentDescription = stringResource(R.string.home_attention),
            )
        }
    }
}

/** The bell's tray: everything waiting on the user, one row each, each opening its page. */
@Composable
private fun AttentionTray(items: List<Attention>, onDismiss: () -> Unit) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.padding(bottom = 28.dp)) {
            Text(
                stringResource(R.string.home_attention),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
            )
            items.forEach { a ->
                ListItem(
                    // The tray slides away first, then the row's page opens.
                    onClick = {
                        scope.launch { sheetState.hide() }.invokeOnCompletion {
                            onDismiss()
                            a.onClick()
                        }
                    },
                    leadingContent = { Icon(painterResource(a.icon), contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    supportingContent = { OneLine(a.subtitle) },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                ) { OneLine(a.title) }
            }
        }
    }
}

/**
 * An attention row's line, kept to one: a little smaller rather than broken, when a large
 * count or two reasons at once make it long.
 */
@Composable
private fun OneLine(text: String) {
    Text(
        text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = LocalTextStyle.current.fontSize),
    )
}

/** Where the money went: the biggest categories of the period, each with its share. */
@Composable
private fun TopSpendingCard(slices: List<Stats.Slice>, currency: String, onOpenAnalysis: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.home_top_spending), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onOpenAnalysis, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.home_see_all)) }
        }
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            slices.forEach { s ->
                val category = Categories.byId(s.categoryId)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CategoryBadge(category.id, size = 36.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(category.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            MoneyText(s.amountMinor, currency, sign = MoneySign.NONE, style = MaterialTheme.typography.bodyMedium)
                        }
                        FlatBar(
                            progress = { s.fraction },
                            color = categoryColor(category.id),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
