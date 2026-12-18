package org.openwild.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.openwild.app.BuildConfig
import org.openwild.app.R
import org.openwild.app.core.OnlineBudget
import org.openwild.app.core.OnlineFailure
import org.openwild.app.core.OnlineSearchGate
import org.openwild.app.core.OnlineUnlock
import org.openwild.app.core.UnlockStore
import org.openwild.app.core.blockingOnline
import java.net.HttpURLConnection
import java.net.URL

/**
 * Manages the $4.99 beta unlock for OpenWild's online search.
 * Stores only the opaque signed unlock token in private SharedPreferences (allowBackup=false); no account or PII.
 */
class OnlineSearchUnlock(app: Context) {
    data class State(
        val unlocked: Boolean = false,
        val verifying: Boolean = false,
        val error: String? = null,
        val justUnlocked: Boolean = false,
    )

    private val prefs = app.getSharedPreferences("online_unlock", Context.MODE_PRIVATE)
    private val gate = OnlineSearchGate(object : UnlockStore {
        override fun readToken(): String? = prefs.getString("token", null)
        override fun writeToken(token: String?) {
            prefs.edit().apply {
                if (token == null) remove("token") else putString("token", token)
            }.apply()
        }
    })

    private val _state = MutableStateFlow(State(unlocked = gate.isUnlocked))
    val state = _state.asStateFlow()

    val isUnlocked: Boolean get() = gate.isUnlocked
    val token: String? get() = gate.token

    fun clearError() = _state.update { it.copy(error = null) }
    fun dismissUnlockedNotice() = _state.update { it.copy(justUnlocked = false) }

    fun clear() {
        gate.clear()
        _state.value = State(unlocked = false)
    }

