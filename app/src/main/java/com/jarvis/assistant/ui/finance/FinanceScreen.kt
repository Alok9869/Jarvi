package com.jarvis.assistant.ui.finance

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.data.db.CategoryEntity
import com.jarvis.assistant.data.db.SavingsGoalEntity
import com.jarvis.assistant.data.db.TransactionEntity
import com.jarvis.assistant.engine.Money
import com.jarvis.assistant.ui.components.ConfirmDialog
import com.jarvis.assistant.ui.components.EmptyHint
import com.jarvis.assistant.ui.components.GlowProgress
import com.jarvis.assistant.ui.components.Panel
import com.jarvis.assistant.ui.components.ScreenTitle
import com.jarvis.assistant.ui.components.StatLine
import com.jarvis.assistant.ui.theme.LocalJarvisColors
import com.jarvis.assistant.util.Fmt
import com.jarvis.assistant.util.toEpochMillis
import com.jarvis.assistant.util.toLocalDateTime
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FinanceScreen(vm: FinanceViewModel) {
    val c = LocalJarvisColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by vm.summary.collectAsStateWithLifecycle()
    val trend by vm.trend.collectAsStateWithLifecycle()
    val cats by vm.categories.collectAsStateWithLifecycle()
    val budgets by vm.budgets.collectAsStateWithLifecycle()
    val goals by vm.goals.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.searchResults.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()

    var menu by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var editingTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var deletingTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var budgetFor by remember { mutableStateOf<String?>(null) }
    var editingGoal by remember { mutableStateOf<SavingsGoalEntity?>(null) }
    var manageCats by remember { mutableStateOf(false) }

    val colorOf: (String) -> Color = { name -> Color(cats.firstOrNull { it.name == name }?.colorArgb ?: 0xFF94A3B8L) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            val csv = vm.exportCsv()
            val ok = runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray()) } }.isSuccess
            Toast.makeText(context, if (ok) "Transactions exported" else "Export failed", Toast.LENGTH_SHORT).show()
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
            if (text != null) vm.importCsv(text) else Toast.makeText(context, "Couldn't read that file", Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(message) { message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); vm.message.value = null } }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                ScreenTitle("Finance", s.month.format(Fmt.month)) {
                    IconButton(onClick = { vm.shiftMonth(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month", tint = c.textSecondary) }
                    IconButton(onClick = { vm.shiftMonth(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month", tint = c.textSecondary) }
                    IconButton(onClick = { searching = !searching; if (!searching) vm.query.value = "" }) { Icon(if (searching) Icons.Filled.Close else Icons.Filled.Search, "Search", tint = c.textSecondary) }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More", tint = c.textSecondary) }
                        DropdownMenu(menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Export CSV") }, onClick = { menu = false; exportLauncher.launch("jarvis-transactions-${LocalDate.now()}.csv") })
                            DropdownMenuItem(text = { Text("Import CSV") }, onClick = { menu = false; importLauncher.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream")) })
                            DropdownMenuItem(text = { Text("Manage categories") }, onClick = { menu = false; manageCats = true })
                        }
                    }
                }
            }
            if (searching) {
                item {
                    OutlinedTextField(query, { vm.query.value = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), placeholder = { Text("Search notes or categories") }, singleLine = true)
                }
                if (query.isNotBlank() && results.isEmpty()) item { EmptyHint("No matching transactions.", Modifier.padding(horizontal = 16.dp)) }
                items(results, key = { "s${it.id}" }) { TxRow(it, colorOf(it.category), onClick = { editingTx = it }, onDelete = { deletingTx = it }) }
            } else {
                item {
                    Panel(Modifier.padding(horizontal = 16.dp), title = "Overview") {
                        StatLine("Income", Money.format(s.income), valueColor = c.success)
                        StatLine("Expenses", Money.format(s.expense), valueColor = c.error)
                        StatLine("Balance", Money.format(s.income - s.expense))
                    }
                }
                item {
                    Panel(Modifier.padding(horizontal = 16.dp), title = "Spending by category") {
                        if (s.byCategory.isEmpty()) EmptyHint("No expenses this month. Tap + or say “Add 200 rupees for food”.")
                        else Row(verticalAlignment = Alignment.CenterVertically) {
                            Donut(s.byCategory.map { it.total }, s.byCategory.map { colorOf(it.category) }, Modifier.size(120.dp))
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                s.byCategory.take(6).forEach { ct ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(8.dp).clip(CircleShape).background(colorOf(ct.category)))
                                        Spacer(Modifier.width(6.dp))
                                        StatLine(ct.category, Money.format(ct.total))
                                    }
                                }
                            }
                        }
                    }
                }
                item {
                    Panel(Modifier.padding(horizontal = 16.dp), title = "Six-month trend") {
                        TrendBars(trend.map { it.second }, trend.map { it.first.month.getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH) })
                        if (trend.size >= 2) {
                            val prev = trend[trend.size - 2].second
                            val cur = trend.last().second
                            if (prev > 0) {
                                val pct = (cur - prev) / prev * 100
                                Text(
                                    "%s%.0f%% vs previous month".format(if (pct >= 0) "+" else "", pct),
                                    style = MaterialTheme.typography.bodySmall, color = if (pct > 0) c.warning else c.success,
                                )
                            }
                        }
                    }
                }
                item {
                    Panel(Modifier.padding(horizontal = 16.dp), title = "Monthly budgets", trailing = { TextButton(onClick = { budgetFor = "" }) { Text("Set") } }) {
                        if (budgets.isEmpty()) EmptyHint("No budgets yet. Set one to track remaining amounts by voice.")
                        val totals = s.byCategory.associate { it.category to it.total }
                        budgets.forEach { b ->
                            val spent = totals[b.category] ?: 0.0
                            Column(Modifier.clickable { budgetFor = b.category }.padding(vertical = 4.dp)) {
                                StatLine(b.category, "${Money.format(spent)} / ${Money.format(b.monthlyLimit)}", valueColor = if (spent > b.monthlyLimit) c.error else c.textPrimary)
                                GlowProgress((spent / b.monthlyLimit).toFloat(), over = spent > b.monthlyLimit)
                                Text(
                                    if (spent <= b.monthlyLimit) "${Money.format(b.monthlyLimit - spent)} left" else "${Money.format(spent - b.monthlyLimit)} over",
                                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                                )
                            }
                        }
                    }
                }
                item {
                    Panel(Modifier.padding(horizontal = 16.dp), title = "Savings goals", trailing = { TextButton(onClick = { editingGoal = SavingsGoalEntity(name = "", target = 0.0) }) { Text("Add") } }) {
                        if (goals.isEmpty()) EmptyHint("No savings goals yet.")
                        goals.forEach { g ->
                            Column(Modifier.clickable { editingGoal = g }.padding(vertical = 4.dp)) {
                                StatLine(g.name, "${Money.format(g.saved)} / ${Money.format(g.target)}")
                                GlowProgress((g.saved / g.target).toFloat())
                            }
                        }
                    }
                }
                item { Text("TRANSACTIONS", style = MaterialTheme.typography.titleSmall, color = c.primary, modifier = Modifier.padding(horizontal = 16.dp)) }
                if (s.transactions.isEmpty()) item { EmptyHint("No transactions in ${s.month.format(Fmt.month)}.", Modifier.padding(horizontal = 16.dp)) }
                items(s.transactions, key = { it.id }) { TxRow(it, colorOf(it.category), onClick = { editingTx = it }, onDelete = { deletingTx = it }) }
            }
        }
        FloatingActionButton(
            onClick = { editingTx = TransactionEntity(amount = 0.0, isIncome = false, category = cats.firstOrNull()?.name ?: "Other", occurredAt = System.currentTimeMillis()) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp), containerColor = c.primary, contentColor = Color.Black,
        ) { Icon(Icons.Filled.Add, "Add transaction") }
    }

    editingTx?.let { tx -> TransactionEditor(tx, cats, onSave = { vm.save(it); editingTx = null }, onDismiss = { editingTx = null }) }
    deletingTx?.let { tx -> ConfirmDialog("Delete transaction?", "${Money.format(tx.amount)} · ${tx.category}. This can't be undone.", "Delete", onConfirm = { vm.delete(tx) }, onDismiss = { deletingTx = null }) }
    budgetFor?.let { cat -> BudgetEditor(cat, cats.map { it.name }, budgets.firstOrNull { it.category == cat }?.monthlyLimit, onSave = { n, v -> vm.setBudget(n, v); budgetFor = null }, onDismiss = { budgetFor = null }) }
    editingGoal?.let { g -> GoalEditor(g, onSave = { vm.saveGoal(it); editingGoal = null }, onDelete = { vm.deleteGoal(g.id); editingGoal = null }, onDismiss = { editingGoal = null }) }
    if (manageCats) CategoryManager(cats, onAdd = { vm.addCategory(it) }, onDelete = { vm.deleteCategory(it) }, onDismiss = { manageCats = false })
}

