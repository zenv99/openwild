package org.openwild.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.openwild.app.R
import org.openwild.app.core.KingdomFilter
import org.openwild.app.core.OnlineConsensus
import org.openwild.app.core.OnlineFailure
import kotlin.math.roundToInt

/**
 * One "Identify online" button. Every online source the app has runs at the same time, each with its own
 * time limit; one that fails or times out never hides the others. The on-device answer stays on screen.
 */
class OnlineId(private val scope: CoroutineScope, val plantNet: PlantNet, val deep: OnlineCheck, private val isUnlocked: () -> Boolean = { true }) {
    enum class Source { PLANTNET, DEEP }

    sealed interface Src {
        data object Off : Src
        data class Working(val since: Long, val done: Int = 0, val total: Int = 0, val uploading: Boolean = false) : Src
        data object Answered : Src
        data class Unavailable(val why: OnlineFailure) : Src
        data object Stopped : Src
    }

    data class State(
        val started: Boolean = false,
        val plantNet: Src = Src.Off,
        val deep: Src = Src.Off,
        val plantNetAnswer: PlantNet.Answer? = null,
        val deepAnswer: List<OnlineCheck.Candidate> = emptyList(),
    ) {
        val running: Boolean get() = plantNet is Src.Working || deep is Src.Working
    }

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()
    private val jobs = HashMap<Source, Job>()
    private var last: Triple<String, List<Photo>, String>? = null

    fun start(regionId: String, photos: List<Photo>, offlineTop: String) {
        cancelJobs()
        if (!isUnlocked()) {
            _state.value = State(
                started = false,
                plantNet = Src.Unavailable(OnlineFailure.PAYMENT_REQUIRED),
                deep = Src.Unavailable(OnlineFailure.PAYMENT_REQUIRED),
            )
            return
        }
        last = Triple(regionId, photos, offlineTop)
        _state.value = State(started = true)
        Source.entries.forEach { launch(it) }
    }

    fun retry(source: Source) {
        if (last == null) return
        jobs.remove(source)?.cancel()
        launch(source)
    }

    /** Stops every source still working. Answers already in stay. */
    fun cancel() {
        cancelJobs()
        _state.update { s ->
            s.copy(
                plantNet = if (s.plantNet is Src.Working) Src.Stopped else s.plantNet,
                deep = if (s.deep is Src.Working) Src.Stopped else s.deep,
            )
        }
    }

    fun reset() {
        cancelJobs()
        last = null
        _state.value = State()
    }

