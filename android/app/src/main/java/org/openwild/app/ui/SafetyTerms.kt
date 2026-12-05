package org.openwild.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.openwild.app.R

/** Full Terms of Use text, bundled in the app (res/raw/openwild_terms.txt) so it works offline. */
@Composable
private fun termsText(): String {
    val context = LocalContext.current
    return remember {
        runCatching { context.resources.openRawResource(R.raw.openwild_terms).bufferedReader().use { it.readText() } }
            .getOrDefault("")
    }
}

/** First-launch gate. Cannot be dismissed; "Agree and continue" stays off until the box is ticked. */
@Composable
fun DisclaimerDialog(onAccept: () -> Unit) {
    var checked by rememberSaveable { mutableStateOf(false) }
    var showTerms by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.disclaimer_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.disclaimer_body), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { showTerms = !showTerms }) {
                    Text(stringResource(if (showTerms) R.string.disclaimer_hide_terms else R.string.disclaimer_read_terms))
                }
                if (showTerms) Text(termsText(), style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Top) {
                    Checkbox(checked = checked, onCheckedChange = { checked = it })
                    Text(stringResource(R.string.disclaimer_check), Modifier.padding(top = 12.dp))
                }
            }
        },
        confirmButton = { Button(onClick = onAccept, enabled = checked) { Text(stringResource(R.string.disclaimer_accept)) } },
    )
}

/** Read-only copy of the Safety Notice and Terms, reachable from About. */
@Composable
fun TermsDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.terms_title), fontWeight = FontWeight.Bold) },
        text = { Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) { Text(termsText(), style = MaterialTheme.typography.bodySmall) } },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.terms_close)) } },
    )
}