@Composable
private fun TxRow(tx: TransactionEntity, color: Color, onClick: () -> Unit, onDelete: () -> Unit) {
    val c = LocalJarvisColors.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(if (tx.isIncome) c.success else color))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(tx.note.ifBlank { tx.category }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${tx.category} · ${tx.occurredAt.toLocalDateTime().format(Fmt.dateTime)}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        Text((if (tx.isIncome) "+" else "−") + Money.format(tx.amount), color = if (tx.isIncome) c.success else c.textPrimary, style = MaterialTheme.typography.bodyLarge)
        IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Delete", tint = c.textSecondary) }
    }
}

@Composable
private fun Donut(values: List<Double>, colors: List<Color>, modifier: Modifier) {
    val total = values.sum().takeIf { it > 0 } ?: 1.0
    Canvas(modifier) {
        val stroke = size.minDimension * 0.16f
        val d = size.minDimension - stroke
        var start = -90f
        values.forEachIndexed { i, v ->
            val sweep = (v / total * 360f).toFloat()
            drawArc(colors[i], start, (sweep - 1.5f).coerceAtLeast(0.5f), false, Offset(stroke / 2, stroke / 2), Size(d, d), style = Stroke(stroke, cap = StrokeCap.Butt))
            start += sweep
        }
    }
}

