package com.kl.travel

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** The Settings choice for [UpdateCheck]. Play installs have nothing to choose. */
@Composable
fun UpdateCheckRow() {
    val context = LocalContext.current
    if (remember { UpdateCheck.fromPlayStore(context) }) {
        Text("Google Play updates this app.", style = MaterialTheme.typography.bodyMedium)
        return
    }
    var mode by remember { mutableStateOf(UpdateCheck.getMode(context)) }
    Column(Modifier.fillMaxWidth()) {
        Text(UpdateCheck.TITLE)
        UpdateCheck.MODES.forEachIndexed { i, m ->
            Row(
                Modifier.fillMaxWidth()
                    .selectable(selected = mode == m, role = Role.RadioButton) { mode = m; UpdateCheck.setMode(context, m) }
                    .padding(vertical = 6.dp)
                    .testTag("update_$m"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = mode == m, onClick = null)
                Text(UpdateCheck.LABELS[i], Modifier.padding(start = 10.dp))
            }
        }
    }
}
