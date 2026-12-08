@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.alyaqdhan.riyal.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alyaqdhan.riyal.R
import com.alyaqdhan.riyal.data.Categories
import com.alyaqdhan.riyal.ui.MainViewModel
import com.alyaqdhan.riyal.ui.compose.CategoryBadge
import com.alyaqdhan.riyal.ui.compose.EmptyState
import com.alyaqdhan.riyal.ui.compose.MoneySign
import com.alyaqdhan.riyal.ui.compose.MoneyText
import com.alyaqdhan.riyal.ui.compose.ScrollThumb
import com.alyaqdhan.riyal.ui.compose.SectionTitle
import com.alyaqdhan.riyal.ui.compose.relativeTime
import com.alyaqdhan.riyal.ui.compose.unmasked

/**
 * Settings › Deleted: what was removed, a tap from coming back. An account deleted - by
 * itself, or with a sender that was said not to be a bank, which comes back with it - a
 * record removed, and every sender ignored. Removing used to be for good; nothing on any
 * screen could undo it once the notice had gone.
 */
@Composable
fun DeletedScreen(vm: MainViewModel, onBack: () -> Unit) {
    val records by vm.bin.collectAsState()
    val accounts by vm.binAccounts.collectAsState()
    val ignored by vm.ignoredSenders.collectAsState()
    val senders = remember(ignored) { ignored.sortedBy { it.lowercase() } }
    val plain = ListItemDefaults.colors(containerColor = Color.Transparent)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.deleted_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        val list = rememberLazyListState()
        ScrollThumb(list, Modifier.padding(padding).fillMaxSize()) {
            LazyColumn(state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
                if (records.isEmpty() && accounts.isEmpty() && senders.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(
                            title = stringResource(R.string.deleted_empty_title),
                            subtitle = stringResource(R.string.deleted_empty_body),
                        )
                    }
                }
                if (accounts.isNotEmpty()) {
                    item(key = "accounts-title") { Title(stringResource(R.string.deleted_accounts)) }
                    items(accounts, key = { "acc-" + it.account.id }) { entry ->
                        ListItem(
                            leadingContent = { Icon(painterResource(R.drawable.ic_sym_account_balance), contentDescription = null) },
                            supportingContent = { Text(stringResource(R.string.deleted_when, relativeTime(entry.atMillis))) },
                            trailingContent = { Restore { vm.restoreAccount(entry) } },
                            colors = plain,
                        ) { Text(entry.account.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
                if (records.isNotEmpty()) {
                    item(key = "records-title") { Title(stringResource(R.string.deleted_records)) }
                    items(records, key = { "rec-" + it.shown.id }, contentType = { "record" }) { entry ->
                        val t = entry.shown
                        ListItem(
                            leadingContent = { CategoryBadge(t.categoryId, size = 40.dp) },
                            supportingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    MoneyText(t.amountMinor, t.currency, sign = MoneySign.NONE, style = MaterialTheme.typography.bodyMedium)
                                    Text(" · " + stringResource(R.string.deleted_when, relativeTime(entry.atMillis)), maxLines = 1)
                                }
                            },
                            trailingContent = { Restore { vm.restoreRecord(entry) } },
                            colors = plain,
                        ) {
                            Text(
                                t.merchant?.let(::unmasked) ?: Categories.byId(t.categoryId).name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (senders.isNotEmpty()) {
                    item(key = "senders-title") { Title(stringResource(R.string.deleted_senders)) }
                    items(senders, key = { "snd-" + it.lowercase() }) { sender ->
                        ListItem(
                            leadingContent = { Icon(painterResource(R.drawable.ic_sym_block), contentDescription = null) },
                            trailingContent = { Restore { vm.restoreSender(sender) } },
                            colors = plain,
                        ) { Text(sender, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Title(text: String) {
    SectionTitle(text, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp))
}

@Composable
private fun Restore(onClick: () -> Unit) {
    TextButton(onClick = onClick, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_restore)) }
}
