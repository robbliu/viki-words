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
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.report.WordReport
import com.ichi2.anki.viki.BatchOrder
import com.ichi2.anki.viki.PoolPhase
import com.ichi2.anki.viki.PronAttempt
import com.ichi2.anki.viki.PronDayStats
import com.ichi2.anki.viki.PronKind
import com.ichi2.anki.viki.PronSource
import com.ichi2.anki.viki.RemainingInfo
import com.ichi2.anki.viki.StudyFilter
import com.ichi2.anki.viki.StudyWord
import com.ichi2.anki.viki.VikiDay
import com.ichi2.anki.viki.VikiMastery
import com.ichi2.anki.viki.VikiPron
import com.ichi2.anki.viki.VikiStudy
import com.ichi2.anki.viki.VikiWeak
import com.ichi2.anki.viki.Wordbook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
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
    /** 主会话出词范围：开始学习混出 / 只看新词 / 该复习啦；限定词集路径不使用 */
    filter: StudyFilter = StudyFilter.MIXED,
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
    /** 新建一本词本并把当前词收进去 */
    onCreateWordbookAndAdd: (String, StudyWord) -> Unit = { _, _ -> },
    /**
     * 系统返回键的「退出请求」计数器（2026-12-14 举一反三）：返回键以前直接 onExit，
     * 与左上 ✕ 的「继续/退出」确认不一致，一按返回就静默离开。现在改成与 ✕ 同一条路：
     * 收到递增就弹确认。
     */
    backRequest: Int = 0,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    val speaker = rememberVikiSpeaker()
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    var batch by remember { mutableStateOf<List<StudyWord>>(emptyList()) }
    var phase by remember { mutableStateOf(StudyPhase.LOADING) }

    // 屏幕常亮：设置页开关生效于学习页（结算页不再占用常亮）
    val keepScreenOn = remember { vikiKeepScreenOn(ctx) }
    val view = LocalView.current
    val wantKeepScreenOn = keepScreenOn && phase != StudyPhase.DONE
    DisposableEffect(wantKeepScreenOn) {
        val previous = view.keepScreenOn
        view.keepScreenOn = wantKeepScreenOn
        onDispose { view.keepScreenOn = previous }
    }

    /** 当前池：核心池 / 继续池 */
    var pool by remember { mutableStateOf(PoolPhase.CORE) }
    var index by remember { mutableStateOf(0) }
    var correct by remember { mutableStateOf(0) }
    var wrongWords by remember { mutableStateOf<List<String>>(emptyList()) }

    /** 当前这一组里每个词的跟读结果（同题再读只取最新） */
    var pronRecords by remember { mutableStateOf<List<PronAttempt>>(emptyList()) }
    var pronTask by remember { mutableStateOf<PronTask?>(null) }
    var pronSeen by remember { mutableIntStateOf(0) }

    /** 这一组里当场「学会啦」移出错题本的词（拼写类答对凑够次数时才有） */
    var graduatedWords by remember { mutableStateOf<List<String>>(emptyList()) }
    var remaining by remember { mutableStateOf(RemainingInfo(0, 0, 0, 0)) }
    var doneLine by remember { mutableStateOf("") }

    /** 结算页数据（DONE 阶段算一次，翻到别的阶段就清掉） */
    var summary by remember { mutableStateOf<SummaryData?>(null) }

    /** 结算主 / 次按钮各自的去向（与文案配套，避免按文案反推行为） */
    var primaryNav by remember { mutableStateOf(SummaryNav.Exit) }
    var secondaryNav by remember { mutableStateOf<SummaryNav?>(null) }

    /** 本组净学习秒数：每秒 +1，弹空闲浮层时停走 */
    var studySec by remember { mutableIntStateOf(0) }
    LaunchedEffect(phase) {
        if (phase == StudyPhase.DONE) {
            // 2026-12-15 空态兜底：批次为空（队列掏空 / 没有可学词）也要出一份可退出的结算数据，
            // 不再把 summary 置 null 卡在「正在整理这一组…」。空批次分支在 buildStudySummary 内部。
            val outcome =
                runCatching {
                    withContext(Dispatchers.IO) {
                        buildStudySummary(
                            ctx,
                            batch,
                            wrongWords,
                            graduatedWords,
                            correct,
                            studySec,
                            remaining,
                            pool,
                            scopeLabel,
                            pronRecords,
                            filter,
                        )
                    }
                }.getOrElse { e ->
                    Timber.w(e, "VikiStudy: buildStudySummary failed")
                    android.util.Log.w(
                        "VikiStudyAudit",
                        "SUMMARY_FALLBACK entry=${studyAuditEntry(scopeLabel, filter)} pool=$pool batch=${batch.size}",
                        e,
                    )
                    null
                }
            if (outcome != null) {
                android.util.Log.w(
                    "VikiStudyAudit",
                    "SUMMARY_OK entry=${studyAuditEntry(scopeLabel, filter)} pool=$pool batch=${batch.size} title=${outcome.data.title}",
                )
                summary = outcome.data
                primaryNav = outcome.primaryNav
                secondaryNav = outcome.secondaryNav
            } else {
                // 兜底：结算数据整理失败也不能永远停在「正在整理这一组…」，给一张中性的可退出页。
                summary = studyFallbackSummary(studySec, correct, batch.size)
                primaryNav = SummaryNav.Exit
                secondaryNav = null
            }
        } else {
            summary = null
            primaryNav = SummaryNav.Exit
            secondaryNav = null
        }
    }
    var loadedOnce by remember { mutableStateOf(false) }
    var quizPlan by remember { mutableStateOf<List<StudyQuizItem>>(emptyList()) }

    /** 答错回炉：先看一遍这个词的卡，再换一档考一次（一组里每个词只回炉一次） */
    var lookBack by remember { mutableStateOf<LookBackState?>(null) }
    var retriedWords by remember { mutableStateOf<Set<String>>(emptySet()) }

    /** 复习词产出题答错的原地补答（同一道题带提示重出，不换题型、不弹回炉卡） */
    var inPlace by remember { mutableStateOf<InPlaceRetry?>(null) }

    /** 空闲守护：60 秒没有触控就弹「还在学习吗？」，弹层期间计时暂停；触控本身也同步给计时器 */
    val idleTracker = rememberVikiIdleTracker(onTouch = { WordReport.touch() })
    var idleDialog by remember { mutableStateOf(false) }
    val phaseNow = rememberUpdatedState(phase)
    val idleNow = rememberUpdatedState(idleDialog)
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            if (phaseNow.value != StudyPhase.LOADING && phaseNow.value != StudyPhase.DONE && !idleNow.value) studySec++
        }
    }
    // 只有新词走「看卡」阶段；复习词直接进检测，避免开卷
    var learnIndex by remember { mutableStateOf(0) }
    // 退出要确认：小孩很容易蹭到左上角，别一碰就把学了一半的一组丢掉
    var confirmExit by remember { mutableStateOf(false) }

    val learnWords = remember(batch) { batch.filter { it.isNew } }

    // 最后一个词的结账在 IO 协程里写 dayword；下一组取词前必须先等它落完，
    // 否则 settledToday 少算一个刚结的新词，目标 7 时会再放一个进来变成 8。
    val settleJobRef = remember { arrayOfNulls<Job>(1) }

    suspend fun awaitSettle() {
        settleJobRef[0]?.join()
        settleJobRef[0] = null
    }

    /**
     * 当前词最后一道记忆题答完：若这是该词最后一项，先出跟读页，跟读结束再推进 index；
     * 不是最后一项就直接推进。跟读不参与记忆对错与调度。
     */
    suspend fun advanceWithPron(
        word: StudyWord,
        isLastOfWord: Boolean,
    ) {
        if (isLastOfWord) {
            val task =
                withContext(Dispatchers.IO) {
                    buildPronTask(ctx, word, pronSeen + 1, batch.size.coerceAtLeast(1))
                }
            pronTask = task
        } else {
            index += 1
            if (index >= quizPlan.size) {
                awaitSettle()
                remaining = withContext(Dispatchers.IO) { VikiStudy.remaining(ctx) }
                phase = StudyPhase.DONE
            }
        }
    }

    suspend fun beginQuiz() {
        try {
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
            android.util.Log.w(
                "VikiStudyAudit",
                "QUIZ_PLAN_OK entry=${studyAuditEntry(scopeLabel, filter)} size=${plan.size}",
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            // 组题失败不能停在「准备检查…」：记审计日志并落一张空批次结算页让用户能退。
            Timber.w(e, "VikiStudy: beginQuiz failed")
            android.util.Log.w(
                "VikiStudyAudit",
                "QUIZ_PLAN_FAILED entry=${studyAuditEntry(scopeLabel, filter)} batch=${batch.size}",
                e,
            )
            batch = emptyList()
            quizPlan = emptyList()
            summary = null
            phase = StudyPhase.DONE
        }
    }

    suspend fun load() {
        // 续组时先把界面切回加载态，避免上一组的结算页残留；任何异常/取消都必须离开加载态，
        // 不能停在此处只留一句「正在整理这一组…」。
        phase = StudyPhase.LOADING
        Timber.w("VikiStudy: load start pool=%s filter=%s", pool, filter)
        try {
            awaitSettle()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            Timber.w(e, "VikiStudy: awaitSettle failed")
        }
        Timber.w("VikiStudy: load awaitSettle done pool=%s", pool)
        try {
            val size = VikiStudy.batchSize(ctx)
            val next =
                withContext(Dispatchers.IO) {
                    // 错题本 / 词本：范围是用户挑的那批词；首页：今日队列
                    val scope = scopeWords
                    if (scope != null) {
                        Timber.w("VikiStudy: load 词集练习 scopeSize=%d words=%s", scope.size, scope)
                        VikiStudy.nextBatchInWords(scope, order, size, ctx)
                    } else {
                        Timber.w("VikiStudy: load 主会话(scope=null) filter=%s pool=%s", filter, pool)
                        // #130 根治 + 2026-12-18 恢复原设计：主会话直接读原册库存（不建/读筛牌组），
                        // 每次取词都是一次新鲜查询：答过的卡（今日已答排除）自然掉出。
                        var picked = VikiStudy.nextBatch(pool, filter, size, ctx)
                        // 目标池取空且该入口的目标已清 → 重入降级进继续池（加分练习，可超目标）。
                        if (picked.isEmpty() && pool == PoolPhase.CORE) {
                            val rem = VikiStudy.remaining(ctx)
                            val coreDone =
                                when (filter) {
                                    StudyFilter.MIXED -> rem.coreCleared
                                    StudyFilter.NEW_ONLY -> rem.remNew == 0
                                    StudyFilter.REVIEW_ONLY -> rem.remRev == 0
                                }
                            if (coreDone) {
                                val cont = VikiStudy.nextBatch(PoolPhase.CONT, filter, size, ctx)
                                if (cont.isNotEmpty()) {
                                    pool = PoolPhase.CONT
                                    picked = cont
                                }
                            }
                        }
                        picked
                    }
                }
            Timber.w("VikiStudy: load nextBatch done size=%d", next.size)
            batch = next
            index = 0
            correct = 0
            wrongWords = emptyList()
            graduatedWords = emptyList()
            lookBack = null
            retriedWords = emptySet()
            inPlace = null
            remaining =
                if (scopeWords != null) {
                    RemainingInfo(0, 0, 0, 0)
                } else {
                    withContext(Dispatchers.IO) { VikiStudy.remaining(ctx) }
                }
            quizPlan = emptyList()
            pronTask = null
            pronRecords = emptyList()
            pronSeen = 0
            doneLine = ""
            learnIndex = 0
            // 一组里没有新词（纯复习）就直接进检测，不给看卡
            phase =
                when {
                    next.isEmpty() -> StudyPhase.DONE
                    next.any { it.isNew } -> StudyPhase.LEARN
                    else -> StudyPhase.PREP
                }
            Timber.w("VikiStudy: load done -> phase=%s size=%d", phase, next.size)
        } catch (e: kotlinx.coroutines.CancellationException) {
            Timber.w("VikiStudy: load cancelled")
            throw e
        } catch (e: Throwable) {
            Timber.w(e, "VikiStudy: load failed")
            android.util.Log.w("VikiStudyAudit", "LOAD_FAILED entry=${studyAuditEntry(scopeLabel, filter)} pool=$pool", e)
            batch = emptyList()
            remaining = RemainingInfo(0, 0, 0, 0)
            summary = null
            phase = StudyPhase.DONE
        }
    }

    /** 结算页按钮去向：目标池续一组 / 进继续池 / 限定词集再来一组 / 回首页 */
    fun applyNav(nav: SummaryNav) {
        Timber.w("VikiStudy: applyNav nav=%s pool=%s", nav, pool)
        // 防连点：结算页按钮在 recomposition 前被点两下会并发两次 load()。
        if (phase == StudyPhase.LOADING) {
            android.util.Log.w("VikiStudyAudit", "LOAD_DUPLICATE_IGNORED nav=$nav")
            return
        }
        when (nav) {
            SummaryNav.Exit -> onExit()
            SummaryNav.RepeatScope,
            SummaryNav.ContinueCore,
            -> scope.launch { load() }
            SummaryNav.ContinueCont -> {
                pool = PoolPhase.CONT
                scope.launch { load() }
            }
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
        speaker.stop()
        Timber.w("VikiStudy: exitStudy(local) phase=%s index=%d/%d pool=%s", phase, index, quizPlan.size, pool)
        Timber.w(Throwable("VikiStudy exit trace"), "VikiStudy: exitStudy(local) trace")
        WordReport.tick()
        WordReport.end(ctx, "back")
        onExit()
    }

    // 60 秒没有任何触控 → 弹层并停表；完成页、加载页、确认退出时不打扰
    VikiIdleWatch(
        tracker = idleTracker,
        enabled = !idleDialog && !confirmExit && phase != StudyPhase.DONE && phase != StudyPhase.LOADING,
        onIdle = {
            // 只扣「最后一次触控之后」这 60 秒空转，点喇叭/翻页都算学习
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
                .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = dims.screenEdge),
            verticalArrangement = Arrangement.spacedBy(dims.cardGap),
        ) {
            Spacer(Modifier.height(dims.space12))
            // 2026-12-12 用户三连问（第二次抓到）：结算页左上角出现两个 ✕。
            // 根因：结算页自带 ✕ + 胶囊，外层学习顶栏（✕ + 进度条 + 「完成」）在 DONE 阶段没关，
            // 于是两个 ✕ 叠成一列。DONE 阶段进度条本就满格、「完成」标签也是废信息，
            // 直接不画外层顶栏，✕ / 胶囊交给结算页自己的页头（与题库结算页保持同一形态）。
            if (phase != StudyPhase.DONE) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 退出放顶栏左侧：设计稿是 54dp 圆形 ✕（白底细边）
                    VikiQuitChip(
                        onClick = {
                            speaker.stop()
                            confirmExit = true
                        },
                        size = 54.dp,
                        contentDesc = "退出学习",
                    )
                    Spacer(Modifier.width(dims.space8))
                    VikiPillProgress(
                        progress =
                            when (phase) {
                                StudyPhase.QUIZ ->
                                    if (pronTask != null) {
                                        (pronSeen.toFloat() + 1f) / batch.size.coerceAtLeast(1)
                                    } else {
                                        (index.toFloat() + 1f) / quizPlan.size.coerceAtLeast(1)
                                    }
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
                            StudyPhase.QUIZ ->
                                if (pronTask != null) {
                                    "${pronSeen + 1}/${batch.size.coerceAtLeast(1)}"
                                } else {
                                    "${index + 1}/${quizPlan.size.coerceAtLeast(1)}"
                                }
                            else -> "${index + 1}/${batch.size.coerceAtLeast(1)}"
                        },
                        style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.ExtraBold),
                        color = colors.textPrimary,
                    )
                }
            }

            // 内容区占满剩余高度：滚动交给内部，底部按钮因此固定不动
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (phase) {
                    StudyPhase.LOADING ->
                        Text(
                            "正在取今天的词…",
                            style = MaterialTheme.vikiType.t135,
                            color = colors.textSecondary,
                        )

                    // 学习卡只给新词（第一次见）；复习词不看卡，直接进检测，避免开卷
                    StudyPhase.LEARN -> {
                        val word = learnWords.getOrNull(learnIndex)
                        if (word == null) {
                            phase = StudyPhase.PREP
                        } else {
                            // 翻到下一张词卡 / 进入检测：先掐掉上一张卡还没播完的整词-音节-回读序列
                            DisposableEffect(word) { onDispose { speaker.stop() } }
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
                                onAutoSpeak = {
                                    // 切到下一个词先停掉上一个词尚未播完的音节/整词
                                    speaker.stop()
                                    speaker.speakWordThenSyllables(word.word, word.syllable)
                                },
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
                                    speaker.stop()
                                    if (learnIndex + 1 >= learnWords.size) {
                                        phase = StudyPhase.PREP
                                    } else {
                                        learnIndex += 1
                                    }
                                },
                                wordbookWords = wordbookWords,
                                wordbooks = wordbooks,
                                onToggleWordbook = onToggleWordbook,
                                onCreateWordbookAndAdd = onCreateWordbookAndAdd,
                            )
                        }
                    }

                    // 看卡阶段结束（或整组都是复习词）→ 组内检测
                    StudyPhase.PREP -> {
                        LaunchedEffect(Unit) { beginQuiz() }
                        Text(
                            "准备检查…",
                            style = MaterialTheme.vikiType.t135,
                            color = colors.textSecondary,
                        )
                    }

                    StudyPhase.QUIZ -> {
                        val lb = lookBack
                        val ip = inPlace
                        val item = quizPlan.getOrNull(index)
                        val pt = pronTask
                        if (pt != null) {
                            VikiPronScreen(
                                task = pt,
                                source = if (pt.isNew) PronSource.NEW_WORD else PronSource.REVIEW_SENTENCE,
                                onFinished = { attempt ->
                                    pronRecords = pronRecords.filter { it.taskKey != attempt.taskKey } + attempt
                                    pronTask = null
                                    pronSeen += 1
                                    index += 1
                                    if (index >= quizPlan.size) {
                                        scope.launch {
                                            awaitSettle()
                                            remaining = withContext(Dispatchers.IO) { VikiStudy.remaining(ctx) }
                                            phase = StudyPhase.DONE
                                        }
                                    }
                                },
                            )
                        } else if (ip != null && ip.card) {
                            // 答错先看卡背面，再重出同一道题
                            VikiLookBackCard(
                                word = ip.item.word.word,
                                cn = ip.item.word.cn,
                                pos = ip.item.word.pos,
                                syllable =
                                    ip.item.word.syllable
                                        .ifBlank { ip.item.question.syllable },
                                exampleEn = ip.item.word.exampleEn,
                                exampleCn = ip.item.word.exampleCn,
                                progressLabel = null,
                                speaker = speaker,
                                onContinue = { inPlace = ip.copy(card = false, attempt = 1) },
                                onQuit = {
                                    speaker.stop()
                                    confirmExit = true
                                },
                                showQuit = false,
                            )
                        } else if (ip != null) {
                            // 原地补答：同一道题重出，提示递进（第 1 次音节骨架、第 2 次完整音节块）
                            QuizRunner(
                                question = ip.item.question,
                                mode = ip.item.mode,
                                index = index,
                                total = quizPlan.size,
                                speaker = speaker,
                                showProgress = false,
                                lookBackOnWrong = false,
                                // 同一道题重出：换 attempt 就重置输入/判定/submitted，否则按钮点不动
                                attemptKey = ip.attempt,
                                hint = retryHintOf(ip.item.word.word, ip.item.question.syllable, ip.attempt),
                                onAnswer = { ok ->
                                    val word = ip.item.word
                                    val ipLast =
                                        quizPlan
                                            .getOrNull(index + 1)
                                            ?.word
                                            ?.word
                                            ?.equals(word.word, ignoreCase = true) != true
                                    if (ok) {
                                        WordReport.onAnswer(
                                            ctx,
                                            isNew = word.isNew,
                                            isCorrect = true,
                                            wordKey = word.word,
                                            book = word.bookCode,
                                            unit = library?.unitOfWord(word.bookCode, word.word),
                                        )
                                        // 补答成功：不降掌握档、不加写作分（被提示着拼对 ≠ 写得出），
                                        // Anki 只按「错过一次」结账
                                        scope.launch {
                                            withContext(Dispatchers.IO) {
                                                val outcome =
                                                    VikiStudy.settle(ctx, word, true, produced = true, afterFail = true)
                                                // 补答是在结算之后才点的，这里同样按「完成」记账（但算错过）
                                                if (outcome.countAsNew || outcome.countAsReview) {
                                                    WordReport.onWordSettled(
                                                        ctx,
                                                        isNew = outcome.countAsNew,
                                                        ok = false,
                                                        wordKey = word.word,
                                                        book = word.bookCode,
                                                        unit = library?.unitOfWord(word.bookCode, word.word),
                                                    )
                                                }
                                            }
                                        }
                                        inPlace = null
                                        scope.launch { advanceWithPron(word, ipLast) }
                                    } else if (ip.attempt < vikiAnswerRetry(ctx)) {
                                        inPlace = ip.copy(attempt = ip.attempt + 1)
                                    } else {
                                        // 补答全错：按失败收口（进错题本、清计数、今天再来一次）
                                        inPlace = null
                                        wrongWords = wrongWords + word.word
                                        WordReport.onAnswer(
                                            ctx,
                                            isNew = word.isNew,
                                            isCorrect = false,
                                            wordKey = word.word,
                                            book = word.bookCode,
                                            unit = library?.unitOfWord(word.bookCode, word.word),
                                        )
                                        scope.launch {
                                            withContext(Dispatchers.IO) { VikiWeak.markOutputWrong(ctx, word.word) }
                                            advanceWithPron(word, ipLast)
                                        }
                                    }
                                },
                                onQuit = {
                                    speaker.stop()
                                    confirmExit = true
                                },
                            )
                        } else if (lb != null && !lb.asked) {
                            VikiLookBackCard(
                                word = lb.word,
                                cn = lb.cn,
                                pos = lb.pos,
                                syllable = lb.syllable,
                                exampleEn = lb.exampleEn,
                                exampleCn = lb.exampleCn,
                                progressLabel = null,
                                speaker = speaker,
                                onContinue = { lookBack = lb.copy(asked = true) },
                                onQuit = {
                                    speaker.stop()
                                    confirmExit = true
                                },
                                showQuit = false,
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
                                onAnswer = {
                                    val retryWord = quizPlan.getOrNull(lb.index)?.word
                                    val retryLast =
                                        retryWord != null &&
                                            quizPlan
                                                .getOrNull(lb.index + 1)
                                                ?.word
                                                ?.word
                                                ?.equals(retryWord.word, ignoreCase = true) != true
                                    lookBack = null
                                    if (retryWord != null) {
                                        scope.launch { advanceWithPron(retryWord, retryLast) }
                                    } else {
                                        index += 1
                                        if (index >= quizPlan.size) {
                                            scope.launch {
                                                remaining = withContext(Dispatchers.IO) { VikiStudy.remaining(ctx) }
                                                phase = StudyPhase.DONE
                                            }
                                        }
                                    }
                                },
                                lookBackOnWrong = false,
                                attemptKey = lb,
                                onQuit = {
                                    speaker.stop()
                                    confirmExit = true
                                },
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
                                // 题号 + 词面双保险作 key：换词强制清空拼写 / 选项残留（2026-12-16 槽位残留）
                                attemptKey = "$index:${item.word.word}",
                                onAnswer =
                                    answer@{ ok ->
                                        val word = item.word
                                        // 复习词的产出题（拼写 / 听写）答错：先原地补答，不弹回炉卡、不当场降档——
                                        // 一次没拼出来不等于不认识（2026-12 口径）
                                        if (!ok &&
                                            scopeWords == null &&
                                            item.mode.countsForWeakProgress() &&
                                            !word.isNew &&
                                            vikiAnswerRetry(ctx) > 0
                                        ) {
                                            // 先给一张词卡背面（用户以为「再看一次」会把卡背面翻回来），
                                            // 点「看完了，再拼一次」才重出同一道题
                                            inPlace = InPlaceRetry(item, attempt = 0, card = true)
                                            return@answer
                                        }
                                        // 新词有两道题（识别 + 轻量输出）：同一张卡只结账一次，
                                        // 且按「两题全对」结账——否则一道答错、一道答对，第二次会把 AGAIN 覆盖成 GOOD。
                                        val failedBefore =
                                            !ok || wrongWords.any { it.equals(word.word, ignoreCase = true) }
                                        val isLastOfWord =
                                            quizPlan
                                                .getOrNull(index + 1)
                                                ?.word
                                                ?.word
                                                ?.equals(word.word, ignoreCase = true) != true
                                        WordReport.onAnswer(
                                            ctx,
                                            isNew = word.isNew,
                                            isCorrect = ok,
                                            wordKey = word.word,
                                            book = word.bookCode,
                                            unit = library?.unitOfWord(word.bookCode, word.word),
                                        )
                                        if (ok) correct += 1 else wrongWords = wrongWords + word.word
                                        settleJobRef[0] =
                                            scope.launch {
                                                withContext(Dispatchers.IO) {
                                                    val produced = item.mode.countsForWeakProgress()
                                                    // 学习会话里出了拼写 / 听写且拼对，
                                                    // 和在小测里一样推进「跨天写对几次算掌握」（同天只算一次在 VikiWeak 里管）
                                                    if (ok && produced) {
                                                        // 产出（拼写 / 听写）+1.0 分
                                                        VikiMastery.markWriteScore(ctx, word.word, 2)
                                                        if (VikiWeak.markOutputRight(ctx, word.word)) {
                                                            graduatedWords = graduatedWords + word.word
                                                        }
                                                    } else if (ok && item.mode.isLightOutput()) {
                                                        // 轻量输出（乱序 / 音节）+0.5 分：算写作进度，但不算「写得出」
                                                        VikiMastery.markWriteScore(ctx, word.word, 1)
                                                        VikiMastery.markRecognizeRight(ctx, word.word)
                                                    } else if (ok) {
                                                        // 识别类答对：跨天计 1 次 → 升到「认得出」
                                                        VikiMastery.markRecognizeRight(ctx, word.word)
                                                    }
                                                    // 结算点：这个词的最后一道题（复习词就是它唯一那道）
                                                    if (isLastOfWord) {
                                                        val outcome =
                                                            VikiStudy.settle(
                                                                ctx,
                                                                word,
                                                                ok && !failedBefore,
                                                                produced = produced,
                                                                afterFail = failedBefore,
                                                            )
                                                        // 上报口径：真正写进调度且属于今日目标盘的词才算完成
                                                        // （选择题不写调度、计划外新词/提前复习不计今日目标）
                                                        if (outcome.countAsNew || outcome.countAsReview) {
                                                            WordReport.onWordSettled(
                                                                ctx,
                                                                isNew = outcome.countAsNew,
                                                                ok = ok && !failedBefore,
                                                                wordKey = word.word,
                                                                book = word.bookCode,
                                                                unit = library?.unitOfWord(word.bookCode, word.word),
                                                            )
                                                        }
                                                    }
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
                                                advanceWithPron(word, isLastOfWord)
                                            }
                                    },
                                onQuit = {
                                    speaker.stop()
                                    confirmExit = true
                                },
                            )
                        }
                    }

                    StudyPhase.DONE -> {
                        val s = summary
                        if (s == null) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    "正在整理这一组…",
                                    style = MaterialTheme.vikiType.t135,
                                    color = colors.textTertiary,
                                )
                            }
                        } else {
                            VikiSummaryScreen(
                                data = s,
                                onPrimary = {
                                    summary = null
                                    applyNav(primaryNav)
                                },
                                onClose = { onExit() },
                                onSecondary = {
                                    summary = null
                                    applyNav(secondaryNav ?: SummaryNav.Exit)
                                },
                            )
                        }
                    }
                }
            }
        }

        // 空闲浮层：2026-12-14 改成页内浮层（原来 Dialog 独立窗口点「继续」无效）。
        // 关浮层的同时把空闲计时推到当下，否则 500ms 后又被判空闲、浮层立刻回来。
        if (idleDialog) {
            VikiIdleOverlay(
                onContinue = {
                    idleTracker.bump()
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

    // 系统返回键：与左上 ✕ 一样先问一句，不静默退出（只认变化，旧计数不能当成一次按键）
    var seenBack by remember { mutableIntStateOf(backRequest) }
    LaunchedEffect(backRequest) {
        if (backRequest != seenBack) {
            seenBack = backRequest
            speaker.stop()
            confirmExit = true
        }
    }

    // 退出确认：与所有做题页共用 VikiQuitConfirmDialog（白卡左对齐 + 两个全宽胶囊）
    // 2026-12-09 巡检 P0-2：原来用 batch.size（整组词数）+ learnIndex 拼句子，实测出现
    // 「这一组 7 个词，你已经学了 0 个」而同屏进度是 1/2 —— 两个分母不一致。
    // 改为按当前阶段取数，跟顶部进度条同源，一句话只有一个分母。
    if (confirmExit) {
        val bodyText =
            when {
                phase == StudyPhase.QUIZ && batch.isNotEmpty() ->
                    "这组 ${batch.size} 个词，你已经答了 $index 个词。\n学过的都记着，下次接着来。"
                learnWords.isNotEmpty() ->
                    "这组新词 ${learnWords.size} 个，你在看第 ${learnIndex + 1} 个。\n学过的都记着，下次接着来。"
                else -> "走了下次接着来。"
            }
        VikiQuitConfirmDialog(
            title = "还没学完，要走吗？",
            body = bodyText,
            stayLabel = "继续",
            onStay = { confirmExit = false },
            onQuit = {
                confirmExit = false
                exitStudy()
            },
        )
    }
}

/** 结算页按钮去向（与 SummaryData 文案配套，行为由枚举决定，不按文案反推） */
@Suppress("UNUSED_PARAMETER")
private enum class SummaryNav {
    ContinueCore,
    ContinueCont,
    RepeatScope,
    Exit,
}

/** 结算页数据：把学习组的结果装成 SummaryData（档位 / 到期 / 错题本余次交给 VikiSummary.enrich） */
private data class SummaryOutcome(
    val data: SummaryData,
    val primaryNav: SummaryNav,
    val secondaryNav: SummaryNav? = null,
)

/** 生成当前词的跟读任务：新词读单词；复习词读例句（无例句降级读单词）。 */
private suspend fun buildPronTask(
    ctx: android.content.Context,
    word: StudyWord,
    index: Int,
    total: Int,
): PronTask {
    val examples = parseVikiExamples(word.exampleEn, word.exampleCn).filter { it.first.isNotBlank() }
    if (!word.isNew && examples.isNotEmpty()) {
        val (scores, lastHash) = VikiPron.sentenceHistory(ctx, word.word)
        val picked = VikiPron.pickSentence(examples.map { it.first }, scores, lastHash) ?: examples.first().first
        val cn = examples.firstOrNull { it.first.equals(picked, ignoreCase = true) }?.second.orEmpty()
        // 句级配图：抽句规则保持不变；只有抽中的句子与词库登记的 image_sentence 一句不差时
        // 才带图，否则 image 置空 → 跟读页整块隐藏配图、不占位，绝不拿单词图硬凑。
        val entry = VikiLibrary.read(ctx).entryOf(word.word)
        val bound = entry?.imageSentence.orEmpty().trim()
        val pickedImage =
            if (bound.isNotEmpty() && bound.equals(picked.trim(), ignoreCase = true)) {
                word.image.ifBlank { entry?.image.orEmpty() }
            } else {
                ""
            }
        return PronTask(
            word = word.word,
            ipa = word.ipa,
            cn = defLine(word.pos, word.cn),
            image = pickedImage,
            syllable = word.syllable,
            kind = PronKind.SENTENCE,
            sentence = picked,
            sentenceCn = cn,
            isNew = false,
            index = index,
            total = total,
        )
    }
    return PronTask(
        word = word.word,
        ipa = word.ipa,
        cn = defLine(word.pos, word.cn),
        image = word.image,
        syllable = word.syllable,
        kind = PronKind.WORD,
        isNew = word.isNew,
        index = index,
        total = total,
    )
}

/** 日志审计用的入口名：scope 入口带来源 label，主会话区分混出 / 新词 / 复习。 */
private fun studyAuditEntry(
    scopeLabel: String?,
    filter: StudyFilter,
): String =
    when {
        scopeLabel != null -> "scope:$scopeLabel"
        filter == StudyFilter.NEW_ONLY -> "new"
        filter == StudyFilter.REVIEW_ONLY -> "review"
        else -> "mixed"
    }

/** 主会话按入口区分的对象名：混合＝词 / 新词＝新词 / 复习＝复习。 */
private fun studySceneLabel(filter: StudyFilter): String =
    when (filter) {
        StudyFilter.NEW_ONLY -> "新词"
        StudyFilter.REVIEW_ONLY -> "复习"
        StudyFilter.MIXED -> "词"
    }

/** 目标清完时的大字（全对时由调用方替换为「这一组全对，漂亮！」）。 */
private fun studyDoneTitle(filter: StudyFilter): String = "今天的${studySceneLabel(filter)}都过完啦"

/** 空批次 / 继续池掏空时的顶部大字：主会话按入口说清对象，限定词集明确说这批词里没有可练的。 */
private fun studyEmptyTitle(
    scopeLabel: String?,
    filter: StudyFilter,
): String =
    if (scopeLabel != null) {
        "「$scopeLabel」里暂时没有可练的词"
    } else {
        studyDoneTitle(filter)
    }

/** 空批次 / 继续池掏空时的小胶囊。 */
private fun studyEmptyPill(
    scopeLabel: String?,
    filter: StudyFilter,
): String =
    when {
        scopeLabel != null -> "「$scopeLabel」· 这一组"
        filter == StudyFilter.NEW_ONLY -> "今天没有更多新词可以练了"
        filter == StudyFilter.REVIEW_ONLY -> "今天没有更多复习词可以练了"
        else -> "今天没有更多该复习 / 该学的词了"
    }

/** 结算数据整理失败时的保底页：不谎报任何目标达成，只给一句中性说明和「回首页」。 */
private fun studyFallbackSummary(
    usedSec: Int,
    correct: Int,
    asked: Int,
): SummaryData =
    SummaryData(
        pill = "这一组已结束",
        title = "结算信息没整理出来，先回首页吧",
        usedSec = usedSec,
        correct = correct,
        asked = asked,
        thirdValue = "+0",
        thirdLabel = "新认得",
        words = emptyList(),
        primary = "回首页",
    )

private suspend fun buildStudySummary(
    ctx: android.content.Context,
    batch: List<StudyWord>,
    wrongWords: List<String>,
    graduatedWords: List<String>,
    correct: Int,
    usedSec: Int,
    remaining: RemainingInfo,
    pool: PoolPhase,
    scopeLabel: String?,
    pronRecords: List<PronAttempt> = emptyList(),
    filter: StudyFilter = StudyFilter.MIXED,
): SummaryOutcome {
    val wrongSet = wrongWords.toSet()
    val gradSet = graduatedWords.toSet()
    val inputs =
        batch.map { w ->
            SummaryWord(
                word = w.word,
                ipa = w.ipa,
                meaning = defLine(w.pos, w.cn),
                ok = w.word !in wrongSet,
                fail = if (w.word in wrongSet) "答错" else null,
                wrongTimes = if (w.word in wrongSet) VikiWeak.wrongCount(ctx, w.word) else 0,
                graduated = w.word in gradSet,
                cardId = w.cardId,
            )
        }
    val words = VikiSummary.enrich(ctx, inputs)
    val newNames = batch.filter { it.isNew }.map { it.word.lowercase() }.toSet()
    val newKnown = words.count { it.level >= 2 && it.word.lowercase() in newNames }
    val plan = loadVikiStats(ctx)?.let { vikiGoalPlan(ctx, it) }

    fun todaySummary(): SummaryToday? =
        plan?.let {
            SummaryToday(
                done = it.done,
                total = it.total,
                newDone = it.newDone,
                newTarget = it.newTarget,
                revDone = it.revDone,
                revTarget = it.revTarget,
                left = it.remaining,
                met = it.met,
            )
        }

    val allRight = words.isNotEmpty() && words.all { it.ok }
    val prettyTitle = if (allRight) "这一组全对，漂亮！" else "这一组过完啦"
    val headerRight = if (wrongWords.isEmpty()) "全对" else "错 ${wrongWords.size} 个词"

    fun data(
        pill: String,
        title: String,
        primary: String,
        secondary: String? = null,
    ) = SummaryData(
        pill = pill,
        title = title,
        usedSec = usedSec,
        correct = words.count { it.ok },
        asked = words.size,
        thirdValue = "+$newKnown",
        thirdLabel = "新认得",
        words = words,
        headerRight = headerRight,
        today = todaySummary(),
        primary = primary,
        secondary = secondary,
        pron = PronDayStats.fromAttempts(VikiDay.learningDayKey(), pronRecords).takeIf { it.total > 0 },
    )

    // 2026-12-15 空态兜底：这一组一个词都没取到（队列掏空 / 没有可学词）。出可退出的空态页，
    // 主按钮固定「回首页」，不出现「继续下一组」；今日进度卡照常按目标账本展示。
    if (batch.isEmpty()) {
        return SummaryOutcome(
            data(
                pill = studyEmptyPill(scopeLabel, filter),
                title = studyEmptyTitle(scopeLabel, filter),
                primary = "回首页",
            ),
            primaryNav = SummaryNav.Exit,
        )
    }

    // 独立入口（错题本 / 我的词本）：不纳入分段矩阵，沿用「再来一组」
    if (scopeLabel != null) {
        return SummaryOutcome(
            data(
                pill = "「$scopeLabel」· 这一组",
                title = prettyTitle,
                primary = "再来一组",
                secondary = "回首页",
            ),
            primaryNav = SummaryNav.RepeatScope,
            secondaryNav = SummaryNav.Exit,
        )
    }

    // 入口过滤后的剩余账：只看新词 / 只看复习时，另一侧的目标与库存不算进「还差几个词」与
    // 「是否清完」，否则该复习啦做完一组会误显示「继续下一组」，点进去取词为空。
    val allowNew = filter != StudyFilter.REVIEW_ONLY
    val allowRev = filter != StudyFilter.NEW_ONLY
    val coreLeft = (if (allowRev) remaining.revCore else 0) + (if (allowNew) remaining.newCore else 0)
    val contLeft = (if (allowRev) remaining.revCont else 0) + (if (allowNew) remaining.newCont else 0)
    val coreCleared =
        (!allowRev || remaining.remRev == 0) && (!allowNew || remaining.remNew == 0)
    val contEmpty = (!allowRev || remaining.revCont == 0) && (!allowNew || remaining.newCont == 0)

    // 继续池：核心已清完，硬上限内的加分练习
    if (pool == PoolPhase.CONT) {
        if (contEmpty) {
            // D 继续池掏空
            return SummaryOutcome(
                data(
                    pill = studyEmptyPill(scopeLabel, filter),
                    title = studyEmptyTitle(scopeLabel, filter),
                    primary = "回首页",
                ),
                primaryNav = SummaryNav.Exit,
            )
        }
        // C 继续池非最后
        return SummaryOutcome(
            data(
                pill = "目标已达成 · 还可练 $contLeft 个词",
                title = prettyTitle,
                primary = "继续下一组",
                secondary = "回首页",
            ),
            primaryNav = SummaryNav.ContinueCont,
            secondaryNav = SummaryNav.Exit,
        )
    }

    // 核心池
    when {
        coreCleared -> {
            // B 核心全清、两目标达成：主出口回首页，「再练一组」放次按钮（主动进继续池，不自动续）
            if (filter == StudyFilter.REVIEW_ONLY && remaining.remNew > 0) {
                // 复习入口：只把复习目标算清，新词目标还差着，文案不能说「全部达成」
                return SummaryOutcome(
                    data(
                        pill = "今日复习目标已达成 · 新词还差 ${remaining.remNew} 个",
                        title = if (allRight) "这一组全对，漂亮！" else "今天的复习都过完啦",
                        primary = "回首页",
                        secondary = if (contEmpty) null else "再练一组",
                    ),
                    primaryNav = SummaryNav.Exit,
                    secondaryNav = if (contEmpty) null else SummaryNav.ContinueCont,
                )
            }
            if (filter == StudyFilter.NEW_ONLY && remaining.remRev > 0) {
                // 新词入口：只把新词目标算清，复习目标还差着
                return SummaryOutcome(
                    data(
                        pill = "今日新词目标已达成 · 复习还差 ${remaining.remRev} 个",
                        title = if (allRight) "这一组全对，漂亮！" else studyDoneTitle(filter),
                        primary = "回首页",
                        secondary = if (contEmpty) null else "再练一组",
                    ),
                    primaryNav = SummaryNav.Exit,
                    secondaryNav = if (contEmpty) null else SummaryNav.ContinueCont,
                )
            }
            return SummaryOutcome(
                data(
                    pill = "今天的目标全部达成啦",
                    title = if (allRight) "这一组全对，漂亮！" else studyDoneTitle(filter),
                    primary = "回首页",
                    secondary = if (contEmpty) null else "再练一组",
                ),
                primaryNav = SummaryNav.Exit,
                secondaryNav = if (contEmpty) null else SummaryNav.ContinueCont,
            )
        }
        else -> {
            // A 核心池非最后一组
            val queueLeft = coreLeft + contLeft
            return SummaryOutcome(
                data(
                    pill = "目标还差 $coreLeft 个词 · 队列还剩 $queueLeft 个词",
                    title = prettyTitle,
                    primary = "继续下一组",
                    secondary = "回首页",
                ),
                primaryNav = SummaryNav.ContinueCore,
                secondaryNav = SummaryNav.Exit,
            )
        }
    }
}

/** 释义行：词性带点就用空格接，没词性直接给中文 */
private fun defLine(
    pos: String,
    cn: String,
): String {
    val p = pos.trim()
    val z = cn.trim()
    if (z.isEmpty()) return p
    if (p.isEmpty()) return z
    return if (p.endsWith(".")) "$p $z" else "$p. $z"
}

private enum class StudyPhase { LOADING, LEARN, PREP, QUIZ, DONE }

// ------------------------------------------------------------------ 学习卡（v15 设计稿）

/**
 * 「今天还剩几分钟」＝ 今日目标时长 − 今天已学分钟。
 * 目标时长与首页两格同一口径（新词 55 秒 / 复习 30 秒，见 etaMinutesFor），
 * 不再用 15 秒/词的旧算法，否则首页说「约 15 分钟」、学习卡说「还剩 5 分钟」。
 * 复习目标为 0（不限）时按新词上限同量兜底，不把 ETA 算成无穷；
 * 复习目标为正数时用 vikiReviewCap 封顶 100，不绕过当天硬上限。
 */
private fun todayRemainingMinutes(ctx: android.content.Context): Int {
    val usedMin = (WordReport.todayUsedSec(ctx) / 60).toInt()
    val newCap = vikiGoalNew(ctx)
    val revTarget = if (vikiGoalReview(ctx) > 0) vikiReviewCap(ctx) else newCap
    val targetMin = etaMinutesFor(newCap, revTarget)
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
    onCreateWordbookAndAdd: (String, StudyWord) -> Unit = { _, _ -> },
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
        // 手机横屏是「宽但矮」（实测 914 x 411dp）：宽度过了 wide 阈值，但高度只有平板的 2/3，
        // 原来的双栏 + 大间距把学卡压到 ~150dp，卡里除了单词什么都露不出来（2026-12-12 手机横屏实测）。
        // 这里单独给「宽但矮」一套更紧的间距与字号，保证正面一屏看得全。
        val shortLand = wide && maxHeight < 560.dp
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(if (shortLand) dims.space8 else dims.space12),
        ) {
            // —— 卡片外一行：新词徽标 + 提示 + 收藏
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (word.isNew) {
                    // 设计稿这里是绿色「新词」徽标（高 38dp、圆角 10、浅绿底细边）
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .height(if (shortLand) 32.dp else 38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.greenBg)
                                .border(BorderStroke(dims.borderThin, colors.greenBorder), RoundedCornerShape(10.dp))
                                .padding(horizontal = 13.dp),
                    ) {
                        Text(
                            "新词",
                            style =
                                if (shortLand) {
                                    MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.ExtraBold)
                                } else {
                                    MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.ExtraBold)
                                },
                            color = colors.green,
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                }
                Text(
                    "先看一遍卡，再检查",
                    style = MaterialTheme.vikiType.t16,
                    color = colors.textSecondary,
                    modifier = Modifier.weight(1f),
                )
                // 附录 D.1：外层 56dp 兜点击区，内层 46dp 视觉圆不动（规范 §9.3 的星标钮尺寸）
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(if (shortLand) 46.dp else 56.dp).clickable { pickOpen = true },
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .size(if (shortLand) 40.dp else 46.dp)
                                .clip(CircleShape)
                                .background(colors.surface)
                                .border(BorderStroke(dims.borderThin, colors.outline), CircleShape),
                    ) {
                        Icon(
                            if (inBook) VikiIcons.starFilled else VikiIcons.star,
                            contentDescription = if (inBook) "已收进词本" else "收进词本",
                            tint = if (inBook) colors.primary else colors.textTertiary,
                            modifier = Modifier.size(if (shortLand) 20.dp else 22.dp),
                        )
                    }
                }
            }
            if (pickOpen) {
                WordbookPickerSheet(
                    word = word.word,
                    pos = word.pos,
                    cn = word.cn,
                    books = wordbooks,
                    onToggle = { bookId -> onToggleWordbook(bookId, word) },
                    onCreateAndAdd = { name -> onCreateWordbookAndAdd(name, word) },
                    onDismiss = { pickOpen = false },
                )
            }

            // —— 卡片：占满剩余高度，正面/反面都从顶部同一位置开始（点击显示答案不跳动）
            val cardBlock: @Composable (Modifier) -> Unit = { cardModifier ->
                BoxWithConstraints(modifier = cardModifier) {
                    val innerMinHeight = maxHeight - if (shortLand) 18.dp else 40.dp
                    VikiStudyCard(
                        modifier = Modifier.fillMaxSize(),
                        contentPaddingV = if (shortLand) 12.dp else 20.dp,
                    ) {
                        // 外层固定：内容区可滚动，底部提示钉在卡内底部（2026-12-12）
                        Column(Modifier.fillMaxSize()) {
                            // P0-1：正面/反面统一 Top 对齐：weight(1f) 已给出精确剩余高度；
// 若正面居中、翻开反面改 Top，点「显示答案」时整块内容会上下跳（2026-12-19 用户反馈）。
                            Column(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .then(if (revealed) Modifier else Modifier.heightIn(min = innerMinHeight))
                                        .verticalScroll(scroll),
                                verticalArrangement = Arrangement.Top,
                                horizontalAlignment = if (revealed) Alignment.Start else Alignment.CenterHorizontally,
                            ) {
                                if (!revealed) {
                                    // ---------------- 正面 ----------------
                                    Text(
                                        word.word,
                                        style =
                                            if (shortLand) {
                                                MaterialTheme.vikiType.t40.copy(lineHeight = 46.sp)
                                            } else {
                                                MaterialTheme.vikiType.t56.copy(lineHeight = 62.sp)
                                            },
                                        color = colors.textPrimary,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    if (ipaText.isNotBlank()) {
                                        Spacer(Modifier.height(if (shortLand) 4.dp else 8.dp))
                                        Text(
                                            ipaText,
                                            style =
                                                if (shortLand) {
                                                    MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.Normal)
                                                } else {
                                                    MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.Normal)
                                                },
                                            color = colors.textSecondary,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    if (chunks.isNotEmpty()) {
                                        Spacer(Modifier.height(if (shortLand) 6.dp else 18.dp))
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                            verticalArrangement = Arrangement.spacedBy(dims.space4),
                                            itemVerticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            chunks.forEachIndexed { idx, chunk ->
                                                VikiSyllableChip(chunk) { onSpeakChunk(chunk, idx) }
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(if (shortLand) 6.dp else 40.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        // v3.0：大喇叭改为扁平橙渐变圆，去掉下沿实色厚底/阴影
                                        val speakSize = if (shortLand) 44.dp else 53.dp
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier =
                                                Modifier
                                                    .size(if (shortLand) 48.dp else 56.dp)
                                                    .clip(CircleShape)
                                                    .clickable(onClick = onSpeak),
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier =
                                                    Modifier
                                                        .size(speakSize)
                                                        .clip(CircleShape)
                                                        .background(
                                                            Brush.verticalGradient(listOf(colors.primaryLight, colors.primary)),
                                                        ),
                                            ) {
                                                Icon(
                                                    VikiIcons.speaker,
                                                    contentDescription = "读这个词",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(if (shortLand) 22.dp else 26.dp),
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(15.dp))
                                        Text(
                                            "听一听",
                                            style =
                                                if (shortLand) {
                                                    MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.ExtraBold)
                                                } else {
                                                    MaterialTheme.vikiType.t20.copy(fontWeight = FontWeight.ExtraBold)
                                                },
                                            color = colors.primary,
                                        )
                                    }
                                    Spacer(Modifier.height(if (shortLand) 6.dp else 26.dp))
                                    Text(
                                        // 2026-12-10：提示与按钮统一动词——提示直接点名按钮「看释义」，
                                        // 不再写「翻面」（黑盒测试里孩子到处找「翻面」那个按钮）
                                        "先自己想一想意思，再点「看释义」",
                                        style = MaterialTheme.vikiType.t16,
                                        color = colors.textTertiary,
                                    )
                                } else {
                                    // ---------------- 背面 ----------------
                                    VikiWordHead(
                                        word = word.word,
                                        ipa = ipaText,
                                        chunks = chunks,
                                        onSpeak = onSpeak,
                                        onSpeakChunk = onSpeakChunk,
                                        compact = shortLand,
                                    )
                                    // 词图是「这个词」的图，独立放在单词头下，不再塞进第一条例句卡硬配句图
                                    if (bitmap != null) {
                                        Image(
                                            bitmap = bitmap!!,
                                            contentDescription = "单词配图",
                                            contentScale = ContentScale.Fit,
                                            modifier =
                                                Modifier
                                                    .padding(top = if (shortLand) 6.dp else 10.dp)
                                                    .fillMaxWidth()
                                                    .height(if (shortLand) 112.dp else 140.dp)
                                                    .clip(RoundedCornerShape(18.dp))
                                                    .background(colors.exampleBg)
                                                    .border(1.dp, colors.outline, RoundedCornerShape(18.dp)),
                                        )
                                    }
                                    Spacer(Modifier.height(if (shortLand) 6.dp else 14.dp))
                                    VikiDashedLine()
                                    Spacer(Modifier.height(if (shortLand) 8.dp else 14.dp))

                                    VikiSenseBlock(pos = word.pos, cn = word.cn)

                                    // 词形 / 常搭配 / 易混：数据在 note 第 14-16 字段，没有就整块不显示
                                    val phraseRows =
                                        listOf(
                                            "词形" to parseVikiPhrases(word.form),
                                            "常搭配" to parseVikiPhrases(word.collocation),
                                            "易混" to parseVikiPhrases(word.confusable),
                                        ).filter { it.second.isNotEmpty() }
                                    if (phraseRows.isNotEmpty()) {
                                        Spacer(Modifier.height(if (shortLand) 8.dp else 16.dp))
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            phraseRows.forEach { (label, items) ->
                                                Row(verticalAlignment = Alignment.Top) {
                                                    Text(
                                                        label,
                                                        style = MaterialTheme.vikiType.t16,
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
                                                            Row(
                                                                // 2026-12-20：喇叭 48dp 触控盒要落在 chip 内（原 24dp 框被抬到 48 后右/上溢出 chip）。
                                                                // 文字两行一列，喇叭纵向居中放右侧；右留白 13dp = 12dp 触控外扩 + 1dp 余量。
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                modifier =
                                                                    Modifier
                                                                        .clip(chipShape)
                                                                        .background(colors.yellowBg)
                                                                        // 尾部 13dp 留白放在 Row 内容里而不是 padding：48dp 触控盒要落在内容盒内
                                                                        .padding(start = 11.dp, top = 7.dp, bottom = 7.dp),
                                                            ) {
                                                                Column {
                                                                    Text(
                                                                        item.en,
                                                                        style =
                                                                            MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.Bold),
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
                                                                    if (item.cn.isNotBlank()) {
                                                                        Text(
                                                                            item.cn,
                                                                            style = MaterialTheme.vikiType.t12,
                                                                            color = colors.textSecondary,
                                                                        )
                                                                    }
                                                                }
                                                                Spacer(Modifier.width(12.dp))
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
                                                                        modifier = Modifier.size(16.dp),
                                                                    )
                                                                }
                                                                Spacer(Modifier.width(13.dp))
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // 例句：1–3 条，一句话一张浅橙卡；词图已上移到单词头下，例句卡不再挂图
                                    val examples = parseVikiExamples(word.exampleEn, word.exampleCn)
                                    if (examples.isNotEmpty()) {
                                        Spacer(Modifier.height(14.dp))
                                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                "例句",
                                                style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.ExtraBold),
                                                color = colors.textPrimary,
                                                modifier = Modifier.alignByBaseline(),
                                            )
                                            Text(
                                                " ${examples.size} 条 · 上下滑动",
                                                style = MaterialTheme.vikiType.t16,
                                                color = colors.textTertiary,
                                                modifier = Modifier.weight(1f).alignByBaseline(),
                                            )
                                            Text(
                                                "点小喇叭读整句",
                                                style = MaterialTheme.vikiType.t135,
                                                color = colors.textQuaternary,
                                                modifier = Modifier.alignByBaseline(),
                                            )
                                        }
                                        Spacer(Modifier.height(10.dp))
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            examples.forEach { example ->
                                                VikiExampleCard(
                                                    en = example.first,
                                                    cn = example.second,
                                                    word = word.word,
                                                    onSpeak = { onSpeakSentence(example.first) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            // 横屏这一行不画：右栏「这一组」卡上已经有「还剩 N 个词」，
                            // 留着会贴在卡底把最后一张例句配图压住（2026-12-14 真机 P1）
                            if (revealed && !wide) {
                                Text(
                                    "这一组还剩 $remainingInBatch 个词 · 记住了就点下面按钮",
                                    style = MaterialTheme.vikiType.t16,
                                    color = colors.textTertiary,
                                    textAlign = TextAlign.Center,
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(top = 10.dp, bottom = 2.dp),
                                )
                            }
                        }
                    }
                }
            }

            val nextButton: @Composable () -> Unit = {
                if (!revealed) {
                    VikiPrimaryButton(text = "看释义", onClick = { revealed = true })
                } else {
                    VikiPrimaryButton(text = "记住了，下一个", onClick = onNext)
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
                        Modifier.width(if (shortLand) 240.dp else 330.dp).fillMaxHeight(),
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
    val shape = RoundedCornerShape(24.dp)
    // v3.0：去掉厚纸片硬投影，改柔和环境阴影 + 1dp 淡描边
    Box(
        modifier =
            modifier
                .shadow(5.dp, shape, clip = false, ambientColor = c.shadowSoft, spotColor = c.shadowSoft)
                .clip(shape)
                .background(c.surface)
                .border(BorderStroke(1.dp, c.outline), shape)
                .padding(horizontal = contentPaddingH, vertical = contentPaddingV),
    ) {
        Column(content = content)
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
                    Text(title, style = MaterialTheme.vikiType.t135, color = colors.textTertiary)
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
                    style = MaterialTheme.vikiType.t56.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                )
                val ipaText =
                    listOfNotNull(
                        word.ipa.takeIf { it.isNotBlank() }?.let { "英 $it" },
                        word.ipaUs.takeIf { it.isNotBlank() }?.let { "美 $it" },
                    ).joinToString("  ")
                if (ipaText.isNotBlank()) {
                    Text(ipaText, style = MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.Normal), color = colors.textSecondary)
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
                            style = MaterialTheme.vikiType.t16,
                            color = colors.textSecondary,
                        )
                        chunkList.forEachIndexed { idx, chunk ->
                            Text(
                                chunk,
                                style = MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.Normal),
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
                        Text("点下面按钮看意思", style = MaterialTheme.vikiType.t135, color = colors.textTertiary)
                    }
                }
                if (revealed) {
                    Spacer(Modifier.height(dims.space12))
                    if (word.pos.isNotBlank() || word.cn.isNotBlank()) {
                        Text(
                            listOf(word.pos, word.cn).filter { it.isNotBlank() }.joinToString("  "),
                            style = MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.Normal),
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
                                        style = MaterialTheme.vikiType.t16,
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
                                                        .padding(start = 10.dp, top = 6.dp, bottom = 6.dp),
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Column {
                                                        Text(
                                                            item.en,
                                                            style =
                                                                MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.Bold),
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
                                                        if (item.cn.isNotBlank()) {
                                                            Text(
                                                                item.cn,
                                                                style = MaterialTheme.vikiType.t135,
                                                                color = colors.textSecondary,
                                                            )
                                                        }
                                                    }
                                                    Spacer(Modifier.width(12.dp))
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
                                                    Spacer(Modifier.width(13.dp))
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
                    // 例句：1–3 条（note 的两个字段里按行一一对应），容器始终可滚；每句右侧 44dp 小喇叭读整句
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
                                            style = MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.Normal),
                                            color = colors.textPrimary,
                                        )
                                        if (cn.isNotBlank()) {
                                            Text(
                                                cn,
                                                style = MaterialTheme.vikiType.t16,
                                                color = colors.textSecondary,
                                            )
                                        }
                                    }
                                    Box(
                                        Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(colors.surface)
                                            .border(BorderStroke(1.dp, colors.outline), CircleShape)
                                            .clickable { onSpeakSentence(en) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            VikiIcons.speaker,
                                            contentDescription = "朗读例句",
                                            tint = colors.primaryDark,
                                            modifier = Modifier.size(22.dp),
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
internal fun parseVikiExamples(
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
            Text("这一组", style = MaterialTheme.vikiType.t18, color = c.textPrimary, modifier = Modifier.weight(1f).alignByBaseline())
            Text("$batchIndex / $total", style = MaterialTheme.vikiType.t12, color = c.textTertiary, modifier = Modifier.alignByBaseline())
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
            Text("还剩 $remaining 个词", style = MaterialTheme.vikiType.t12, color = c.textSecondary, modifier = Modifier.weight(1f))
            Text("今天还剩 $remainingMinutes 分钟", style = MaterialTheme.vikiType.t12, color = c.textQuaternary)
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
            Icon(VikiIcons.pencil, contentDescription = null, tint = c.primaryDark, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(7.dp))
            Text("新词怎么记", style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.ExtraBold), color = c.textPrimary)
        }
        Box(Modifier.fillMaxWidth().heightIn(min = 96.dp), contentAlignment = Alignment.Center) {
            Text(
                "先自己想一想意思，再点「看释义」",
                style = MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.Normal),
                color = c.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
        // 只有一枚胶囊时贴左边会像是「掉在角落」，居中排才看得出是成组的提示
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally)) {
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
        Text(text, style = MaterialTheme.vikiType.t12, color = c.textSecondary, maxLines = 1)
    }
}