    /**
     * Opens the configured Stripe checkout URL in the browser.
     * Returns true if a live checkout URL was opened, or false if checkout is not enabled in this build.
     */
    fun openCheckout(context: Context): Boolean {
        if (!BuildConfig.USE_EXTERNAL_CHECKOUT) return false
        val url = BuildConfig.ONLINE_SEARCH_CHECKOUT_URL.trim()
        if (url.isEmpty() || !url.startsWith("https://")) return false
        return runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    /**
     * Verifies a pasted unlock code or `openwild://unlock?token=...` link against the relay and saves it locally.
     */
    suspend fun verifyAndSave(rawInput: String): Boolean {
        val candidate = OnlineUnlock.extractToken(rawInput)
        if (candidate == null) {
            _state.update { it.copy(verifying = false, error = "Invalid unlock code format. Paste the full code starting with OW1.") }
            return false
        }
        _state.update { it.copy(verifying = true, error = null) }
        return try {
            val ok = verifyWithRelay(candidate)
            if (ok) {
                gate.saveToken(candidate)
                _state.value = State(unlocked = true, verifying = false, error = null, justUnlocked = true)
                true
            } else {
                _state.update { it.copy(verifying = false, error = "Unlock code was not accepted. Check the code or restore from your receipt.") }
                false
            }
        } catch (e: Throwable) {
            val why = OnlineFailure.fromThrowable(e)
            val msg = when (why) {
                OnlineFailure.NO_CONNECTION -> "No internet connection. Connect once to verify your unlock code."
                OnlineFailure.TIMED_OUT -> "Verification timed out. Please try again."
                OnlineFailure.PAYMENT_REQUIRED -> "Unlock code is invalid or refunded."
                else -> "Could not verify unlock code right now. Please try again."
            }
            _state.update { it.copy(verifying = false, error = msg) }
            false
        }
    }

    private suspend fun verifyWithRelay(token: String): Boolean = blockingOnline(15_000L) { abort ->
        val url = URL(VERIFY_ENDPOINT)
        val conn = url.openConnection() as HttpURLConnection
        abort.register { conn.disconnect() }
        try {
            val payload = JSONObject().put("token", token).toString().toByteArray()
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.useCaches = false
            conn.connectTimeout = OnlineBudget.CONNECT_MS
            conn.readTimeout = OnlineBudget.READ_MS
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("User-Agent", "OpenWild/" + BuildConfig.VERSION_NAME)
            conn.setFixedLengthStreamingMode(payload.size)
            conn.outputStream.use { it.write(payload) }
            val code = conn.responseCode
            if (code == 200) {
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                runCatching { JSONObject(text).optBoolean("ok", false) }.getOrDefault(false)
            } else if (code == 402 || code == 401) {
                false
            } else {
                throw org.openwild.app.core.OnlineException(
                    OnlineFailure.fromHttp(code) ?: OnlineFailure.FAILED,
                    "Verify failed ($code)",
                )
            }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val VERIFY_ENDPOINT = "https://openwild-relay.q-21f.workers.dev/v1/unlock/verify"
    }
}

/** Dialog to paste an unlock code or `openwild://unlock?token=...` link and verify it with the relay. */
@Composable
fun UnlockCodeDialog(unlock: OnlineSearchUnlock, onDismiss: () -> Unit) {
    val st by unlock.state.collectAsState()
    var code by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = { if (!st.verifying) { unlock.clearError(); onDismiss() } },
        title = { Text(stringResource(R.string.paywall_enter_code_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.paywall_enter_code_body), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it; unlock.clearError() },
                    label = { Text(stringResource(R.string.paywall_code_label)) },
                    placeholder = { Text("OW1.…") },
                    singleLine = true,
                    enabled = !st.verifying,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (st.verifying) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(stringResource(R.string.paywall_verifying), style = MaterialTheme.typography.bodySmall)
                    }
                }
                st.error?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !st.verifying && code.isNotBlank(),
                onClick = {
                    scope.launch {
                        if (unlock.verifyAndSave(code)) onDismiss()
                    }
                },
            ) { Text(stringResource(R.string.paywall_verify_button)) }
        },
        dismissButton = {
            TextButton(enabled = !st.verifying, onClick = { unlock.clearError(); onDismiss() }) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

/** Friendly $4.99 beta unlock prompt shown inside OnlineIdCard when online search is locked. */
@Composable
fun OnlineSearchPaywallBlock(unlock: OnlineSearchUnlock) {
    val context = LocalContext.current
    var showCodeDialog by remember { mutableStateOf(false) }
    var checkoutNotice by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.paywall_free_note), style = MaterialTheme.typography.bodySmall)
        Text(
            stringResource(R.string.paywall_beta_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (BuildConfig.USE_EXTERNAL_CHECKOUT) {
            Button(
                onClick = {
                    if (!unlock.openCheckout(context)) checkoutNotice = true
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Lock, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.paywall_unlock_button))
            }
        }
        if (checkoutNotice) {
            Text(
                stringResource(R.string.paywall_checkout_pending),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(
            onClick = { showCodeDialog = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Filled.Key, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.paywall_restore_button))
        }
    }

    if (showCodeDialog) {
        UnlockCodeDialog(unlock = unlock, onDismiss = { showCodeDialog = false })
    }
}

/** Status & restore section shown in AboutScreen so users can unlock or restore without taking a photo first. */
@Composable
fun OnlineSearchAboutBlock(unlock: OnlineSearchUnlock) {
    val st by unlock.state.collectAsState()
    val context = LocalContext.current
    var showCodeDialog by remember { mutableStateOf(false) }
    var checkoutNotice by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (st.unlocked) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.paywall_unlocked_status), fontWeight = FontWeight.SemiBold)
            }
            Text(stringResource(R.string.paywall_unlocked_detail), style = MaterialTheme.typography.bodySmall)
        } else {
            Text(stringResource(R.string.paywall_free_note), style = MaterialTheme.typography.bodySmall)
            if (BuildConfig.USE_EXTERNAL_CHECKOUT) {
                Button(
                    onClick = { if (!unlock.openCheckout(context)) checkoutNotice = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.paywall_unlock_button)) }
            }
            if (checkoutNotice) {
                Text(
                    stringResource(R.string.paywall_checkout_pending),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(
                onClick = { showCodeDialog = true },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.paywall_restore_button)) }
        }
    }

    if (showCodeDialog) {
        UnlockCodeDialog(unlock = unlock, onDismiss = { showCodeDialog = false })
    }
}