    private fun cancelJobs() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
    }

    private fun set(source: Source, src: Src) = _state.update {
        if (source == Source.PLANTNET) it.copy(plantNet = src) else it.copy(deep = src)
    }

    private fun launch(source: Source) {
        val (regionId, photos, offlineTop) = last ?: return
        val now = System.currentTimeMillis()
        when (source) {
            Source.PLANTNET -> {
                plantNet.readiness()?.let { set(source, Src.Unavailable(it)); return }
                set(source, Src.Working(now))
                jobs[source] = scope.launch {
                    try {
                        val a = plantNet.identify(photos)
                        _state.update { it.copy(plantNet = Src.Answered, plantNetAnswer = a) }
                    } catch (e: Throwable) {
                        if (e is CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                        set(source, Src.Unavailable(OnlineFailure.fromThrowable(e)))
                    }
                }
            }
            Source.DEEP -> {
                if (!deep.available) { set(source, Src.Unavailable(OnlineFailure.NOT_SET_UP)); return }
                if (!deep.unlocked) { set(source, Src.Unavailable(OnlineFailure.PAYMENT_REQUIRED)); return }
                set(source, Src.Working(now, 0, minOf(photos.size, 6), uploading = true))
                jobs[source] = scope.launch {
                    try {
                        val id = deep.upload(regionId, photos, offlineTop) { d, t -> set(source, Src.Working(now, d, t, uploading = true)) }
                        set(source, Src.Working(now))
                        val j = deep.await(id)
                        _state.update { it.copy(deep = Src.Answered, deepAnswer = OnlineCheck.candidates(j)) }
                    } catch (e: Throwable) {
                        if (e is CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                        set(source, Src.Unavailable(OnlineFailure.fromThrowable(e)))
                    }
                }
            }
        }
    }

    companion object {
        const val DEVICE = "device"
        const val PLANTNET = "plantnet"
        const val DEEP = "deep"

        /** Every answer in, merged with the on-device top results. */
        fun merge(device: List<OnlineConsensus.Pick>, s: State): OnlineConsensus.Outcome {
            val answers = buildList {
                add(OnlineConsensus.SourceAnswer(DEVICE, OnlineConsensus.Family.OPENWILD, device, minTopScore = 0.3))
                s.plantNetAnswer?.let { a ->
                    add(OnlineConsensus.SourceAnswer(PLANTNET, OnlineConsensus.Family.PLANTNET,
                        a.hits.map { OnlineConsensus.Pick(it.scientific, it.common, it.score) }))
                }
                if (s.deepAnswer.isNotEmpty()) {
                    add(OnlineConsensus.SourceAnswer(DEEP, OnlineConsensus.Family.OPENWILD,
                        s.deepAnswer.map { OnlineConsensus.Pick(it.scientific, it.common, it.score) }))
                }
            }
            return OnlineConsensus.merge(answers)
        }
    }
}

@Composable
private fun sourceName(id: String): String = stringResource(
    when (id) {
        OnlineId.PLANTNET -> R.string.oid_src_plantnet
        OnlineId.DEEP -> R.string.oid_src_deep
        else -> R.string.oid_src_device
    },
)

private fun failureText(f: OnlineFailure): Int = when (f) {
    OnlineFailure.NO_CONNECTION -> R.string.oid_fail_offline
    OnlineFailure.TIMED_OUT -> R.string.oid_fail_timeout
    OnlineFailure.BUSY -> R.string.oid_fail_busy
    OnlineFailure.NO_KEY -> R.string.oid_fail_key
    OnlineFailure.PAYMENT_REQUIRED -> R.string.oid_fail_paywall
    OnlineFailure.NOT_RECOGNIZED -> R.string.oid_fail_none
    OnlineFailure.NOT_SET_UP -> R.string.oid_fail_off
    OnlineFailure.FAILED -> R.string.oid_fail_other
}

@Composable
fun OnlineIdCard(state: UiState, vm: AppViewModel) {
    val oid = vm.onlineId
    val unlock = vm.onlineUnlock
    val unlockState by unlock.state.collectAsState()
    val res = state.result ?: return
    val pack = vm.pack ?: return
    val s by oid.state.collectAsState()
    var asking by remember { mutableStateOf(false) }
    val sp = pack.species
    val offlineTop = sp.scientificNames[res.result.top]
    val fungi = state.filter == KingdomFilter.FUNGI

    fun go() = oid.start(pack.regionId, state.photos, offlineTop)

    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Cloud, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(if (unlockState.unlocked) R.string.oid_title else R.string.paywall_title),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (!unlockState.unlocked) {
                OnlineSearchPaywallBlock(unlock)
            } else if (!s.started) {
                Text(stringResource(R.string.oid_pitch), style = MaterialTheme.typography.bodySmall)
                if (fungi) {
                    Text(stringResource(R.string.plantnet_fungi_note), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                AngleGuide(state.photos, fungi || sp.isFungus.getOrNull(res.result.top) == true, vm)
                Button(
                    onClick = { if (!oid.deep.optedIn) asking = true else go() },
                    enabled = state.photos.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.oid_button)) }
                if (oid.deep.optedIn) {
                    var on by remember { mutableStateOf(true) }
                    if (on) TextButton(onClick = { oid.deep.optOut(); on = false }) {
                        Text(stringResource(R.string.online_turn_off), style = MaterialTheme.typography.labelSmall)
                    }
                }
            } else {
                SourceRow(OnlineId.PLANTNET, s.plantNet) { oid.retry(OnlineId.Source.PLANTNET) }
                SourceRow(OnlineId.DEEP, s.deep) { oid.retry(OnlineId.Source.DEEP) }
                if (s.running) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    OutlinedButton(onClick = oid::cancel, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.oid_cancel))
                    }
                }
                val answered = s.plantNetAnswer != null || s.deepAnswer.isNotEmpty()
                if (answered) {
                    val device = res.candidates.take(5).map {
                        OnlineConsensus.Pick(sp.scientificNames[it.index], sp.commonNames[it.index], it.prob)
                    }
                    val outcome = remember(s, res) { OnlineId.merge(device, s) }
                    // Strict confirmation tiers: every check, the scores, the angles, and the side-by-side check.
                    val confirmKey = s.plantNetAnswer to s.deepAnswer
                    var verdict by remember(confirmKey) { mutableStateOf<org.openwild.app.core.OnlineConfirm.Verdict?>(null) }
                    var sporePrint by remember(confirmKey) { mutableStateOf(org.openwild.app.core.OnlineConfirm.FeatureAnswer.UNCHECKED) }
                    var keyFeatures by remember(confirmKey) { mutableStateOf(org.openwild.app.core.OnlineConfirm.FeatureAnswer.UNCHECKED) }
                    var verifying by remember { mutableStateOf(false) }
                    val confirmAnswers = mapOf(
                        org.openwild.app.core.OnlineConfirm.Source.PLANTNET to org.openwild.app.core.OnlineConfirm.Answer(
                            org.openwild.app.core.OnlineConfirm.Source.PLANTNET,
                            s.plantNetAnswer?.hits?.map { it.scientific to it.score }.orEmpty(),
                        ),
                        org.openwild.app.core.OnlineConfirm.Source.DEEP to org.openwild.app.core.OnlineConfirm.Answer(
                            org.openwild.app.core.OnlineConfirm.Source.DEEP,
                            s.deepAnswer.map { it.scientific to it.score },
                        ),
                        org.openwild.app.core.OnlineConfirm.Source.OFFLINE to org.openwild.app.core.OnlineConfirm.Answer(
                            org.openwild.app.core.OnlineConfirm.Source.OFFLINE,
                            device.map { it.scientific to it.score },
                        ),
                    )
                    val isFungus = fungi || res.candidates.firstOrNull()?.let { sp.isFungus.getOrNull(it.index) } == true
                    val confirm = org.openwild.app.core.OnlineConfirm.evaluate(
                        org.openwild.app.core.OnlineConfirm.Input(
                            fungus = isFungus,
                            plantNet = confirmAnswers.getValue(org.openwild.app.core.OnlineConfirm.Source.PLANTNET),
                            deep = confirmAnswers.getValue(org.openwild.app.core.OnlineConfirm.Source.DEEP),
                            offline = confirmAnswers.getValue(org.openwild.app.core.OnlineConfirm.Source.OFFLINE),
                            angles = anglesTaken(state.photos),
                            verdict = verdict,
                            sporePrint = sporePrint,
                            keyFeatures = keyFeatures,
                        ),
                    )
                    var compare by remember { mutableStateOf<OnlineSuggestion?>(null) }
                    val suggestions = outcome.ranked.map { row ->
                        val key = OnlineConsensus.key(row.scientific)
                        val hit = s.plantNetAnswer?.hits?.firstOrNull { OnlineConsensus.key(it.scientific) == key }
                        val dc = s.deepAnswer.firstOrNull { OnlineConsensus.key(it.scientific) == key }
                        OnlineSuggestion(
                            scientific = row.scientific,
                            common = row.common,
                            score = row.combined,
                            packIndex = pack.indexOfScientificName(row.scientific),
                            exampleBitmap = if (hit?.imageUrls.isNullOrEmpty()) dc?.exampleJpegB64?.let { decodeThumb(it) } else null,
                            exampleUrls = hit?.imageUrls.orEmpty(),
                            exampleCredit = hit?.imageCredit ?: dc?.exampleCredit,
                            exampleIsGarden = hit == null && dc?.exampleIsGarden == true,
                        )
                    }
                    val confirmSuggestion = confirm.species?.let { name ->
                        val key = org.openwild.app.core.OnlineConsensus.key(name)
                        suggestions.firstOrNull { org.openwild.app.core.OnlineConsensus.key(it.scientific) == key }
                            ?: OnlineSuggestion(name, null, 0.0, pack.indexOfScientificName(name))
                    }
                    ConfirmTierBlock(
                        confirm,
                        confirmAnswers,
                        confirmSuggestion?.common?.takeIf { it.isNotBlank() }
                            ?: confirmSuggestion?.packIndex?.let { sp.commonNames[it] }?.takeIf { it.isNotBlank() },
                    ) { verifying = true }
                    if (isFungus) {
                        FungusFeatureChecklist(sporePrint, keyFeatures, { sporePrint = it }, { keyFeatures = it })
                    }
                    if (!s.running && confirm.tier != org.openwild.app.core.OnlineConfirm.Tier.CONFIRMED) {
                        AngleGuide(state.photos, isFungus, vm)
                    }
                    if (verifying && confirmSuggestion != null) {
                        VerifyMatchDialog(confirmSuggestion, state.photos, vm, onVerdict = { verdict = it }) { verifying = false }
                    }
                    UserPhotoPager(state.photos)
                    OnlineSuggestionList(suggestions, vm, state.photos) { compare = it }
                    compare?.let { OnlineCompareDialog(it, state.photos, vm) { compare = null } }
                    s.plantNetAnswer?.remaining?.let {
                        Text(stringResource(R.string.plantnet_remaining, it), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (s.plantNetAnswer != null) {
                        Text(stringResource(R.string.plantnet_credit), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    // One tap: the photos, both answers and the person's verdict go to the OpenWild inbox.
                    var submitting by remember { mutableStateOf(false) }
                    var quickPrompt by remember { mutableStateOf(false) }
                    // Once per finished search: ask by itself when the sources agree (high confidence).
                    var promptedFor by remember { mutableStateOf<Any?>(null) }
                    val searchKey = s.plantNetAnswer to s.deepAnswer
                    val finished = !s.running && answered
                    LaunchedEffect(finished, outcome.highConfidence, searchKey) {
                        if (org.openwild.app.core.IdSubmission.shouldPromptAfterOnline(
                                finished, outcome.highConfidence, outcome.ranked.isNotEmpty(), PhotoInbox.enabled,
                                promptedFor == searchKey)) {
                            promptedFor = searchKey
                            quickPrompt = true
                            submitting = true
                        }
                    }
                    if (PhotoInbox.enabled && outcome.ranked.isNotEmpty()) {
                        OutlinedButton(onClick = { quickPrompt = false; submitting = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.sub_button))
                        }
                    }
                    if (submitting) {
                        val online = buildList {
                            s.plantNetAnswer?.hits?.forEach { add(Triple(OnlineId.PLANTNET, it.scientific, it.score)) }
                            s.deepAnswer.forEach { add(Triple(OnlineId.DEEP, it.scientific, it.score)) }
                        }
                        IdSubmitDialog(
                            regionId = pack.regionId,
                            photos = state.photos,
                            deviceTop = device.map { it.scientific to it.score },
                            online = online,
                            onlineTop = outcome.ranked.first().scientific,
                            highConfidence = outcome.highConfidence,
                            quick = quickPrompt,
                        ) { submitting = false }
                    }
                } else if (!s.running) {
                    Text(stringResource(R.string.oid_none_answered), color = MaterialTheme.colorScheme.error)
                    Button(onClick = ::go, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.retry)) }
                }
                if (!s.running) TextButton(onClick = oid::reset) { Text(stringResource(R.string.online_again)) }
            }
            Text(stringResource(R.string.online_never_eat), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (asking) {
        var share by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.oid_ask_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.oid_ask_body))
                    Text(stringResource(R.string.online_ask_not_sent), style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = share, onCheckedChange = { share = it })
                        Text(stringResource(R.string.online_ask_share), style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { Button(onClick = { oid.deep.optIn(share); asking = false; go() }) { Text(stringResource(R.string.oid_button)) } },
            dismissButton = { TextButton(onClick = { asking = false }) { Text(stringResource(R.string.not_now)) } },
        )
    }
}