@Composable
private fun TrendBars(values: List<Double>, labels: List<String>) {
    val c = LocalJarvisColors.current
    val max = values.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    Canvas(Modifier.fillMaxWidth().height(110.dp)) {
        if (values.isEmpty()) return@Canvas
        val slot = size.width / values.size
        val bw = slot * 0.5f
        values.forEachIndexed { i, v ->
            val h = (v / max * (size.height - 8f)).toFloat()
            val last = i == values.lastIndex
            drawRoundRect(
                if (last) c.primary else c.primary.copy(alpha = 0.35f),
                topLeft = Offset(i * slot + (slot - bw) / 2, size.height - h), size = Size(bw, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
            )
        }
    }
    Row(Modifier.fillMaxWidth()) { labels.forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = c.textSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransactionEditor(initial: TransactionEntity, categories: List<CategoryEntity>, onSave: (TransactionEntity) -> Unit, onDismiss: () -> Unit) {
    val c = LocalJarvisColors.current
    val context = LocalContext.current
    var amount by remember { mutableStateOf(if (initial.amount > 0) initial.amount.toBigDecimal().stripTrailingZeros().toPlainString() else "") }
    var isIncome by remember { mutableStateOf(initial.isIncome) }
    var category by remember { mutableStateOf(initial.category) }
    var note by remember { mutableStateOf(initial.note) }
    var date by remember { mutableStateOf(initial.occurredAt.toLocalDateTime().toLocalDate()) }
    val parsed = amount.replace(",", "").toDoubleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = c.panel,
        title = { Text(if (initial.id == 0L) "Add transaction" else "Edit transaction") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!isIncome, { isIncome = false }, label = { Text("Expense") })
                    FilterChip(isIncome, { isIncome = true; category = "Income" }, label = { Text("Income") })
                }
                OutlinedTextField(amount, { amount = it }, label = { Text("Amount (₹)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it }, label = { Text(if (isIncome) "Source" else "Note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (!isIncome) {
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        categories.forEach { cat -> FilterChip(category == cat.name, { category = cat.name }, label = { Text(cat.name) }) }
                    }
                }
                OutlinedButton(onClick = {
                    android.app.DatePickerDialog(context, { _, y, m, d -> date = LocalDate.of(y, m + 1, d) }, date.year, date.monthValue - 1, date.dayOfMonth).show()
                }) { Text(date.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))) }
            }
        },
        confirmButton = {
            TextButton(enabled = parsed != null && parsed > 0, onClick = {
                val original = initial.occurredAt.toLocalDateTime()
                val at = if (date == original.toLocalDate()) original else LocalDateTime.of(date, LocalTime.NOON)
                onSave(initial.copy(amount = parsed!!, isIncome = isIncome, category = if (isIncome) "Income" else category, note = note.trim(), occurredAt = at.toEpochMillis()))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BudgetEditor(initialCategory: String, categories: List<String>, current: Double?, onSave: (String, Double?) -> Unit, onDismiss: () -> Unit) {
    var category by remember { mutableStateOf(initialCategory.ifBlank { categories.firstOrNull().orEmpty() }) }
    var amount by remember { mutableStateOf(current?.toBigDecimal()?.stripTrailingZeros()?.toPlainString().orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = LocalJarvisColors.current.panel,
        title = { Text("Monthly budget") },
        text = {
            Column {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    categories.filter { it != "Income" }.forEach { FilterChip(category == it, { category = it }, label = { Text(it) }) }
                }
                OutlinedTextField(amount, { amount = it }, label = { Text("Limit per month (₹)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Text("Leave empty to remove the budget.", style = MaterialTheme.typography.bodySmall, color = LocalJarvisColors.current.textSecondary)
            }
        },
        confirmButton = { TextButton(enabled = category.isNotBlank(), onClick = { onSave(category, amount.replace(",", "").toDoubleOrNull()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun GoalEditor(initial: SavingsGoalEntity, onSave: (SavingsGoalEntity) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var target by remember { mutableStateOf(if (initial.target > 0) initial.target.toBigDecimal().stripTrailingZeros().toPlainString() else "") }
    var saved by remember { mutableStateOf(initial.saved.toBigDecimal().stripTrailingZeros().toPlainString()) }
    var add by remember { mutableStateOf("") }
    val t = target.replace(",", "").toDoubleOrNull()
    val sv = saved.replace(",", "").toDoubleOrNull() ?: 0.0
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = LocalJarvisColors.current.panel,
        title = { Text(if (initial.id == 0L) "New savings goal" else initial.name) },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("Goal name") }, singleLine = true)
                OutlinedTextField(target, { target = it }, label = { Text("Target (₹)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(saved, { saved = it }, label = { Text("Saved so far (₹)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                if (initial.id != 0L) OutlinedTextField(add, { add = it }, label = { Text("Add contribution (₹)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                if (initial.id != 0L) TextButton(onClick = onDelete) { Text("Delete goal", color = LocalJarvisColors.current.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && t != null && t > 0, onClick = {
                onSave(initial.copy(name = name.trim(), target = t!!, saved = sv + (add.replace(",", "").toDoubleOrNull() ?: 0.0)))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun CategoryManager(cats: List<CategoryEntity>, onAdd: (String) -> Unit, onDelete: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = LocalJarvisColors.current.panel,
        title = { Text("Spending categories") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                cats.forEach { cat ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(Color(cat.colorArgb)))
                        Spacer(Modifier.width(8.dp))
                        Text(cat.name, Modifier.weight(1f))
                        IconButton(onClick = { confirm = cat.name }) { Icon(Icons.Filled.Delete, "Delete ${cat.name}") }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(name, { name = it }, label = { Text("New category") }, singleLine = true, modifier = Modifier.weight(1f))
                    IconButton(onClick = { onAdd(name); name = "" }, enabled = name.isNotBlank()) { Icon(Icons.Filled.Add, "Add category") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
    confirm?.let { n ->
        ConfirmDialog("Delete category “$n”?", "Existing transactions keep their category name. Its budget is removed.", "Delete", onConfirm = { onDelete(n) }, onDismiss = { confirm = null })
    }
}
