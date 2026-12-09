@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.alyaqdhan.riyal.ui.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.alyaqdhan.riyal.R
import com.alyaqdhan.riyal.data.RepairChanges
import com.alyaqdhan.riyal.ui.MainViewModel.RepairState

/**
 * Settings' Repair: the inbox read again into a copy, then what that would change, and
 * only on Repair does the copy take the store's place. Reading changes nothing, so it
 * starts on the tap that opens this; what the user is asked is the change itself.
 */
@Composable
fun RepairDialog(
    state: RepairState,
    onApply: () -> Unit,
    onCancel: () -> Unit,
    onClosed: () -> Unit,
) {
    val pop = rememberDialogPop()
    // Back to idle: repaired, or stopped by a failure the activity log explains.
    if (state == RepairState.Idle) {
        LaunchedEffect(Unit) { pop.leave(onClosed) }
    }
    val cancel = {
        pop.leave {
            onCancel()
            onClosed()
        }
    }
    val ready = state as? RepairState.Ready
    val asking = ready != null && !ready.changes.none
    AlertDialog(
        onDismissRequest = { if (state != RepairState.Applying) cancel() },
        modifier = Modifier.popIn(pop),
        properties = DialogProperties(dismissOnClickOutside = false),
        icon = { Icon(painterResource(R.drawable.ic_sym_build), contentDescription = null) },
        title = {
            Text(
                stringResource(
                    when {
                        ready == null -> R.string.repair_title
                        ready.changes.none -> R.string.repair_none_title
                        else -> R.string.repair_ready_title
                    }
                )
            )
        },
        text = {
            when (state) {
                is RepairState.Checking -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.repair_checking))
                    ScanBar(
                        progress = if (state.total > 0) {
                            { state.processed.toFloat() / state.total }
                        } else {
                            null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (state.total > 0) {
                        Text(
                            stringResource(R.string.scan_progress, state.processed, state.total, stringResource(state.noun)),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                is RepairState.Ready ->
                    if (state.changes.none) Text(stringResource(R.string.repair_none_body))
                    else Changes(state.changes)
                RepairState.Applying, RepairState.Idle ->
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { FlatWheel(Modifier.size(48.dp)) }
            }
        },
        confirmButton = {
            when {
                asking -> Button(
                    onClick = onApply,
                    enabled = state != RepairState.Applying,
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.repair_apply)) }
                ready != null -> TextButton(onClick = cancel, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.action_close))
                }
            }
        },
        dismissButton = {
            if (state is RepairState.Checking || asking) {
                TextButton(onClick = cancel, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )
}

/** What the repair would change, a line each, and what it leaves alone. */
@Composable
private fun Changes(changes: RepairChanges) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (changes.changed > 0) Text(pluralStringResource(R.plurals.repair_changed, changes.changed, changes.changed))
        if (changes.added > 0) Text(pluralStringResource(R.plurals.repair_added, changes.added, changes.added))
        if (changes.removed > 0) Text(pluralStringResource(R.plurals.repair_removed, changes.removed, changes.removed))
        if (changes.reversed > 0) Text(pluralStringResource(R.plurals.repair_reversed, changes.reversed, changes.reversed))
        changes.accountsAdded.forEach { Text(stringResource(R.string.repair_account_added, it)) }
        changes.accountsRemoved.forEach { Text(stringResource(R.string.repair_account_removed, it)) }
        Text(
            stringResource(R.string.repair_keeps),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