@Composable
private fun SourceRow(id: String, src: OnlineId.Src, onRetry: () -> Unit) {
    val name = sourceName(id)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            when (src) {
                is OnlineId.Src.Off -> Text(stringResource(R.string.oid_waiting, name), style = MaterialTheme.typography.bodySmall)
                is OnlineId.Src.Working -> {
                    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
                    LaunchedEffect(src) { while (true) { delay(1000); now = System.currentTimeMillis() } }
                    val sec = ((now - src.since) / 1000).toInt().coerceAtLeast(0)
                    val line = if (src.uploading && src.total > 0) stringResource(R.string.oid_sending, name, src.done, src.total)
                    else stringResource(R.string.oid_checking, name)
                    Text(line, style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.online_elapsed, sec / 60, sec % 60), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                is OnlineId.Src.Answered -> Text(stringResource(R.string.oid_answered, name), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary)
                is OnlineId.Src.Unavailable -> Text(stringResource(R.string.oid_unavailable, name, stringResource(failureText(src.why))),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                is OnlineId.Src.Stopped -> Text(stringResource(R.string.oid_stopped, name), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val canRetry = (src is OnlineId.Src.Stopped) ||
            (src is OnlineId.Src.Unavailable && src.why != OnlineFailure.NOT_SET_UP && src.why != OnlineFailure.NO_KEY && src.why != OnlineFailure.PAYMENT_REQUIRED)
        if (canRetry) TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
    }
}

/** High confidence only on independent agreement; otherwise the top names side by side. */
@Composable
private fun ConsensusBlock(o: OnlineConsensus.Outcome) {
    if (o.ranked.isEmpty()) return
    if (o.highConfidence) {
        val who = o.agreeing.map { sourceName(it) }.joinToString(", ")
        Text(stringResource(R.string.oid_high, o.ranked.first().common ?: o.ranked.first().scientific), fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.oid_agree, who), style = MaterialTheme.typography.bodySmall)
        WarningBox(stringResource(R.string.oid_confidence_not_safety), danger = false)
    } else if (o.sideBySide.isNotEmpty()) {
        Text(stringResource(R.string.oid_disagree), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
        WarningBox(stringResource(R.string.oid_confidence_not_safety), danger = false)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            o.sideBySide.forEach { row ->
                Card(Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(row.common ?: row.scientific, style = MaterialTheme.typography.labelLarge)
                        if (row.common != null) Text(row.scientific, style = MaterialTheme.typography.labelSmall, fontStyle = FontStyle.Italic)
                        row.bySource.forEach { (src, score) ->
                            Text("${sourceName(src)} ${org.openwild.app.core.OnlineConfirm.displayPercent(score)}%", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    } else {
        Text(stringResource(R.string.oid_one_source), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        WarningBox(stringResource(R.string.oid_confidence_not_safety), danger = false)
    }
}
