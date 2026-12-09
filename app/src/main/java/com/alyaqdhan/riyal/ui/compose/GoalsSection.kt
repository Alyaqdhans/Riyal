@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.alyaqdhan.riyal.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alyaqdhan.riyal.R
import com.alyaqdhan.riyal.core.Dates
import com.alyaqdhan.riyal.core.Money
import com.alyaqdhan.riyal.core.Numerals
import com.alyaqdhan.riyal.data.Goal
import com.alyaqdhan.riyal.data.Goals
import com.alyaqdhan.riyal.data.Txn
import com.alyaqdhan.riyal.ui.theme.successColor
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Goals, on Home under the budget: an amount to save towards, how much of it is put by,
 * and how long the rest takes at the rate money has been saved lately (in days when it
 * is close, else in months and, where salaries are in the records, in pay days).
 *
 * Like the budget, a plan for all of the money, so the app's filter does not narrow it.
 * Switched on in Settings; the card isn't drawn while goals are off.
 */
@Composable
fun GoalsCard(
    goals: List<Goal>,
    txns: List<Txn>,
    currency: String,
    onSave: (Goal) -> Unit,
    onDelete: (goalId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val estimates = remember(goals, txns) { goals.associate { it.id to Goals.estimate(it, txns) } }
    var editing by remember { mutableStateOf<Goal?>(null) }
    val fresh = { Goal(id = "", name = "", targetMinor = 0, currency = currency) }

    Card(modifier.fillMaxWidth()) {
        if (goals.isEmpty()) {
            NoGoals(onAdd = { editing = fresh() })
        } else {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.goals_title),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { editing = fresh() }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.goals_add))
                }
            }
            goals.forEach { goal ->
                key(goal.id) {
                    estimates[goal.id]?.let { GoalRow(goal, it) { editing = goal } }
                }
            }
            // What every estimate above goes by, so a date is never a figure from nowhere.
            val pace = goals.firstOrNull { it.currency == currency }?.let { estimates[it.id]?.monthlyMinor }
            if (pace != null && pace > 0) {
                MoneyAwareText(
                    stringResource(R.string.goal_pace, bidi(Money.format(pace, currency))),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                )
            }
        }
    }

    editing?.let { goal ->
        GoalEditor(
            goal = goal,
            savedMinor = estimates[goal.id]?.savedMinor ?: 0,
            onSave = {
                editing = null
                onSave(it)
            },
            onDelete = {
                editing = null
                onDelete(goal.id)
            },
            onDismiss = { editing = null },
        )
    }
}

/** Under two months away, the wait is told in days. */
private const val DAYS_SHOWN = 60

/** No goal yet: what one is for, and the tap that sets it. */
@Composable
private fun NoGoals(onAdd: () -> Unit) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_sym_flag),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.goals_none_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.goals_none_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        FilledTonalButton(onClick = onAdd, shapes = ButtonDefaults.shapes()) {
            MatchedIcon(R.drawable.ic_sym_add, MaterialTheme.typography.labelLarge, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.goals_add))
        }
    }
}

