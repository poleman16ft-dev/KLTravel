package com.kl.travel.planner.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneOffset

fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        // no browser installed: nothing sensible to do
    }
}

/** Clipboard-independent way to get the debug log out of the app -- hands it to whatever share targets
 *  Android offers (Messages, email, Drive, "Copy to..." on some phones, etc.) instead of relying only on
 *  the clipboard, which King Louie reported acting up. */
fun shareText(context: Context, text: String) {
    try {
        val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
        context.startActivity(Intent.createChooser(send, "Share debug log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        // no share target available: nothing sensible to do
    }
}

@Composable
fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    keyboard: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    supporting: String? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 2,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        supportingText = supporting?.let { { Text(it) } },
        trailingIcon = trailing,
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DropdownField(label: String, value: String, options: List<String>, modifier: Modifier = Modifier.fillMaxWidth(), onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }, modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
            modifier = Modifier.menuAnchor().fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o ->
                DropdownMenuItem(text = { Text(o.ifEmpty { "(none)" }) }, onClick = { onSelect(o); open = false })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, value: String, modifier: Modifier = Modifier.fillMaxWidth(), onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Field(label, value, onChange, modifier, trailing = { TextButton(onClick = { open = true }) { Text("Pick") } })
    if (open) {
        val state = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } }
        ) { DatePicker(state = state) }
    }
}

@Composable
fun SectionCard(title: String, step: Int? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (step != null) Text("$step", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

/** A bright, hard-to-miss card for "this needs your attention right now" states (a Google setting to
 *  flip, a step to finish, a token to fix) -- these used to be plain body text sitting among a wall of
 *  other settings text and were easy to scroll right past. */
@Composable
fun AlertCard(background: Color, content: Color, body: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = background, contentColor = content)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = body)
    }
}

/** Shows the results of "Fix sheet" (v1.7.62) -- what was restructured to match the template, what was
 *  filled in automatically (Places/Flight lookups, recognized chains), and -- the part King Louie
 *  specifically asked for ("Let me know what was not fixed in a report") -- what still needs his own
 *  attention and why. Follows PickDialog's own plain AlertDialog pattern above. */
@Composable
fun FixReportDialog(report: SheetFixReport, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Fix sheet report") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (report.structural.isEmpty() && report.filled.isEmpty() && report.unresolved.isEmpty()) {
                    Text("Nothing to do -- the sheet already matched the template with no blanks this could fill.", style = MaterialTheme.typography.bodyMedium)
                }
                if (report.structural.isNotEmpty()) {
                    Text("Restructured", style = MaterialTheme.typography.titleSmall)
                    report.structural.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                }
                if (report.filled.isNotEmpty()) {
                    Text("Filled in", style = MaterialTheme.typography.titleSmall)
                    report.filled.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                }
                if (report.unresolved.isNotEmpty()) {
                    Text("Needs your attention", style = MaterialTheme.typography.titleSmall)
                    report.unresolved.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun PickDialog(pick: PickList, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pick.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                pick.options.forEach { o ->
                    TextButton(onClick = o.apply, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth()) {
                            Text(o.label, style = MaterialTheme.typography.titleSmall)
                            if (o.detail.isNotBlank()) Text(o.detail, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/**
 * 5.11.0: Cost with its currency next to it, and "Already paid" (with the day). Not paid = paid at the event, so KL
 * Travel converts it at today's rate; paid = converted at that day's rate. [show] is the "Show costs in" currency,
 * which a blank currency means.
 */
@Composable
fun CostFields(cost: String, currency: String, paid: String, show: String, onChange: (cost: String, currency: String, paid: String) -> Unit) {
    val cur = currency.ifBlank { show }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Field("Cost", cost, { onChange(it, currency, paid) }, Modifier.weight(1f), keyboard = KeyboardType.Decimal,
            supporting = "Number only, like 25000")
        DropdownField("Currency", cur, (listOf(cur) + com.kl.travel.planner.core.Money.COMMON).distinct(),
            Modifier.width(120.dp).testTag("cost_currency")) { onChange(cost, it, paid) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Checkbox(checked = paid.isNotBlank(), modifier = Modifier.testTag("cost_paid"),
            onCheckedChange = { onChange(cost, currency, if (it) java.time.LocalDate.now().toString() else "") })
        Text(if (paid.isBlank()) "Already paid? (not paid = pay at the event, shown at today's rate)" else "Already paid",
            style = MaterialTheme.typography.bodySmall)
    }
    if (paid.isNotBlank()) DateField("Paid on", paid) { onChange(cost, currency, it) }
}
