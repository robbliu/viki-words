// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：跟读页（新词读单词 / 复习读例句 / 小测跟读共用）与结果态。
package com.ichi2.anki.viki.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.viki.PronAttempt
import com.ichi2.anki.viki.PronKind
import com.ichi2.anki.viki.PronLevel
import com.ichi2.anki.viki.PronScorePayload
import com.ichi2.anki.viki.PronSource
import com.ichi2.anki.viki.PronStatus
import com.ichi2.anki.viki.VikiDay
import com.ichi2.anki.viki.VikiPron
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class PronTask(
    val word: String,
    val ipa: String = "",
    val cn: String = "",
    val image: String = "",
    val syllable: String = "",
    val kind: PronKind = PronKind.WORD,
    val sentence: String = "",
    val sentenceCn: String = "",
    val isNew: Boolean = false,
    val index: Int = 1,
    val total: Int = 1,
) {
    val targetText: String get() = if (kind == PronKind.SENTENCE && sentence.isNotBlank()) sentence else word
    val sentenceHash: String get() = VikiPron.hashOf(targetText)
}

private enum class PronPhase { READY, LOADING, LISTENING, SCORING, RESULT, NO_SPEECH, ERROR }

@Composable
fun VikiPronScreen(
    task: PronTask,
    source: PronSource,
    onFinished: (PronAttempt) -> Unit,
    modifier: Modifier = Modifier,
    showTopBar: Boolean = false,
    progressIndex: Int = 1,
    progressTotal: Int = 1,
    onExit: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val speaker = rememberVikiSpeaker()
    val c = MaterialTheme.vikiColors
    val t = MaterialTheme.vikiType
    var phase by remember(task) { mutableStateOf(PronPhase.READY) }
    var statusText by remember(task) { mutableStateOf("") }
    var errorText by remember(task) { mutableStateOf("") }
    var result by remember(task) { mutableStateOf<PronAttempt?>(null) }
    var bitmap by remember(task) { mutableStateOf<ImageBitmap?>(null) }
    var sessionToken by remember(task) { mutableIntStateOf(0) }

    val playDemo: (Boolean) -> Unit = { force ->
        if (phase == PronPhase.READY || phase == PronPhase.RESULT || phase == PronPhase.ERROR || phase == PronPhase.NO_SPEECH) {
            if (task.kind == PronKind.SENTENCE) {
                speaker.speakSentence(task.targetText)
            } else {
                speaker.speakWordThenSyllables(task.word, task.syllable, force = force)
            }
        }
    }

    // 进页即预热：① 跟读引擎后台加载模型，别等点「开始跟读」再显示「准备中」；
    // ② 整句先用内置引擎合成进缓存，自动声音关闭时手动点「听示范」也不用现场等；③ 再按开关自动读一轮示范
    LaunchedEffect(task) {
        VikiPronEngine.ensure(ctx)
        if (task.kind == PronKind.SENTENCE) speaker.prefetchSentence(task.targetText)
        kotlinx.coroutines.delay(180)
        if (speaker.autoSoundOn()) playDemo(false)
    }

    LaunchedEffect(task.image) {
        if (task.image.isNotBlank()) {
            bitmap =
                runCatching {
                    val dir = CollectionManager.withCol { media.dir }
                    val file = File(dir, task.image)
                    withContext(Dispatchers.IO) { android.graphics.BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }
                }.getOrNull()
        }
    }

    suspend fun persist(attempt: PronAttempt) {
        val retry = VikiPron.nextRetryIndex(attempt.word, attempt.kind, attempt.sentenceHash)
        VikiPron.record(ctx, attempt.copy(retryIndex = retry))
    }

    val listener =
        remember(task) {
            object : VikiPronEngine.Listener {
                override fun onState(
                    state: String,
                    message: String,
                ) {
                    statusText = message
                    phase =
                        when (state) {
                            "loading", "requesting" -> PronPhase.LOADING
                            "listening", "recording" -> PronPhase.LISTENING
                            "scoring" -> PronPhase.SCORING
                            else -> if (phase == PronPhase.LOADING || phase == PronPhase.LISTENING || phase == PronPhase.SCORING) PronPhase.READY else phase
                        }
                }

                override fun onResult(payload: PronScorePayload) {
                    val (score, level, cap) = VikiPron.finalizeScore(payload, task.kind)
                    val attempt =
                        PronAttempt(
                            attemptId = UUID.randomUUID().toString(),
                            ts = System.currentTimeMillis(),
                            dayKey = VikiDay.learningDayKey(),
                            word = task.word,
                            kind = task.kind,
                            source = source.name,
                            sentence = task.targetText,
                            sentenceHash = task.sentenceHash,
                            status = PronStatus.DONE,
                            score = score,
                            level = level,
                            wordScores = payload.words,
                            capApplied = cap,
                            durationMs = payload.durationMs,
                            audioMs = payload.audioMs,
                            endReason = payload.endReason,
                            retryIndex = 1,
                            inferMs = payload.inferMs,
                            vadNoiseFloor = payload.vadNoiseFloor,
                            vadThreshold = payload.vadThreshold,
                        )
                    phase = PronPhase.RESULT
                    result = attempt
                    scope.launch { persist(attempt) }
                }

                override fun onNoSpeech(durationMs: Int) {
                    phase = PronPhase.NO_SPEECH
                    errorText = "没有听到声音，再试一次"
                    val attempt =
                        PronAttempt(
                            attemptId = UUID.randomUUID().toString(),
                            ts = System.currentTimeMillis(),
                            dayKey = VikiDay.learningDayKey(),
                            word = task.word,
                            kind = task.kind,
                            source = source.name,
                            sentence = task.targetText,
                            sentenceHash = task.sentenceHash,
                            status = PronStatus.NO_SPEECH,
                            durationMs = durationMs,
                            endReason = "nospeech",
                        )
                    scope.launch { persist(attempt) }
                }

                override fun onError(message: String) {
                    phase = PronPhase.ERROR
                    errorText = message
                }
            }
        }

    DisposableEffect(task) {
        // 切到下一题/离开本页时，上一题还没播完的示范音要立刻中断
        speaker.stop()
        onDispose {
            speaker.stop()
            VikiPronEngine.clearListener(listener)
        }
    }

    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                phase = PronPhase.LOADING
                VikiPronEngine.start(ctx, task.targetText, listener)
            } else {
                phase = PronPhase.ERROR
                errorText = "需要麦克风权限才能跟读"
            }
        }

    fun startRecording() {
        // 开录前掐掉示范音/旧语音，免得麦克风把 App 自己的朗读录进去
        speaker.stop()
        sessionToken++
        errorText = ""
        result = null
        val granted =
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        if (!granted) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        phase = PronPhase.LOADING
        VikiPronEngine.start(ctx, task.targetText, listener)
    }

    fun skip() {
        VikiPronEngine.cancel()
        val attempt =
            PronAttempt(
                attemptId = UUID.randomUUID().toString(),
                ts = System.currentTimeMillis(),
                dayKey = VikiDay.learningDayKey(),
                word = task.word,
                kind = task.kind,
                source = source.name,
                sentence = task.targetText,
                sentenceHash = task.sentenceHash,
                status = PronStatus.SKIPPED,
                retryIndex = 1,
            )
        scope.launch {
            persist(attempt)
            withContext(Dispatchers.Main) { onFinished(attempt) }
        }
    }

    // 学习会话外层已有顶栏（showTopBar=false）；小测直接整屏渲染跟读页时需要自己画顶栏
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
    ) {
        if (showTopBar) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                VikiQuitChip(onClick = onExit, modifier = Modifier.size(50.dp))
                Spacer(Modifier.width(8.dp))
                VikiPillProgress(
                    progress = if (progressTotal > 0) (progressIndex.toFloat()) / progressTotal else 0f,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Text("$progressIndex/$progressTotal", style = t.t135, color = c.textSecondary)
            }
        }
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            VikiCard(modifier = Modifier.fillMaxWidth(), contentPaddingH = 14.dp, contentPaddingV = 12.dp) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    val tagText =
                        when {
                            task.kind == PronKind.SENTENCE -> "复习 · 例句跟读"
                            task.isNew -> "新词跟读"
                            else -> "单词跟读"
                        }
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (task.kind == PronKind.SENTENCE || !task.isNew) c.yellowBg else c.greenBg)
                            .border(1.dp, if (task.kind == PronKind.SENTENCE || !task.isNew) c.yellowBorder else c.greenBorder, RoundedCornerShape(9.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) { Text(tagText, style = t.t12.copy(fontWeight = FontWeight.ExtraBold), color = if (task.kind == PronKind.SENTENCE || !task.isNew) c.yellow else c.green) }
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(c.surface)
                            .border(1.dp, c.outline, RoundedCornerShape(18.dp))
                            .clickable { skip() }
                            // 2026-12-22：GKD 会匹配「跳过」并误点；改文案 + 从无障碍节点树隐藏（仅视觉可点）
                            .semantics { hideFromAccessibility() }
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                    ) { Text("本次先不读", style = t.t12.copy(fontWeight = FontWeight.Bold), color = c.textSecondary) }
                }

                if (result != null) {
                    ResultBody(task, result!!, bitmap)
                } else {
                    if (bitmap != null) {
                        // 配图原始 512×512，用 Fit 完整显示，不能 Crop 掉上下
                        Image(
                            bitmap = bitmap!!,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier =
                                Modifier
                                    .padding(top = 10.dp)
                                    .fillMaxWidth()
                                    .height(184.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(c.exampleBg)
                                    .border(1.dp, c.outline, RoundedCornerShape(18.dp)),
                        )
                    }
                    if (task.kind == PronKind.SENTENCE) {
                        Text(
                            task.targetText,
                            style = t.t20.copy(fontWeight = FontWeight.ExtraBold),
                            color = c.textPrimary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        )
                        if (task.sentenceCn.isNotBlank()) {
                            Text(
                                task.sentenceCn,
                                style = t.t135,
                                color = c.textSecondary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            )
                        }
                        val cnSingleLine =
                            task.cn.replace('\n', '；').replace(Regex("；+"), "；").trim()
                        Row(
                            Modifier
                                .padding(top = 8.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(c.exampleBg)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                task.word,
                                style = t.t135.copy(fontWeight = FontWeight.ExtraBold),
                                color = c.primaryDark,
                                maxLines = 1,
                            )
                            if (task.ipa.isNotBlank()) {
                                Text(" ${task.ipa}", style = t.t12, color = c.textSecondary, maxLines = 1)
                            }
                            if (cnSingleLine.isNotBlank()) {
                                Text(
                                    " · $cnSingleLine",
                                    style = t.t12,
                                    color = c.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                        }
                    } else {
                        Text(
                            task.word,
                            style = t.t40,
                            color = c.textPrimary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        )
                        if (task.ipa.isNotBlank()) {
                            Text(task.ipa, style = t.t135, color = c.textSecondary, modifier = Modifier.padding(top = 2.dp))
                        }
                        val chunks = splitSyllableChunks(task.word, task.syllable)
                        val hasChunkAudio = chunks.size >= 2 && speaker.syllableCount(task.word) == chunks.size
                        if (hasChunkAudio) {
                            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                chunks.forEachIndexed { idx, ch ->
                                    Box(
                                        Modifier
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(c.yellowBg)
                                            .border(1.dp, c.yellowBorder, RoundedCornerShape(9.dp))
                                            .clickable { speaker.speakSyllable(ch, task.word, idx) }
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                    ) { Text(ch, style = t.t135.copy(fontWeight = FontWeight.ExtraBold), color = c.yellow) }
                                }
                            }
                        }
                        if (task.cn.isNotBlank()) {
                            Text(task.cn, style = t.t16.copy(fontWeight = FontWeight.Bold), color = c.textSecondary, modifier = Modifier.padding(top = 3.dp))
                        }
                    }

                    Text(
                        when (phase) {
                            PronPhase.LOADING -> statusText.ifBlank { "正在加载离线模型…" }
                            PronPhase.LISTENING -> "正在听… 读完会自动结束并评分"
                            PronPhase.SCORING -> "正在本地评分…"
                            PronPhase.NO_SPEECH, PronPhase.ERROR -> errorText
                            else -> "先听示范，再点下面「开始跟读」"
                        },
                        style = t.t135.copy(fontWeight = FontWeight.Bold),
                        color = if (phase == PronPhase.ERROR || phase == PronPhase.NO_SPEECH) c.coral else c.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    )
                    if (phase == PronPhase.READY) {
                        Text(
                            "读完会自动结束并评分，不用手动停",
                            style = t.t12,
                            color = c.textQuaternary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        )
                    }
                }
            }

            if (result != null) {
                val r = result!!
                VikiCard(modifier = Modifier.fillMaxWidth().padding(top = 9.dp), contentPaddingH = 14.dp, contentPaddingV = 11.dp) {
                    Text("小建议", style = t.t135.copy(fontWeight = FontWeight.ExtraBold), color = c.textSecondary)
                    Text(suggestionFor(task, r), style = t.t135, color = c.textPrimary, modifier = Modifier.padding(top = 3.dp))
                    Text("跟读只记录发音，不影响复习间隔", style = t.t12, color = c.textQuaternary, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }

        if (result != null) {
            // 结果页底栏与待读页同向：左次按钮「再读一遍」、右主按钮「继续」
            val buttonHeight = MaterialTheme.vikiDimens.primaryButtonHeight
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VikiSecondaryButton(
                    text = "再读一遍",
                    onClick = {
                        result = null
                        phase = PronPhase.READY
                        startRecording()
                    },
                    height = buttonHeight,
                    modifier = Modifier.weight(1f),
                )
                VikiPrimaryButton(
                    text = "继续",
                    onClick = { result?.let { onFinished(it) } },
                    height = buttonHeight,
                    modifier = Modifier.weight(1.3f),
                )
            }
        } else {
            // 2026-12-22 方案 A：底栏固定「听示范 + 主按钮」，跳过由右上角「本次先不读」承担
            val canDemo = phase != PronPhase.LOADING && phase != PronPhase.LISTENING && phase != PronPhase.SCORING
            val primaryEnabled = phase != PronPhase.LOADING && phase != PronPhase.SCORING
            val buttonHeight = MaterialTheme.vikiDimens.primaryButtonHeight
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PronDemoButton(
                    text = "听示范",
                    onClick = { playDemo(true) },
                    enabled = canDemo,
                    height = buttonHeight,
                    modifier = Modifier.weight(0.8f),
                )
                VikiPrimaryButton(
                    text =
                        when (phase) {
                            PronPhase.LOADING -> "准备中…"
                            PronPhase.SCORING -> "正在评分…"
                            PronPhase.LISTENING -> "停止并评分"
                            PronPhase.NO_SPEECH, PronPhase.ERROR -> "再试一次"
                            else -> "开始跟读"
                        },
                    onClick = {
                        if (phase == PronPhase.LISTENING) VikiPronEngine.stop() else startRecording()
                    },
                    enabled = primaryEnabled,
                    icon =
                        when (phase) {
                            PronPhase.LISTENING -> VikiIcons.stop
                            PronPhase.LOADING, PronPhase.SCORING -> null
                            else -> VikiIcons.mic
                        },
                    height = buttonHeight,
                    modifier = Modifier.weight(1.3f),
                )
            }
        }
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun ResultBody(
    task: PronTask,
    r: PronAttempt,
    bitmap: ImageBitmap?,
) {
    val c = MaterialTheme.vikiColors
    val t = MaterialTheme.vikiType
    val score = r.score ?: 0
    val level = r.level ?: PronLevel.TRY_AGAIN
    val colors = levelColors(level, c)
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.exampleBg)
                        .border(1.dp, c.outline, RoundedCornerShape(16.dp)),
            )
            Spacer(Modifier.height(8.dp))
        } else {
            Text(
                task.targetText,
                style = t.t135.copy(fontWeight = FontWeight.ExtraBold),
                color = c.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (task.kind == PronKind.SENTENCE) {
            Text(task.targetText, style = t.t16.copy(fontWeight = FontWeight.ExtraBold), color = c.textPrimary, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
            if (task.sentenceCn.isNotBlank()) {
                Text(task.sentenceCn, style = t.t12, color = c.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp))
            }
        } else {
            Text(task.word, style = t.t24.copy(fontWeight = FontWeight.ExtraBold), color = c.textPrimary, modifier = Modifier.padding(top = 4.dp))
        }
        // 2026-12-22 方案 A：横向评分条（浅橙圆角底框 + 左分数 / 竖线 / 右等级与提示）
        val stripBg = if (c.isLight) Color(0xFFFFF4EA) else c.neutralSoft
        val stripBorder = if (c.isLight) Color(0xFFF7D8BF) else c.outline
        val stripLine = if (c.isLight) Color(0xFFF1D3BC) else c.outline
        Row(
            modifier =
                Modifier
                    .padding(top = 10.dp)
                    .fillMaxWidth()
                    .heightIn(min = 88.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(stripBg)
                    .border(1.dp, stripBorder, RoundedCornerShape(20.dp))
                    .padding(horizontal = 15.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    "$score",
                    style = t.t56.copy(fontWeight = FontWeight.ExtraBold),
                    color = colors.first,
                    modifier = Modifier.alignByBaseline(),
                )
                Text(
                    "分",
                    style = t.t135.copy(fontWeight = FontWeight.ExtraBold),
                    color = c.textSecondary,
                    modifier = Modifier.alignByBaseline().padding(start = 4.dp, bottom = 6.dp),
                )
            }
            Box(Modifier.padding(horizontal = 14.dp).width(1.dp).height(52.dp).background(stripLine))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.second)
                        .border(1.dp, colors.third, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) { Text(level.label, style = t.t135.copy(fontWeight = FontWeight.ExtraBold), color = colors.first) }
                if (r.capApplied) {
                    Text(
                        "句中有漏读，最高给 Good",
                        style = t.t12,
                        color = c.coral,
                        modifier = Modifier.padding(top = 5.dp),
                    )
                }
            }
        }
        val words = r.wordScores
        if (words.isNotEmpty()) {
            Text("逐词评分", style = t.t12.copy(fontWeight = FontWeight.Bold), color = c.textSecondary, modifier = Modifier.padding(top = 10.dp))
            Column(Modifier.fillMaxWidth().padding(top = 5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                words.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { w ->
                            val lv = VikiPron.levelOf(w.score)
                            val wc = levelColors(lv, c)
                            Column(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(wc.second)
                                    .border(1.dp, wc.third, RoundedCornerShape(11.dp))
                                    .padding(horizontal = 6.dp, vertical = 5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(w.word, style = t.t12.copy(fontWeight = FontWeight.ExtraBold), color = c.textPrimary, maxLines = 1)
                                Text(if (w.score <= 0) "漏读" else "${w.score}", style = t.t135.copy(fontWeight = FontWeight.ExtraBold), color = wc.first)
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

private data class LevelColors(
    val first: Color,
    val second: Color,
    val third: Color,
)

private fun levelColors(
    level: PronLevel,
    c: VikiColors,
): LevelColors =
    when (level) {
        PronLevel.PERFECT -> LevelColors(c.green, c.greenBg, c.greenBorder)
        PronLevel.GREAT -> LevelColors(c.blue, c.blueBg, c.blueBorder)
        PronLevel.GOOD -> LevelColors(c.yellow, c.yellowBg, c.yellowBorder)
        PronLevel.KEEP_GOING -> LevelColors(c.primaryDark, Color(0xFFFFF0E2), Color(0xFFF7CDAA))
        PronLevel.TRY_AGAIN -> LevelColors(c.coral, c.coralBg, c.coralBorder)
    }

private fun suggestionFor(
    task: PronTask,
    r: PronAttempt,
): String {
    val missing = r.wordScores.filter { it.score <= 0 }.map { it.word }
    if (missing.isNotEmpty()) {
        return if (r.capApplied) {
            "漏读了 ${missing.joinToString("、") { "「$it」" }}，整句分数最高按 Good 算，先听示范再跟读一遍。"
        } else {
            "漏读了 ${missing.joinToString("、") { "「$it」" }}，先听示范再跟读一遍。"
        }
    }
    val weakest = r.wordScores.filter { it.score > 0 }.minByOrNull { it.score }
    val weakestPhone =
        r.wordScores
            .flatMap { w -> w.phones.map { w.word to it } }
            .filter { it.second.prob > 0 }
            .minByOrNull { it.second.prob }
    if (weakest != null && weakest.score < 85) {
        val phone = weakestPhone?.takeIf { it.first == weakest.word }?.second?.ipa
        return if (!phone.isNullOrBlank()) {
            "「${weakest.word}」读得偏弱（${weakest.score} 分），注意 ${phone} 的口型，可以再读一遍。"
        } else {
            "「${weakest.word}」读得偏弱（${weakest.score} 分），先听示范再跟读一遍。"
        }
    }
    return "声音清楚，重音和音节都很稳。"
}

/** 带小喇叭的次按钮：样式对齐 VikiSecondaryButton，仅用于跟读页「听示范」。 */
@Composable
private fun PronDemoButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = MaterialTheme.vikiDimens.secondaryButtonHeight,
) {
    val c = MaterialTheme.vikiColors
    val shape = RoundedCornerShape(99.dp)
    val tint = if (enabled) c.textSecondary else c.textQuaternary
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(height)
                .clip(shape)
                .background(c.neutralSoft.copy(alpha = 0.55f))
                .border(BorderStroke(1.dp, c.outline), shape)
                .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(
                VikiIcons.speaker,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.ExtraBold),
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