/** One goal: its name and how much of it is there, the bar, and when the rest will be. */
@Composable
private fun GoalRow(goal: Goal, estimate: Goals.Estimate, onClick: () -> Unit) {
    val tone = if (estimate.reached) successColor() else MaterialTheme.colorScheme.primary
    ListItem(
        onClick = onClick,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        supportingContent = {
            Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StillWaveBar(progress = { estimate.fraction }, color = tone, modifier = Modifier.fillMaxWidth())
                MoneyAwareText(
                    stringResource(
                        R.string.goal_progress,
                        bidi(Money.format(estimate.savedMinor, goal.currency)),
                        bidi(Money.format(goal.targetMinor, goal.currency)),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                GoalWhen(estimate, tone)
            }
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(goal.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            // Floored, so a goal one baisa short never reads 100%.
            Text(
                stringResource(R.string.an_percent, (estimate.fraction * 100).toInt()),
                style = MaterialTheme.typography.labelLarge,
                color = tone,
            )
        }
    }
}

/** When the rest will be saved, at the rate of the last full months. */
@Composable
private fun GoalWhen(estimate: Goals.Estimate, tone: Color) {
    val style = MaterialTheme.typography.labelMedium
    if (estimate.reached) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            MatchedIcon(R.drawable.ic_sym_check_circle, style, Modifier.size(14.dp), tint = tone)
            Text(stringResource(R.string.goal_reached), style = style, color = tone)
        }
        return
    }
    val monthly = estimate.monthlyMinor
    val days = estimate.daysLeft
    val months = estimate.monthsLeft
    val text = when {
        monthly == null -> stringResource(R.string.goal_no_pace)
        monthly <= 0 -> stringResource(R.string.goal_not_closer)
        days == null || months == null -> stringResource(R.string.goal_too_far)
        days < DAYS_SHOWN -> stringResource(R.string.goal_eta_days, counted(R.plurals.count_days, days))
        else -> {
            val at = remember(days) { LocalDate.now().plusDays(days.toLong()).format(Dates.pattern("MMMM uuuu")) }
            val wait = counted(R.plurals.count_months, months)
            val pays = estimate.salariesLeft
            if (pays != null) stringResource(R.string.goal_eta_salaries, wait, counted(R.plurals.count_salaries, pays), at)
            else stringResource(R.string.goal_eta_months, wait, at)
        }
    }
    Text(text, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * A goal's name, its amount and what is saved towards it now. Saying a different amount
 * saved starts the count again from now; leaving it as it was keeps the goal counting
 * from where it began.
 */
@Composable
private fun GoalEditor(
    goal: Goal,
    savedMinor: Long,
    onSave: (Goal) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isNew = goal.id.isBlank()
    val currency = goal.currency
    val plain = { minor: Long -> Money.toMajor(minor, currency).stripTrailingZeros().toPlainString() }
    var name by remember { mutableStateOf(goal.name) }
    var target by remember { mutableStateOf(if (isNew) "" else plain(goal.targetMinor)) }
    val savedBefore = remember { if (isNew) "" else plain(savedMinor) }
    var saved by remember { mutableStateOf(savedBefore) }
    var confirmDelete by remember { mutableStateOf(false) }
    val targetAmount = Numerals.decimal(target)?.takeIf { it.signum() > 0 }
    val savedAmount = if (saved.isBlank()) BigDecimal.ZERO else Numerals.decimal(saved)?.takeIf { it.signum() >= 0 }
    val pop = rememberDialogPop()

    AlertDialog(
        onDismissRequest = { pop.leave(onDismiss) },
        modifier = Modifier.popIn(pop),
        title = { Text(stringResource(if (isNew) R.string.goal_new else R.string.goal_edit)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.goal_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = target,
                    onValueChange = { target = it },
                    label = { Text(stringResource(R.string.goal_target)) },
                    suffix = { CurrencySign(currency) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = saved,
                    onValueChange = { saved = it },
                    label = { Text(stringResource(R.string.goal_saved)) },
                    suffix = { CurrencySign(currency) },
                    supportingText = { Text(stringResource(R.string.goal_saved_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!isNew) DeleteButton(onClick = { confirmDelete = true })
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && targetAmount != null && savedAmount != null,
                onClick = {
                    if (targetAmount != null && savedAmount != null) {
                        val named = goal.copy(name = name.trim(), targetMinor = Money.toMinor(targetAmount, currency))
                        val kept = if (isNew || saved != savedBefore) {
                            named.copy(startMinor = Money.toMinor(savedAmount, currency), sinceMillis = System.currentTimeMillis())
                        } else {
                            named
                        }
                        pop.leave { onSave(kept) }
                    }
                },
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = { pop.leave(onDismiss) }, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )

    if (confirmDelete) {
        val confirmPop = rememberDialogPop()
        AlertDialog(
            onDismissRequest = { confirmPop.leave { confirmDelete = false } },
            modifier = Modifier.popIn(confirmPop),
            title = { Text(stringResource(R.string.goal_delete_title)) },
            text = { Text(stringResource(R.string.goal_delete_body, goal.name)) },
            confirmButton = {
                ConfirmDeleteButton(stringResource(R.string.action_delete)) {
                    // The question goes, then the editor it was asked over.
                    confirmPop.leave {
                        confirmDelete = false
                        pop.leave(onDelete)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmPop.leave { confirmDelete = false } }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
