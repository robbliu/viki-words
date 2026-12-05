// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：学习会话（看词 → 释义 → 组内检测）。
//
// 这是「学习」这条线第一次带上题型层：不再只是把 Anki 复习卡翻来翻去，
// 而是一组 7 个词先各看一遍，再组内做一遍 4 选 1；检测通过的卡按 GOOD 结账，
// 没通过的按 AGAIN 结账（今天还会再来一次）并进错题本。
// 题面/样式沿用 UI_SPEC 与小测页已有构件，不新造视觉。
package com.ichi2.anki.viki.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.report.WordReport
import com.ichi2.anki.viki.BatchOrder
import com.ichi2.anki.viki.StudyWord
import com.ichi2.anki.viki.VikiMastery
import com.ichi2.anki.viki.VikiStudy
import com.ichi2.anki.viki.VikiWeak
import com.ichi2.anki.viki.Wordbook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * @param order 取词顺序：新词格 NEW_FIRST / 复习格 QUEUE_AS_IS / 开始学习 DUE_FIRST
 * @param title 顶部显示的一行说明
 */
@Composable
fun VikiStudyScreen(
    library: VikiLibrary?,
    order: BatchOrder,
    title: String,
    onExit: () -> Unit,
    /** 所有词本里出现过的词（小写）：决定卡右上角是 ☆ 还是 ★ */
    wordbookWords: Set<String> = emptySet(),
    /** 这次会话限定在这些词里取（错题本 / 我的词本）；null = 走首页今日队列 */
    scopeWords: Set<String>? = null,
    /** 限定范围的来源说明，例如「错题本」「我的词本」 */
    scopeLabel: String? = null,
    /** 收藏弹窗里可选的词本 */
    wordbooks: List<Wordbook> = emptyList(),
    /** 把某个词收进 / 移出某一本词本 */
    onToggleWordbook: (String, StudyWord) -> Unit = { _, _ -> },
    /**
     * 首页两个窄入口的过滤（只在走今日队列时生效，限定词集时不适用）：
     * 「只看新词」= 只要新卡，「今日到期」= 只要到期卡。
     * 不加过滤时这两个入口只是排序不同，内容会互相串。
     */
    onlyNew: Boolean = false,
    onlyDue: Boolean = false,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    val speaker = rememberVikiSpeaker()
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    var batch by remember { mutableStateOf<List<StudyWord>>(emptyList()) }
    var phase by remember { mutableStateOf(StudyPhase.LOADING) }
    var index by remember { mutableStateOf(0) }
    var correct by remember { mutableStateOf(0) }
    var wrongWords by remember { mutableStateOf<List<String>>(emptyList()) }

    /** 这一组里当场「学会啦」移出错题本的词（拼写类答对凑够次数时才有） */
    var graduatedWords by remember { mutableStateOf<List<String>>(emptyList()) }
    var remaining by remember { mutableStateOf(0) }
    var loadedOnce by remember { mutableStateOf(false) }
    var quizPlan by remember { mutableStateOf<List<StudyQuizItem>>(emptyList()) }

    /** 答错回炉：先看一遍这个词的卡，再换一档考一次（一组里每个词只回炉一次） */
    var lookBack by remember { mutableStateOf<LookBackState?>(null) }
    var retriedWords by remember { mutableStateOf<Set<String>>(emptySet()) }

    /** 空闲守护：30 秒没有触控就弹「还在学习吗？」，弹层期间计时暂停；触控本身也同步给计时器 */
    val idleTracker = rememberVikiIdleTracker(onTouch = { WordReport.touch() })
    var idleDialog by remember { mutableStateOf(false) }
    // 只有新词走「看卡」阶段；复习词直接进检测，避免开卷
    var learnIndex by remember { mutableStateOf(0) }
    // 退出要确认：小孩很容易蹭到左上角，别一碰就把学了一半的一组丢掉
    var confirmExit by remember { mutableStateOf(false) }

    val learnWords = remember(batch) { batch.filter { it.isNew } }

    suspend fun beginQuiz() {
        val plan =
            withContext(Dispatchers.IO) {
                buildStudyQuizPlan(
                    batch,
                    VikiQuizLevel.current(ctx),
                    library,
                    options = VikiQuizLevel.optionCount(ctx),
                    // 抽出题前先读一遍每个词的掌握档：II/III 优先产出题，0/I 优先识别题
                    levels = batch.associate { it.word.lowercase() to VikiMastery.level(ctx, it.word) },
                    soundOn =
                        androidx.preference.PreferenceManager
                            .getDefaultSharedPreferences(ctx)
                            .getBoolean("viki_sound_enabled", true),
                )
            }
        quizPlan = plan
        index = 0
        phase = StudyPhase.QUIZ
    }

    suspend fun load() {
        val size = VikiStudy.batchSize(ctx)
        val next =
            withContext(Dispatchers.IO) {
                // 错题本 / 词本：范围是用户挑的那批词；首页：今日队列
                val scope = scopeWords
                if (scope != null) {
                    VikiStudy.nextBatchInWords(scope, order, size)
                } else {
                    VikiStudy.nextBatch(order, size, onlyNew = onlyNew, onlyDue = onlyDue)
                }
            }
        batch = next
        index = 0
        correct = 0
        wrongWords = emptyList()
        graduatedWords = emptyList()
        lookBack = null
        retriedWords = emptySet()
        remaining = if (scopeWords != null) 0 else withContext(Dispatchers.IO) { VikiStudy.remaining(ctx) }
        quizPlan = emptyList()
        learnIndex = 0
        // 一组里没有新词（纯复习）就直接进检测，不给看卡
        phase =
            when {
                next.isEmpty() -> StudyPhase.DONE
                next.any { it.isNew } -> StudyPhase.LEARN
                else -> StudyPhase.PREP
            }
    }

    // 学完一组给一声完成音（音效开关关掉就不响）
    LaunchedEffect(phase) {
        if (phase == StudyPhase.DONE) VikiBeep.play(ctx, true)
    }

    LaunchedEffect(Unit) {
        if (!loadedOnce) {
            loadedOnce = true
            // 会话计时：时长用于报告页「学习时长」与家长每日限额
            WordReport.begin(ctx, "study")
            load()
        }
    }

    // 兜底：任何原因离开本页都结束会话（end 幂等，重复调用无副作用）
    DisposableEffect(Unit) {
        onDispose {
            WordReport.tick()
            WordReport.end(ctx, "back")
        }
    }

    val exitStudy = {
        WordReport.tick()
        WordReport.end(ctx, "back")
        onExit()
    }

    // 30 秒没有任何触控 → 弹层并停表；完成页、加载页、确认退出时不打扰
    VikiIdleWatch(
        tracker = idleTracker,
        enabled = !idleDialog && !confirmExit && phase != StudyPhase.DONE && phase != StudyPhase.LOADING,
        onIdle = {
            // 只扣「最后一次触控之后」这 30 秒空转，点喇叭/翻页都算学习
            WordReport.pause(ctx)
            idleDialog = true
        },
    )

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(colors.background)
                .then(idleTracker.modifier)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = dims.screenEdge),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(dims.cardGap),
        ) {
            Spacer(Modifier.height(dims.space12))
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 退出放顶栏左侧：设计稿是 54dp 圆形 ✕（白底细边）
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(colors.surface)
                            .border(BorderStroke(dims.border, colors.outline), CircleShape)
                            .clickable { confirmExit = true },
                ) {
                    Icon(VikiIcons.close, contentDescription = "退出学习", tint = colors.textPrimary, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.width(dims.space8))
                VikiPillProgress(
                    progress =
                        when (phase) {
                            StudyPhase.QUIZ -> (index.toFloat() + 1f) / quizPlan.size.coerceAtLeast(1)
                            StudyPhase.LEARN -> (learnIndex.toFloat() + 1f) / learnWords.size.coerceAtLeast(1)
                            else -> (index.toFloat() + 1f) / batch.size.coerceAtLeast(1)
                        },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(dims.space12))
                Text(
                    when (phase) {
                        StudyPhase.DONE -> "完成"
                        StudyPhase.LEARN -> "${learnIndex + 1}/${learnWords.size.coerceAtLeast(1)}"
                        StudyPhase.QUIZ -> "${index + 1}/${quizPlan.size.coerceAtLeast(1)}"
                        else -> "${index + 1}/${batch.size.coerceAtLeast(1)}"
                    },
                    style = MaterialTheme.vikiType.pill.copy(fontSize = 16.sp, fontWeight = FontWeight.ExtraBold),
                    color = colors.textPrimary,
                )
            }

            // 内容区占满剩余高度：滚动交给内部，底部按钮因此固定不动
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (phase) {
                    StudyPhase.LOADING ->
                        Text(
                            "正在取今天的词…",
                            style = MaterialTheme.vikiType.exampleCn,
                            color = colors.textSecondary,
                        )

                    // 学习卡只给新词（第一次见）；复习词不看卡，直接进检测，避免开卷
                    StudyPhase.LEARN -> {
                        val word = learnWords.getOrNull(learnIndex)
                        if (word == null) {
                            phase = StudyPhase.PREP
                        } else {
                            LearnPanelV15(
                                word = word,
                                library = library,
                                syllableAudioCount = speaker.syllableCount(word.word),
                                remainingInBatch = (learnWords.size - learnIndex - 1).coerceAtLeast(0),
                                batchSize = learnWords.size,
                                batchIndex = learnIndex + 1,
                                studiedMinutes = (WordReport.todayUsedSec(ctx) / 60).toInt(),
                                remainingMinutes = todayRemainingMinutes(ctx),
                                onSpeak = { speaker.speakWordThenSyllables(word.word, word.syllable, force = true) },
                                onSpeakChunk = { chunk, idx -> speaker.speakSyllable(chunk, word.word, idx) },
                                onAutoSpeak = { speaker.speakWordThenSyllables(word.word, word.syllable) },
                                onSpeakSentence = { sentence -> speaker.speakSentence(sentence) },
                                onPrefetchSentence = { sentence -> speaker.prefetchSentence(sentence) },
                                onReveal = {
                                    // 翻到背面 = 「看过」的唯一来源（等级 I）。
                                    // 只在这一步记，搜索 / 弹层 / 点喇叭 / 滚动都不算（见掌握程度规格）。
                                    scope.launch {
                                        withContext(Dispatchers.IO) { VikiMastery.markSeen(ctx, word.word) }
                                    }
                                },
                                onNext = {
                                    WordReport.tick()
                                    if (learnIndex + 1 >= learnWords.size) {
                                        phase = StudyPhase.PREP
                                    } else {
                                        learnIndex += 1
                                    }
                                },
                                wordbookWords = wordbookWords,
                                wordbooks = wordbooks,
                                onToggleWordbook = onToggleWordbook,
                            )
                        }
                    }

                    // 看卡阶段结束（或整组都是复习词）→ 组内检测
                    StudyPhase.PREP -> {
                        LaunchedEffect(Unit) { beginQuiz() }
                        Text(
                            "准备检查…",
                            style = MaterialTheme.vikiType.exampleCn,
                            color = colors.textSecondary,
                        )
                    }

                    StudyPhase.QUIZ -> {
                        val lb = lookBack
                        val item = quizPlan.getOrNull(index)
                        if (lb != null && !lb.asked) {
                            VikiLookBackCard(
                                word = lb.word,
                                cn = lb.cn,
                                pos = lb.pos,
                                syllable = lb.syllable,
                                exampleEn = lb.exampleEn,
                                exampleCn = lb.exampleCn,
                                progressLabel = "第 ${lb.index + 1} / ${lb.total} 题 · 答错回炉",
                                speaker = speaker,
                                onContinue = { lookBack = lb.copy(asked = true) },
                                onQuit = { confirmExit = true },
                            )
                        } else if (lb != null) {
                            // 回炉重考：换一档更容易的题，答完回到原进度
                            QuizRunner(
                                question = lb.retryQuestion,
                                mode = lb.retryMode,
                                index = lb.index,
                                total = lb.total,
                                speaker = speaker,
                                showProgress = false,
                                quitLabel = "退出",
                                onAnswer = {
                                    lookBack = null
                                    index += 1
                                    if (index >= quizPlan.size) {
                                        scope.launch {
                                            remaining = withContext(Dispatchers.IO) { VikiStudy.remaining(ctx) }
                                            phase = StudyPhase.DONE
                                        }
                                    }
                                },
                                onQuit = { confirmExit = true },
                            )
                        } else if (item == null) {
                            phase = StudyPhase.DONE
                        } else {
                            QuizRunner(
                                question = item.question,
                                mode = item.mode,
                                index = index,
                                total = quizPlan.size,
                                speaker = speaker,
                                showProgress = false,
                                quitLabel = "退出",
                                onAnswer =
                                    { ok ->
                                        val word = item.word
                                        WordReport.onAnswer(ctx, isNew = word.isNew, isCorrect = ok)
                                        if (ok) correct += 1 else wrongWords = wrongWords + word.word
                                        scope.launch {
                                            withContext(Dispatchers.IO) {
                                                val produced = item.mode.countsForWeakProgress()
                                                // 学习会话里出了拼写 / 听写且拼对，
                                                // 和在小测里一样推进「跨天写对几次算掌握」（同天只算一次在 VikiWeak 里管）
                                                if (ok && produced) {
                                                    if (VikiWeak.markOutputRight(ctx, word.word)) {
                                                        graduatedWords = graduatedWords + word.word
                                                    }
                                                }
                                                if (ok && !produced) {
                                                    // 识别类答对：跨天计 1 次 → 升到「认得出」
                                                    VikiMastery.markRecognizeRight(ctx, word.word)
                                                }
                                                VikiStudy.settle(ctx, word, ok, produced = produced)
                                            }
                                            // 答错先回炉：看一遍这个词，再换一档考一次
                                            var retried = false
                                            if (!ok && word.word.lowercase() !in retriedWords) {
                                                val vw = library?.words?.firstOrNull { it.word.equals(word.word, ignoreCase = true) }
                                                if (vw != null) {
                                                    val v = vw
                                                    val tables = withContext(Dispatchers.IO) { loadQuizTables() }
                                                    val retry =
                                                        buildLookBackRetry(
                                                            v,
                                                            tables,
                                                            VikiQuizLevel.optionCount(ctx),
                                                            item.mode,
                                                            library.words,
                                                        )
                                                    if (retry != null) {
                                                        retriedWords = retriedWords + word.word.lowercase()
                                                        lookBack =
                                                            LookBackState(
                                                                word = v.word,
                                                                cn = v.cn,
                                                                pos = v.pos,
                                                                syllable = tables.syllables[v.word.lowercase()].orEmpty(),
                                                                exampleEn = tables.examples[v.word.lowercase()]?.first.orEmpty(),
                                                                exampleCn = tables.examples[v.word.lowercase()]?.second.orEmpty(),
                                                                retryMode = retry.first,
                                                                retryQuestion = retry.second,
                                                                index = index,
                                                                total = quizPlan.size,
                                                            )
                                                        retried = true
                                                    }
                                                }
                                            }
                                            if (retried) return@launch
                                            index += 1
                                            if (index >= quizPlan.size) {
                                                remaining = withContext(Dispatchers.IO) { VikiStudy.remaining(ctx) }
                                                phase = StudyPhase.DONE
                                            }
                                        }
                                    },
                                onQuit = { confirmExit = true },
                            )
                        }
                    }

                    StudyPhase.DONE -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(dims.cardGap),
                        ) {
                            Column(
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(dims.cardGap),
                            ) {
                                Text(
                                    when {
                                        batch.isEmpty() && scopeLabel != null -> "「$scopeLabel」这批词暂时没有可练的"
                                        batch.isEmpty() -> "今天没有要学的词了"
                                        else -> "这一组过完啦"
                                    },
                                    style = MaterialTheme.vikiType.wordMedium.copy(fontSize = 34.sp),
                                    color = colors.textPrimary,
                                )
                                if (batch.isNotEmpty()) {
                                    Text(
                                        "这一组 ${batch.size} 个词（新词 ${learnWords.size} 个），刚才检查对了 $correct 个" +
                                            if (wrongWords.isEmpty()) "，全对！" else "，错了 ${wrongWords.size} 个",
                                        style = MaterialTheme.vikiType.exampleCn,
                                        color = colors.textSecondary,
                                    )
                                    if (wrongWords.isNotEmpty()) {
                                        VikiCard {
                                            Text(
                                                "错的已进错题本",
                                                style = MaterialTheme.vikiType.caption,
                                                color = colors.textTertiary,
                                            )
                                            Text(
                                                wrongWords.joinToString(" · "),
                                                style = MaterialTheme.vikiType.exampleEn.copy(fontSize = 22.sp),
                                                color = colors.textPrimary,
                                            )
                                        }
                                    }
                                    if (graduatedWords.isNotEmpty()) {
                                        VikiCard(modifier = Modifier.background(colors.primarySoft, RoundedCornerShape(dims.cardCorner))) {
                                            Text(
                                                "拼对够了，已移出错题本",
                                                style = MaterialTheme.vikiType.caption,
                                                color = colors.primaryDark,
                                            )
                                            Text(
                                                graduatedWords.joinToString(" · "),
                                                style = MaterialTheme.vikiType.exampleEn.copy(fontSize = 22.sp),
                                                color = colors.textPrimary,
                                            )
                                        }
                                    }
                                    Text(
                                        when {
                                            scopeLabel != null -> "「$scopeLabel」这批过完了，想再练一遍点下面"
                                            remaining > 0 -> "今天还剩 $remaining 个"
                                            else -> "今天的队列清空了"
                                        },
                                        style = MaterialTheme.vikiType.caption.copy(fontSize = 18.sp),
                                        color = colors.textTertiary,
                                    )
                                }
                            }
                            if (batch.isNotEmpty()) {
                                VikiPrimaryButton(
                                    text = if (scopeLabel != null || remaining > 0) "再来一组" else "回首页",
                                    onClick = {
                                        if (scopeLabel != null || remaining > 0) {
                                            scope.launch { load() }
                                        } else {
                                            onExit()
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 退出确认（v15）：白卡圆角矩形、文字左对齐、两个全宽胶囊按钮；不用系统 AlertDialog
    if (confirmExit) {
        val doneWords = if (phase == StudyPhase.QUIZ) index else learnIndex
        VikiDialogCard(
            onDismissRequest = { confirmExit = false },
            widthFraction = 0.74f,
            alignStart = true,
        ) {
            Text(
                "还没学完，要走吗？",
                style = MaterialTheme.vikiType.h3,
                color = colors.textPrimary,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                if (batch.isNotEmpty()) {
                    "这一组 ${batch.size} 个词，你已经学了 $doneWords 个。\n学过的都记着，下次接着来。"
                } else {
                    "走了下次接着来。"
                },
                style = MaterialTheme.vikiType.b1.copy(fontSize = 15.sp, lineHeight = 23.sp),
                color = colors.textSecondary,
            )
            Spacer(Modifier.height(20.dp))
            VikiDialogButton("接着学", onClick = { confirmExit = false })
            Spacer(Modifier.height(10.dp))
            VikiDialogButton(
                "退出",
                primary = false,
                onClick = {
                    confirmExit = false
                    exitStudy()
                },
            )
        }
    }

    // 空闲浮层：暂停中退出 → 只结算弹层之前的时间，然后回到进来的那一页
    if (idleDialog) {
        VikiIdleDialog(
            onContinue = {
                idleDialog = false
                WordReport.resume()
            },
            onQuit = {
                idleDialog = false
                exitStudy()
            },
        )
    }
}

private enum class StudyPhase { LOADING, LEARN, PREP, QUIZ, DONE }

// ------------------------------------------------------------------ 学习卡（v15 设计稿）

/**
 * 「今天还剩几分钟」＝ 今日目标时长 − 今天已学分钟。
 * 目标时长与首页两格同一口径（新词 45 秒 / 复习 30 秒，见 etaMinutesFor），
 * 不再用 15 秒/词的旧算法，否则首页说「约 15 分钟」、学习卡说「还剩 5 分钟」。
 * 复习上限为 0（不限）时按新词上限同量兜底，不把 ETA 算成无穷。
 */
private fun todayRemainingMinutes(ctx: android.content.Context): Int {
    val usedMin = (WordReport.todayUsedSec(ctx) / 60).toInt()
    val newCap = vikiGoalNew(ctx)
    val revCap = vikiGoalReview(ctx)
    val targetMin = etaMinutesFor(newCap, if (revCap > 0) revCap else newCap)
    return (targetMin - usedMin).coerceAtLeast(0)
}

/**
 * 学习卡（v15 设计稿落地）。
 *
 * 版面：
 * - 卡片外一行：新词徽标 +「先看一遍，再检查」+ 收藏 ☆
 * - 卡片：白底、圆角 32、1.8dp 细边、近层厚纸片，占满内容区；内容垂直居中，长了可滚
 * - 正面：单词 / 音标 / 音节（都在虚线之上）→ 虚线 → 大喇叭 +「听一听」+ 灰提示
 * - 背面：单词 / 音标 / 音节 → 虚线 → 例句配图 → 释义（按词性分行）→ 词形·常搭配·易混 → 例句卡
 *
 * 用户口径（2026-12-04）：音节放音标下、虚线上；配图放虚线下、释义上；
 * 例句的图放例句框里、例句上。note 只有一个 Image 字段（是例句配图），所以图落在例句卡里。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LearnPanelV15(
    word: StudyWord,
    /** 词库：词形 / 易混里的英文如果库里也有，点一下弹只读单词卡（不记学习复习） */
    library: VikiLibrary?,
    /** 包里该词的分片音频数（0 = 只做整词），用来决定是否显示音节胶囊 */
    syllableAudioCount: Int,
    /** 这一组还没看的张数（底部提示） */
    remainingInBatch: Int,
    /** 这一组总张数 / 当前第几张：横屏右栏「这一组 n / N」用 */
    batchSize: Int = 0,
    batchIndex: Int = 1,
    /** 今天已学分钟数（底部提示） */
    studiedMinutes: Int,
    /** 今天还剩几分钟：按今日目标词量 × 实测均速倒推，见 todayRemainingMinutes() */
    remainingMinutes: Int = 0,
    onSpeak: () -> Unit,
    onSpeakChunk: (String, Int) -> Unit,
    onAutoSpeak: () -> Unit,
    onNext: () -> Unit,
    onSpeakSentence: (String) -> Unit,
    /** 进卡预合成整句（真机 RTF>1，点完再算等太久），默认不做 */
    onPrefetchSentence: (String) -> Unit = {},
    /** 卡片第一次翻到背面时回调一次：掌握程度里「看过」的唯一置位点 */
    onReveal: () -> Unit = {},
    wordbookWords: Set<String>,
    wordbooks: List<Wordbook>,
    onToggleWordbook: (String, StudyWord) -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    var revealed by remember(word) { mutableStateOf(false) }
    // 第一次翻到背面：置「看过」。只认这一步，不认点喇叭 / 滚动 / 弹层
    LaunchedEffect(word, revealed) { if (revealed) onReveal() }
    var bitmap by remember(word) { mutableStateOf<ImageBitmap?>(null) }

    /** 词形 / 易混里点开的只读单词卡（与搜索命中弹的卡一致，不计学习复习） */
    var detailWord by remember(word) { mutableStateOf<String?>(null) }
    var pickOpen by remember(word) { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val inBook = wordbookWords.contains(word.word.lowercase())

    // 应读尽读：进卡就自动读一遍这个词（音效开关关掉时不读，点喇叭仍然出声）
    LaunchedEffect(word) { onAutoSpeak() }

    // 进卡顺手把前两句例句交内置引擎算好：真机 RTF≈1.35，等翻到背面再算，点喇叭要干等 5 秒
    LaunchedEffect(word.word) {
        parseVikiExamples(word.exampleEn, word.exampleCn).take(2).forEach { onPrefetchSentence(it.first) }
    }

    LaunchedEffect(word) {
        if (word.image.isNotBlank()) {
            bitmap =
                runCatching {
                    val dir = CollectionManager.withCol { media.dir }
                    val file = File(dir, word.image)
                    withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }
                }.getOrNull()
        }
    }

    // 音节：能拆才显示（Mon · day）；且包里必须有对应分片音频，缺音频就整行不显示
    val chunkList = splitSyllableChunks(word.word, word.syllable)
    val chunks = if (chunkList.size >= 2 && syllableAudioCount == chunkList.size) chunkList else emptyList()
    val ipaText =
        listOfNotNull(
            word.ipa.takeIf { it.isNotBlank() }?.let { "英 $it" },
            word.ipaUs.takeIf { it.isNotBlank() }?.let { "美 $it" },
        ).joinToString("  ")

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(dims.space12)) {
            // —— 卡片外一行：新词徽标 + 提示 + 收藏
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (word.isNew) {
                    // 设计稿这里是绿色「新词」徽标（高 38dp、圆角 10、浅绿底细边）
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .height(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.greenBg)
                                .border(BorderStroke(dims.borderThin, colors.greenBorder), RoundedCornerShape(10.dp))
                                .padding(horizontal = 13.dp),
                    ) {
                        Text(
                            "新词",
                            style = MaterialTheme.vikiType.pill.copy(fontSize = 17.sp, fontWeight = FontWeight.ExtraBold),
                            color = colors.green,
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                }
                Text(
                    "先看一遍卡，再检查",
                    style = MaterialTheme.vikiType.b1.copy(fontSize = 16.sp),
                    color = colors.textSecondary,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(colors.surface)
                            .border(BorderStroke(dims.borderThin, colors.outline), CircleShape)
                            .clickable { pickOpen = true },
                ) {
                    Icon(
                        if (inBook) VikiIcons.starFilled else VikiIcons.star,
                        contentDescription = if (inBook) "已收进词本" else "收进词本",
                        tint = if (inBook) colors.primary else colors.textTertiary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            if (pickOpen) {
                VikiWordbookPickDialog(
                    word = word.word,
                    books = wordbooks,
                    onPick = { bookId ->
                        pickOpen = false
                        onToggleWordbook(bookId, word)
                    },
                    onDismiss = { pickOpen = false },
                )
            }

            // —— 卡片：占满剩余高度，内容居中
            val cardBlock: @Composable (Modifier) -> Unit = { cardModifier ->
                BoxWithConstraints(modifier = cardModifier) {
                    val innerMinHeight = maxHeight - 40.dp
                    VikiStudyCard(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = innerMinHeight)
                                    .verticalScroll(scroll),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = if (revealed) Alignment.Start else Alignment.CenterHorizontally,
                        ) {
                            if (!revealed) {
                                // ---------------- 正面 ----------------
                                Text(
                                    word.word,
                                    style = MaterialTheme.vikiType.wordLarge.copy(fontSize = 56.sp, lineHeight = 62.sp),
                                    color = colors.textPrimary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                if (ipaText.isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        ipaText,
                                        style = MaterialTheme.vikiType.caption.copy(fontSize = 18.sp),
                                        color = colors.textSecondary,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                if (chunks.isNotEmpty()) {
                                    Spacer(Modifier.height(18.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                        verticalArrangement = Arrangement.spacedBy(dims.space4),
                                        itemVerticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        chunks.forEachIndexed { idx, chunk ->
                                            SyllableChip(chunk) { onSpeakChunk(chunk, idx) }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(40.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    // 大喇叭：橙渐变圆 + 下沿厚边（设计稿的「可按下的厚纸片」）
                                    Box(Modifier.size(53.dp + 4.dp)) {
                                        Box(
                                            Modifier
                                                .size(53.dp)
                                                .offset(y = 4.dp)
                                                .clip(CircleShape)
                                                .background(colors.primaryDark.copy(alpha = 0.55f)),
                                        )
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier =
                                                Modifier
                                                    .size(53.dp)
                                                    .clip(CircleShape)
                                                    .background(Brush.verticalGradient(listOf(colors.primaryLight, colors.primary)))
                                                    .clickable(onClick = onSpeak),
                                        ) {
                                            Icon(
                                                VikiIcons.speaker,
                                                contentDescription = "读这个词",
                                                tint = Color.White,
                                                modifier = Modifier.size(26.dp),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(15.dp))
                                    Text(
                                        "听一听",
                                        style = MaterialTheme.vikiType.b1.copy(fontSize = 20.sp, fontWeight = FontWeight.ExtraBold),
                                        color = colors.primary,
                                    )
                                }
                                Spacer(Modifier.height(26.dp))
                                Text(
                                    "先自己想一想意思，再翻面",
                                    style = MaterialTheme.vikiType.b1.copy(fontSize = 16.sp),
                                    color = colors.textTertiary,
                                )
                            } else {
                                // ---------------- 背面 ----------------
                                // 单词行：左侧单词 / 音标 / 音节，右上角橙色大喇叭（设计稿）
                                Row(verticalAlignment = Alignment.Top) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            word.word,
                                            style =
                                                MaterialTheme.vikiType.wordMedium.copy(
                                                    // 长词自动降字号，保证一行不被右上角喇叭挤断
                                                    fontSize =
                                                        when {
                                                            word.word.length <= 8 -> 48.sp
                                                            word.word.length <= 11 -> 40.sp
                                                            word.word.length <= 14 -> 34.sp
                                                            else -> 30.sp
                                                        },
                                                    fontWeight = FontWeight.ExtraBold,
                                                    lineHeight = 54.sp,
                                                ),
                                            color = colors.textPrimary,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                        if (ipaText.isNotBlank()) {
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                ipaText,
                                                style = MaterialTheme.vikiType.caption.copy(fontSize = 17.sp),
                                                color = colors.textSecondary,
                                            )
                                        }
                                        if (chunks.isNotEmpty()) {
                                            Spacer(Modifier.height(12.dp))
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(dims.space4),
                                                itemVerticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                chunks.forEachIndexed { idx, chunk ->
                                                    SyllableChip(chunk) { onSpeakChunk(chunk, idx) }
                                                }
                                            }
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Box(Modifier.size(63.dp + 5.dp)) {
                                        Box(
                                            Modifier
                                                .size(63.dp)
                                                .offset(y = 5.dp)
                                                .clip(CircleShape)
                                                .background(colors.primaryDark.copy(alpha = 0.55f)),
                                        )
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier =
                                                Modifier
                                                    .size(63.dp)
                                                    .clip(CircleShape)
                                                    .background(Brush.verticalGradient(listOf(colors.primaryLight, colors.primary)))
                                                    .clickable(onClick = onSpeak),
                                        ) {
                                            Icon(
                                                VikiIcons.speaker,
                                                contentDescription = "读这个词",
                                                tint = Color.White,
                                                modifier = Modifier.size(30.dp),
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(20.dp))
                                VikiDashedLine()
                                Spacer(Modifier.height(22.dp))

                                // 释义：按词性分行（n. / v. / adj. …），词性做浅黄方徽标
                                val senses = vikiSenses(word.pos, word.cn)
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    senses.forEach { sense ->
                                        Row(verticalAlignment = Alignment.Top) {
                                            if (sense.pos.isNotBlank()) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier =
                                                        Modifier
                                                            .size(30.dp)
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .background(colors.yellowBg)
                                                            .border(BorderStroke(1.2.dp, colors.yellowBorder), RoundedCornerShape(6.dp)),
                                                ) {
                                                    Text(
                                                        sense.pos,
                                                        style =
                                                            MaterialTheme.vikiType.pill.copy(
                                                                fontSize = 15.sp,
                                                                fontWeight = FontWeight.ExtraBold,
                                                            ),
                                                        color = colors.yellowDark,
                                                    )
                                                }
                                                Spacer(Modifier.width(12.dp))
                                            }
                                            Text(
                                                sense.cn,
                                                style =
                                                    MaterialTheme.vikiType.definition.copy(
                                                        fontSize = 21.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        lineHeight = 31.sp,
                                                    ),
                                                color = colors.textPrimary,
                                            )
                                        }
                                    }
                                }

                                // 词形 / 常搭配 / 易混：数据在 note 第 14-16 字段，没有就整块不显示
                                val phraseRows =
                                    listOf(
                                        "词形" to parseVikiPhrases(word.form),
                                        "常搭配" to parseVikiPhrases(word.collocation),
                                        "易混" to parseVikiPhrases(word.confusable),
                                    ).filter { it.second.isNotEmpty() }
                                if (phraseRows.isNotEmpty()) {
                                    Spacer(Modifier.height(16.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        phraseRows.forEach { (label, items) ->
                                            Row(verticalAlignment = Alignment.Top) {
                                                Text(
                                                    label,
                                                    style = MaterialTheme.vikiType.caption.copy(fontSize = 15.sp),
                                                    color = colors.textTertiary,
                                                    modifier = Modifier.width(50.dp).padding(top = 8.dp),
                                                )
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    items.forEach { item ->
                                                        val inLibrary = library?.entryOf(item.en) != null
                                                        val chipShape = RoundedCornerShape(12.dp)
                                                        Column(
                                                            modifier =
                                                                Modifier
                                                                    .clip(chipShape)
                                                                    .background(colors.yellowBg)
                                                                    .border(BorderStroke(1.2.dp, colors.yellowBorder), chipShape)
                                                                    .padding(horizontal = 11.dp, vertical = 7.dp),
                                                        ) {
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                            ) {
                                                                Text(
                                                                    item.en,
                                                                    style =
                                                                        MaterialTheme.vikiType.caption.copy(
                                                                            fontSize = 16.5.sp,
                                                                            fontWeight = FontWeight.Bold,
                                                                        ),
                                                                    color = if (inLibrary) colors.primaryDark else colors.textPrimary,
                                                                    modifier =
                                                                        if (inLibrary) {
                                                                            Modifier
                                                                                .clip(RoundedCornerShape(6.dp))
                                                                                .clickable { detailWord = item.en }
                                                                        } else {
                                                                            Modifier
                                                                        },
                                                                )
                                                                // 每个英文都有小喇叭，点了读这一条
                                                                Box(
                                                                    Modifier
                                                                        .size(24.dp)
                                                                        .clip(CircleShape)
                                                                        .clickable { onSpeakSentence(item.en) },
                                                                    contentAlignment = Alignment.Center,
                                                                ) {
                                                                    Icon(
                                                                        VikiIcons.speaker,
                                                                        contentDescription = "朗读 ${item.en}",
                                                                        tint = colors.primaryDark,
                                                                        modifier = Modifier.size(15.dp),
                                                                    )
                                                                }
                                                            }
                                                            if (item.cn.isNotBlank()) {
                                                                Text(
                                                                    item.cn,
                                                                    style = MaterialTheme.vikiType.caption.copy(fontSize = 12.5.sp),
                                                                    color = colors.textSecondary,
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                // 例句：1–3 条，一句话一张浅橙卡；第一张顶部带例句配图（note 的 Image 字段）
                                val examples = parseVikiExamples(word.exampleEn, word.exampleCn)
                                if (examples.isNotEmpty()) {
                                    Spacer(Modifier.height(20.dp))
                                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "例句",
                                            style = MaterialTheme.vikiType.b1.copy(fontSize = 16.sp, fontWeight = FontWeight.ExtraBold),
                                            color = colors.textPrimary,
                                        )
                                        Text(
                                            " ${examples.size} 条 · 上下滑动",
                                            style = MaterialTheme.vikiType.b1.copy(fontSize = 16.sp),
                                            color = colors.textTertiary,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            "点小喇叭读整句",
                                            style = MaterialTheme.vikiType.caption.copy(fontSize = 13.5.sp),
                                            color = colors.textQuaternary,
                                        )
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        examples.forEachIndexed { idx, example ->
                                            Column(
                                                modifier =
                                                    Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(14.dp))
                                                        .background(colors.exampleBg)
                                                        .padding(13.dp),
                                            ) {
                                                if (idx == 0) {
                                                    bitmap?.let { bmp ->
                                                        Image(
                                                            bitmap = bmp,
                                                            contentDescription = null,
                                                            contentScale = ContentScale.Fit,
                                                            modifier =
                                                                Modifier
                                                                    .fillMaxWidth()
                                                                    .heightIn(max = 104.dp)
                                                                    .clip(RoundedCornerShape(12.dp)),
                                                        )
                                                        Spacer(Modifier.height(10.dp))
                                                    }
                                                }
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        vikiHighlight(example.first, word.word),
                                                        style = MaterialTheme.vikiType.exampleEn.copy(fontSize = 18.sp, lineHeight = 26.sp),
                                                        color = colors.textPrimary,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    Box(
                                                        contentAlignment = Alignment.Center,
                                                        modifier =
                                                            Modifier
                                                                .size(40.dp)
                                                                .clip(CircleShape)
                                                                .background(colors.surface)
                                                                .border(BorderStroke(1.2.dp, colors.yellowBorder), CircleShape)
                                                                .clickable { onSpeakSentence(example.first) },
                                                    ) {
                                                        Icon(
                                                            VikiIcons.speaker,
                                                            contentDescription = "朗读例句",
                                                            tint = colors.primaryDark,
                                                            modifier = Modifier.size(19.dp),
                                                        )
                                                    }
                                                }
                                                if (example.second.isNotBlank()) {
                                                    Spacer(Modifier.height(4.dp))
                                                    Text(
                                                        example.second,
                                                        style = MaterialTheme.vikiType.exampleCn.copy(fontSize = 15.sp),
                                                        color = colors.textSecondary,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                // 卡内底部两行提示（设计稿）：进度 + 下一步指引
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    "这一组还剩 $remainingInBatch 张 · 今天还剩 $remainingMinutes 分钟",
                                    style = MaterialTheme.vikiType.caption.copy(fontSize = 15.sp),
                                    color = colors.textTertiary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "记住了就点下面按钮",
                                    style = MaterialTheme.vikiType.caption.copy(fontSize = 15.sp),
                                    color = colors.textQuaternary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }

            val nextButton: @Composable () -> Unit = {
                if (!revealed) {
                    VikiPrimaryButton(text = "看释义", onClick = { revealed = true }, height = 66.dp)
                } else {
                    VikiPrimaryButton(text = "记住了，下一个", onClick = onNext, height = 66.dp)
                }
            }
            if (!wide) {
                cardBlock(Modifier.weight(1f).fillMaxWidth())
                nextButton()
            } else {
                Row(
                    Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    cardBlock(Modifier.weight(1f).fillMaxHeight())
                    Column(
                        Modifier.width(330.dp).fillMaxHeight(),
                    ) {
                        Column(
                            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            StudyBatchSideCard(
                                batchIndex = batchIndex,
                                batchSize = batchSize,
                                remaining = remainingInBatch,
                                studiedMinutes = studiedMinutes,
                                remainingMinutes = remainingMinutes,
                            )
                            StudyHowToSideCard(chunks = chunks, pos = word.pos)
                        }
                        Spacer(Modifier.height(10.dp))
                        nextButton()
                    }
                }
            }
        }
    }

    // 只读单词卡：和学习卡一样弹法，但没有认识/不认识按钮，纯预览
    detailWord?.let { w ->
        WordDetailSheet(word = w, bookCode = null, library = library, onDismiss = { detailWord = null })
    }
}

/** 学习卡外壳：白底、圆角 24、细边 + 近层厚纸片，撑满父容器 */
@Composable
private fun VikiStudyCard(
    modifier: Modifier = Modifier,
    contentPaddingH: Dp = 24.dp,
    contentPaddingV: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    val shape = RoundedCornerShape(24.dp)
    Box(modifier = modifier.padding(bottom = d.shadowOffset)) {
        Box(
            Modifier
                .matchParentSize()
                .offset(y = d.shadowOffset)
                .clip(shape)
                .background(c.shadowHard),
        )
        Box(
            Modifier
                .fillMaxSize()
                .shadow(10.dp, shape, clip = false, ambientColor = c.shadowSoft, spotColor = c.shadowSoft)
                .clip(shape)
                .background(c.surface)
                .border(BorderStroke(d.border, c.outline), shape)
                .padding(horizontal = contentPaddingH, vertical = contentPaddingV),
        ) {
            Column(content = content)
        }
    }
}

/** 学习卡的虚线分隔：音节与释义之间的那条（1.5dp 深色短划） */
@Composable
private fun VikiDashedLine(modifier: Modifier = Modifier) {
    val c = MaterialTheme.vikiColors
    Box(
        modifier
            .fillMaxWidth()
            .height(2.dp)
            .drawBehind {
                drawLine(
                    color = c.outlineStrong.copy(alpha = 0.85f),
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = size.height,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(15f, 13f), 0f),
                )
            },
    )
}

/** 音节胶囊：浅黄底 + 细边（设计稿），点一下读这一段 */
@Composable
private fun SyllableChip(
    text: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val shape = RoundedCornerShape(8.dp)
    // 触控区按规范 56×56（单字母音节也不会低于 44dp 硬线），视觉胶囊靠内边距撑开
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .heightIn(min = 56.dp)
                .widthIn(min = 56.dp)
                .clip(shape)
                .background(colors.yellowBg)
                .border(BorderStroke(1.2.dp, colors.yellowBorder), shape)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.vikiType.b1.copy(fontSize = 20.sp, fontWeight = FontWeight.ExtraBold),
            color = colors.yellowDark,
            maxLines = 1,
        )
    }
}

/** 释义里的一个义项：词性 + 中文 */
private data class VikiSense(
    val pos: String,
    val cn: String,
)

/**
 * 把 POS / CN 合并成「一词性一行」。
 *
 * 数据里常见 `adj. 南方的，南部的； n. 南，南方，南部` 这种一行塞多个词性的写法，
 * 这里按词性标记（n. / v. / adj. …）切开；切不出来就整段当一行、不带徽标。
 */
private fun vikiSenses(
    pos: String,
    cn: String,
): List<VikiSense> {
    val raw = listOf(pos, cn).filter { it.isNotBlank() }.joinToString(" ").trim()
    if (raw.isEmpty()) return listOf(VikiSense("", ""))
    val marks = Regex("(?:^|[\\s；;，,])((?:n|v|vt|vi|adj|adv|prep|conj|pron|num|art|int|aux|phr)\\.)\\s*").findAll(raw).toList()
    if (marks.isEmpty()) return listOf(VikiSense("", raw))
    return marks
        .mapIndexedNotNull { i, m ->
            val start = m.range.last + 1
            val end = if (i + 1 < marks.size) marks[i + 1].range.first else raw.length
            val body = raw.substring(start, end).trim().trim('；', ';', '，', ',', '。', '.')
            if (body.isEmpty()) null else VikiSense(m.groupValues[1], body)
        }.ifEmpty { listOf(VikiSense("", raw)) }
}

/** 例句里把目标词（含 -s / -ed / -ing 等变形）标成深橙加粗 */
private fun vikiHighlight(
    sentence: String,
    word: String,
): AnnotatedString {
    val w = word.lowercase()
    if (w.isBlank() || sentence.isBlank()) return AnnotatedString(sentence)
    val stems = linkedSetOf(w)
    if (w.endsWith("e")) stems += w.dropLast(1)
    if (w.endsWith("y")) stems += w.dropLast(1)
    val suffixes = listOf("", "s", "es", "ed", "d", "ing", "er", "est", "ies", "ied", "ly")
    val variants = stems.flatMap { s -> suffixes.map { s + it } }.distinct().sortedByDescending { it.length }
    val low = sentence.lowercase()
    val ranges = mutableListOf<IntRange>()
    var i = 0
    while (i < low.length) {
        val hit =
            variants.firstOrNull { v ->
                v.isNotBlank() &&
                    low.startsWith(v, i) &&
                    (i == 0 || !low[i - 1].isLetter()) &&
                    (i + v.length >= low.length || !low[i + v.length].isLetter())
            }
        if (hit != null) {
            ranges += i until (i + hit.length)
            i += hit.length
        } else {
            i++
        }
    }
    if (ranges.isEmpty()) return AnnotatedString(sentence)
    return buildAnnotatedString {
        var cursor = 0
        ranges.forEach { r ->
            if (r.first > cursor) append(sentence.substring(cursor, r.first))
            withStyle(SpanStyle(color = Color(0xFFD9681F), fontWeight = FontWeight.ExtraBold)) {
                append(sentence.substring(r.first, r.last + 1))
            }
            cursor = r.last + 1
        }
        if (cursor < sentence.length) append(sentence.substring(cursor))
    }
}

/** 学习卡（v14 旧版，保留对照；线上走 [LearnPanelV15]） */
@Suppress("unused")
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LearnPanelLegacy(
    word: StudyWord,
    /** 词库：词形 / 易混里的英文如果库里也有，点一下弹只读单词卡（不记学习复习） */
    library: VikiLibrary?,
    title: String,
    /** 包里该词的分片音频数（0 = 只做整词），用来决定是否显示音节胶囊 */
    syllableAudioCount: Int,
    onSpeak: () -> Unit,
    onSpeakChunk: (String, Int) -> Unit,
    onAutoSpeak: () -> Unit,
    onNext: () -> Unit,
    onSpeakSentence: (String) -> Unit,
    /** 进卡预合成整句（真机 RTF>1，点完再算等太久），默认不做 */
    onPrefetchSentence: (String) -> Unit = {},
    /** 卡片第一次翻到背面时回调一次：掌握程度里「看过」的唯一置位点 */
    onReveal: () -> Unit = {},
    wordbookWords: Set<String>,
    wordbooks: List<Wordbook>,
    onToggleWordbook: (String, StudyWord) -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    var revealed by remember(word) { mutableStateOf(false) }
    // 第一次翻到背面：置「看过」。只认这一步，不认点喇叭 / 滚动 / 弹层
    LaunchedEffect(word, revealed) { if (revealed) onReveal() }
    var bitmap by remember(word) { mutableStateOf<ImageBitmap?>(null) }

    /** 词形 / 易混里点开的只读单词卡（与搜索命中弹的卡一致，不计学习复习） */
    var detailWord by remember(word) { mutableStateOf<String?>(null) }

    // 应读尽读：进卡就自动读一遍这个词（音效开关关掉时不读，点喇叭仍然出声）
    LaunchedEffect(word) { onAutoSpeak() }

    LaunchedEffect(word) {
        if (word.image.isNotBlank()) {
            bitmap =
                runCatching {
                    val dir = CollectionManager.withCol { media.dir }
                    val file = File(dir, word.image)
                    withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }
                }.getOrNull()
        }
    }

    // 卡片内容可滚，按钮固定底部：翻出释义后内容变长也不会把按钮顶跑
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(dims.cardGap)) {
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
        ) {
            VikiCard {
                var pickOpen by remember(word) { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.vikiType.caption, color = colors.textTertiary)
                    Spacer(Modifier.weight(1f))
                    if (word.isNew) {
                        VikiTag("新词", VikiTone.Orange)
                    }
                    // 收藏：只收词、不改调度。每次点都先问收进哪一本（B 方案），
                    // 弹窗里已经在这一本的点一下就是取消
                    val inBook = wordbookWords.contains(word.word.lowercase())
                    Icon(
                        if (inBook) VikiIcons.starFilled else VikiIcons.star,
                        contentDescription = if (inBook) "已收进词本" else "收进词本",
                        tint = if (inBook) colors.primary else colors.textTertiary,
                        modifier =
                            Modifier
                                .padding(start = dims.space12)
                                .clip(CircleShape)
                                .clickable { pickOpen = true }
                                .padding(6.dp)
                                .size(30.dp),
                    )
                }
                if (pickOpen) {
                    VikiWordbookPickDialog(
                        word = word.word,
                        books = wordbooks,
                        onPick = { bookId ->
                            pickOpen = false
                            onToggleWordbook(bookId, word)
                        },
                        onDismiss = { pickOpen = false },
                    )
                }
                Spacer(Modifier.height(dims.space12))
                Text(
                    word.word,
                    style = MaterialTheme.vikiType.wordMedium.copy(fontSize = 52.sp, fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                )
                val ipaText =
                    listOfNotNull(
                        word.ipa.takeIf { it.isNotBlank() }?.let { "英 $it" },
                        word.ipaUs.takeIf { it.isNotBlank() }?.let { "美 $it" },
                    ).joinToString("  ")
                if (ipaText.isNotBlank()) {
                    Text(ipaText, style = MaterialTheme.vikiType.caption.copy(fontSize = 18.sp), color = colors.textSecondary)
                }
                // 音节：能拆才显示（Mon · day）；且包里必须有对应分片音频，缺音频就整行不显示
                val chunkList = splitSyllableChunks(word.word, word.syllable)
                if (chunkList.size >= 2 && syllableAudioCount == chunkList.size) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(dims.space4),
                        itemVerticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = dims.space4),
                    ) {
                        Text(
                            "音节",
                            style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp),
                            color = colors.textSecondary,
                        )
                        chunkList.forEachIndexed { idx, chunk ->
                            Text(
                                chunk,
                                style = MaterialTheme.vikiType.caption.copy(fontSize = 18.sp),
                                color = colors.primaryDark,
                                modifier =
                                    Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.primarySoft)
                                        .clickable { onSpeakChunk(chunk, idx) }
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(dims.space12))
                Row(horizontalArrangement = Arrangement.spacedBy(dims.space12), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(colors.primarySoft)
                                .clickable(onClick = onSpeak),
                    ) {
                        Icon(VikiIcons.speaker, contentDescription = "读这个词", tint = colors.primaryDark, modifier = Modifier.size(24.dp))
                    }
                    if (!revealed) {
                        Text("点下面按钮看意思", style = MaterialTheme.vikiType.caption, color = colors.textTertiary)
                    }
                }
                if (revealed) {
                    Spacer(Modifier.height(dims.space12))
                    if (word.pos.isNotBlank() || word.cn.isNotBlank()) {
                        Text(
                            listOf(word.pos, word.cn).filter { it.isNotBlank() }.joinToString("  "),
                            style = MaterialTheme.vikiType.exampleCn.copy(fontSize = 24.sp),
                            color = colors.textPrimary,
                        )
                    }
                    // 词形 / 常搭配 / 易混：数据在 note 第 14-16 字段，没有就整块不显示
                    val phraseRows =
                        listOf(
                            "词形" to parseVikiPhrases(word.form),
                            "常搭配" to parseVikiPhrases(word.collocation),
                            "易混" to parseVikiPhrases(word.confusable),
                        ).filter { it.second.isNotEmpty() }
                    if (phraseRows.isNotEmpty()) {
                        Spacer(Modifier.height(dims.space12))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            phraseRows.forEach { (label, items) ->
                                Row(verticalAlignment = Alignment.Top) {
                                    Text(
                                        label,
                                        style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp),
                                        color = colors.textSecondary,
                                        modifier = Modifier.width(52.dp).padding(top = 6.dp),
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        items.forEach { item ->
                                            val inLibrary = library?.entryOf(item.en) != null
                                            Column(
                                                modifier =
                                                    Modifier
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(colors.primarySoft)
                                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                ) {
                                                    Text(
                                                        item.en,
                                                        style =
                                                            MaterialTheme.vikiType.caption.copy(
                                                                fontSize = 17.sp,
                                                                fontWeight = FontWeight.Bold,
                                                            ),
                                                        color = if (inLibrary) colors.primaryDark else colors.textPrimary,
                                                        modifier =
                                                            if (inLibrary) {
                                                                Modifier
                                                                    .clip(RoundedCornerShape(6.dp))
                                                                    .clickable { detailWord = item.en }
                                                            } else {
                                                                Modifier
                                                            },
                                                    )
                                                    // 每个英文都有小喇叭，点了读这一条
                                                    Box(
                                                        Modifier
                                                            .size(26.dp)
                                                            .clip(CircleShape)
                                                            .clickable { onSpeakSentence(item.en) },
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Icon(
                                                            VikiIcons.speaker,
                                                            contentDescription = "朗读 ${item.en}",
                                                            tint = colors.primaryDark,
                                                            modifier = Modifier.size(16.dp),
                                                        )
                                                    }
                                                }
                                                if (item.cn.isNotBlank()) {
                                                    Text(
                                                        item.cn,
                                                        style = MaterialTheme.vikiType.caption.copy(fontSize = 13.sp),
                                                        color = colors.textSecondary,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    bitmap?.let { bmp ->
                        Spacer(Modifier.height(dims.space12))
                        Image(
                            bitmap = bmp,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp),
                        )
                    }
                    // 例句：1–3 条（note 的两个字段里按行一一对应），容器始终可滚；每句右侧 42dp 喇叭读整句
                    val examples = parseVikiExamples(word.exampleEn, word.exampleCn)
                    // 进卡就把前两句交内置引擎先算好：真机 RTF≈1.35，点喇叭再算要干等 5 秒
                    LaunchedEffect(word.word) { examples.take(2).forEach { onPrefetchSentence(it.first) } }
                    if (examples.isNotEmpty()) {
                        Spacer(Modifier.height(dims.space12))
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 168.dp)
                                    .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            examples.forEach { (en, cn) ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            en,
                                            style = MaterialTheme.vikiType.exampleEn.copy(fontSize = 18.sp),
                                            color = colors.textPrimary,
                                        )
                                        if (cn.isNotBlank()) {
                                            Text(
                                                cn,
                                                style = MaterialTheme.vikiType.exampleCn.copy(fontSize = 16.sp),
                                                color = colors.textSecondary,
                                            )
                                        }
                                    }
                                    Box(
                                        Modifier
                                            .size(42.dp)
                                            .clip(CircleShape)
                                            .background(colors.primarySoft)
                                            .clickable { onSpeakSentence(en) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            VikiIcons.speaker,
                                            contentDescription = "朗读例句",
                                            tint = colors.primaryDark,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (!revealed) {
            VikiPrimaryButton(text = "看释义", onClick = { revealed = true })
        } else {
            VikiPrimaryButton(text = "记住了，下一个", onClick = onNext)
        }
    }

    // 只读单词卡：和学习卡一样弹法，但没有认识/不认识按钮，纯预览
    detailWord?.let { w ->
        WordDetailSheet(word = w, bookCode = null, library = library, onDismiss = { detailWord = null })
    }
}

/** 词形 / 常搭配 / 易混的一条：英文（或形态）+ 中文 */
private data class VikiPhrase(
    val en: String,
    val cn: String,
)

/** 「watches::第三人称单数」按行一条；没写 :: 就整行当英文，中文留空 */
private fun parseVikiPhrases(raw: String): List<VikiPhrase> =
    raw.split('\n').mapNotNull { line ->
        val text = line.trim()
        if (text.isEmpty()) return@mapNotNull null
        val idx = text.indexOf("::")
        if (idx <= 0) {
            VikiPhrase(text, "")
        } else {
            VikiPhrase(text.substring(0, idx).trim(), text.substring(idx + 2).trim())
        }
    }

/** 例句：ExampleEn / ExampleCn 两个字段按行一一对应，最多取 3 条；老的单行数据天然兼容 */
private fun parseVikiExamples(
    en: String,
    cn: String,
): List<Pair<String, String>> {
    val ens = en.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
    val cns = cn.split('\n').map { it.trim() }
    return ens.mapIndexed { i, e -> e to (cns.getOrNull(i) ?: "") }.take(3)
}

// ------------------------------------------------------------------ 横屏学习页右栏（t15-learn-a）

/** 「这一组 n / N」：进度条 + 还剩几张 + 今天已学几分钟。 */
@Composable
private fun StudyBatchSideCard(
    batchIndex: Int,
    batchSize: Int,
    remaining: Int,
    studiedMinutes: Int,
    remainingMinutes: Int = 0,
) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    val total = batchSize.coerceAtLeast(1)
    VikiCard(contentPaddingH = 16.dp, contentPaddingV = 14.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("这一组", style = MaterialTheme.vikiType.h5.copy(fontSize = 17.sp), color = c.textPrimary, modifier = Modifier.weight(1f))
            Text("$batchIndex / $total", style = MaterialTheme.vikiType.b3, color = c.textTertiary)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 9.dp)
                .height(d.progressHeight)
                .clip(RoundedCornerShape(99.dp))
                .background(c.track),
        ) {
            Box(
                Modifier
                    .fillMaxWidth((batchIndex.toFloat() / total).coerceIn(0f, 1f).coerceAtLeast(0.04f))
                    .height(d.progressHeight)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Brush.horizontalGradient(listOf(c.primaryLight, c.primary))),
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("还剩 $remaining 张", style = MaterialTheme.vikiType.b3, color = c.textSecondary, modifier = Modifier.weight(1f))
            Text("今天还剩 $remainingMinutes 分钟", style = MaterialTheme.vikiType.b3, color = c.textQuaternary)
        }
    }
}

/** 「新词怎么记」：居中一句 + 音节数 / 词性小胶囊。 */
@Composable
private fun StudyHowToSideCard(
    chunks: List<String>,
    pos: String,
) {
    val c = MaterialTheme.vikiColors
    VikiCard(
        tone = VikiTone.Yellow,
        fillOverride = c.highlight,
        borderOverride = c.outline,
        contentPaddingH = 16.dp,
        contentPaddingV = 15.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(VikiIcons.pencil, contentDescription = null, tint = c.primaryDark, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
            Text("新词怎么记", style = MaterialTheme.vikiType.h5.copy(fontSize = 16.sp), color = c.textPrimary)
        }
        Box(Modifier.fillMaxWidth().heightIn(min = 96.dp), contentAlignment = Alignment.Center) {
            Text(
                "先自己想一想意思，再翻面",
                style = MaterialTheme.vikiType.b1.copy(fontSize = 17.sp),
                color = c.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            if (chunks.size >= 2) {
                MiniInfoChip("${chunks.size} 个音节")
            }
            if (pos.isNotBlank()) {
                MiniInfoChip(pos)
            }
        }
    }
}

@Composable
private fun MiniInfoChip(text: String) {
    val c = MaterialTheme.vikiColors
    Box(
        Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(c.surface)
            .border(BorderStroke(MaterialTheme.vikiDimens.borderThin, c.outline), RoundedCornerShape(99.dp))
            .padding(horizontal = 11.dp, vertical = 5.dp),
    ) {
        Text(text, style = MaterialTheme.vikiType.b3.copy(fontSize = 12.5.sp), color = c.textSecondary, maxLines = 1)
    }
}
