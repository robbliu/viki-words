// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：首页 / 报告 的 Compose 宿主 Activity（本地统计，不联网）
package com.ichi2.anki.viki

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.ichi2.anki.AnkiActivity
import com.ichi2.anki.DeckPicker
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.common.storage.CollectionHelper
import com.ichi2.anki.common.storage.StorageDecision
import com.ichi2.anki.common.storage.grantedStoragePermissions
import com.ichi2.anki.report.WordReport
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.AppTheme
import com.ichi2.anki.viki.ui.QuizMode
import com.ichi2.anki.viki.ui.QuizScope
import com.ichi2.anki.viki.ui.VikiBadge
import com.ichi2.anki.viki.ui.VikiBadgesScreen
import com.ichi2.anki.viki.ui.VikiBook
import com.ichi2.anki.viki.ui.VikiBookWordsScreen
import com.ichi2.anki.viki.ui.VikiHomeScreen
import com.ichi2.anki.viki.ui.VikiLibrary
import com.ichi2.anki.viki.ui.VikiLibraryScreen
import com.ichi2.anki.viki.ui.VikiPlacementFilter
import com.ichi2.anki.viki.ui.VikiPronEngine
import com.ichi2.anki.viki.ui.VikiQuizScreen
import com.ichi2.anki.viki.ui.VikiReportScreen
import com.ichi2.anki.viki.ui.VikiStats
import com.ichi2.anki.viki.ui.VikiStudyScreen
import com.ichi2.anki.viki.ui.VikiTab
import com.ichi2.anki.viki.ui.VikiTheme
import com.ichi2.anki.viki.ui.VikiWeakScreen
import com.ichi2.anki.viki.ui.VikiWordbookDetailScreen
import com.ichi2.anki.viki.ui.VikiWordbooksScreen
import com.ichi2.anki.viki.ui.loadVikiLibraryWithProgress
import com.ichi2.anki.viki.ui.loadVikiStats
import com.ichi2.anki.viki.ui.refreshBadges
import com.ichi2.anki.viki.ui.vikiBadgeOf
import com.ichi2.anki.viki.ui.vikiGoalPlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private const val LIBRARY_STAGE_KEY = "viki_library_stage"

/**
 * 首页与报告共用一个 Activity，底部导航切换。
 *
 * 本页是应用的桌面入口（launcher）。Anki 的管理界面（DeckPicker）不再暴露：
 * 只在 设置 → 关于 → 连点版本号 5 次 的暗门里打开，外部 apkg 导入仍由 `IntentHandler` 处理。
 * 首启（未选存储位置 / 无存储权限）时会主动跳一次 DeckPicker 完成配置，之后不再打扰。
 */
class VikiHomeActivity : AnkiActivity() {
    private val tab = mutableStateOf(VikiTab.HOME)
    private val stats = mutableStateOf<VikiStats?>(null)
    private val library = mutableStateOf<VikiLibrary?>(null)
    private val librarySeries = mutableStateOf("BJ")

    /** 词书页当前学段：小学 / 初中 / 高中 / 大学（最后一次选择持久化在 prefs） */
    private val libraryStage = mutableStateOf("PRI")
    private val libraryQuery = mutableStateOf("")

    /** 学习计划：选中的册 code 集合（存在 pref 里，重启后仍在）。构造期不能读 Context，onCreate 再填 */
    private val planCodes = mutableStateOf<Set<String>>(emptySet())

    /** 学习会话：首页「开始学习/新词/复习」进入的临时页，替代原来的纯 Reviewer */
    private val studyOpen = mutableStateOf(false)
    private val studyMode = mutableStateOf(StudyMode.NORMAL)

    /** 小测是首页卡片区进入的临时页，不占底部导航的四个格 */
    private val quizOpen = mutableStateOf(false)

    /** 错题本是首页之上的临时页，也不占底部导航 */
    private val weakOpen = mutableStateOf(false)

    /** 错题本「拼一拼」带出来的词与题型：进小测后直接开考 */
    private val drillWords = mutableStateOf<List<String>>(emptyList())
    private val drillMode = mutableStateOf<QuizMode?>(null)

    /** 进小测时范围胶囊默认选中哪一段（错题本 / 我的词本带词进来时点明来源，2026-12-09 用户定） */
    private val quizStartScope = mutableStateOf<QuizScope?>(null)
    private val quizStartBookId = mutableStateOf<String?>(null)

    /** 从某册词表「小测这 N 个词」带进来的课次筛选；普通入口为 null */
    private val quizStartPlacement = mutableStateOf<VikiPlacementFilter?>(null)

    /** 错题本词数（词库页胶囊 / 报告页格子都要显示） */
    private val weakCount = mutableStateOf(0)

    /** 我的词本：一级列表页开关 + 二级某本的 id（null = 不在二级） */
    private val wordbooksOpen = mutableStateOf(false)
    private val openBookId = mutableStateOf<String?>(null)

    /** 词书详情页（某册词表 + 本册内搜索）：非 null 时盖在词库页之上 */
    private val bookWords = mutableStateOf<VikiBook?>(null)

    // ---- 回来时退回哪一页（只记一层，2026-12-14 用户反馈）----
    // 从「错题本 / 我的词本 / 某册词表」进学习或小测时，先把来源记下来：退出时回到这一个来源页，
    // 而不是一路弹回底部 tab（旧行为：进小测前把 openBookId / wordbooksOpen / weakOpen 全清掉，
    // 退出就落到词书 tab，用户想「回上一步换题型」都做不到）。
    private val backToWeak = mutableStateOf(false)
    private val backToBookId = mutableStateOf<String?>(null)
    private val backToBookWords = mutableStateOf<VikiBook?>(null)

    /**
     * 系统返回键在「学习 / 小测」页时，不再直接退出，而是把计数器 +1 交给页面去弹确认弹层
     * （2026-12-14 举一反三：以前按返回键直接 exitStudy/exitQuiz，和左上 ✕ 的「继续/退出」不一致）。
     */
    private val backQuitTick = mutableIntStateOf(0)

    /** 词书页「我的词本」当前选中的那一本（持久化在 prefs 的 last 键里） */
    private val currentBookId = mutableStateOf<String?>(null)

    /** 所有词本里出现过的词（学习卡上决定 ☆ 还是 ★） */
    private val wordbookWords = mutableStateOf<Set<String>>(emptySet())

    /** 词本列表：学习卡的收藏弹窗与小测范围选择器都要用 */
    private val wordbooks = mutableStateOf<List<Wordbook>>(emptyList())

    /** 本次学习会话的限定范围：null = 首页今日队列；非空 = 错题本 / 某本词本 */
    private val studyScope = mutableStateOf<Set<String>?>(null)
    private val studyScopeLabel = mutableStateOf<String?>(null)

    /** 成就徽章：已点亮的 id 集合（持久化在 prefs，这里只做本次会话的镜像） */
    private val unlockedBadges = mutableStateOf<Set<String>>(emptySet())

    /** 徽章墙是报告页之上的临时页 */
    private val badgesOpen = mutableStateOf(false)

    /** 刚解锁、还没跟用户说过的徽章：首页弹一次「收下」就清空 */
    private val newBadges = mutableStateOf<List<VikiBadge>>(emptyList())

    /** 首次刷新只灌数据、不弹窗（否则老用户每次启动都会被弹一遍） */
    private var badgesPrimed = false

    /** 首启配置只在本次进程里引导一遍 */
    private var setupPrompted = false

    private var touchDownX = 0f
    private var touchDownY = 0f
    private var touchDownAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        VikiAudit.init(this)
        VikiAudit.event("lifecycle", "home_create", "")
        VikiPronEngine.attach(this)
        runCatching { VikiPron.pruneLogsOnStart(this) }
        // 首启还没选存储位置 / 没有存储权限时，先把人送去 Anki 的配置流程一次：
        // 这时词库是读不出来的，直接渲染首页只会像白屏
        if (!setupPrompted && needsAnkiSetup()) {
            setupPrompted = true
            VikiAudit.external("anki_deck_picker", "first_run_setup")
            startActivity(Intent(this, DeckPicker::class.java))
        }
        planCodes.value = VikiPlan.books(this).toSet()
        currentBookId.value = VikiWordbook.lastBookId(this)
        // 记住词书页最后一次选的学段（小学/初中/高中/大学），下次进入自动带出
        libraryStage.value = sharedPrefs().getString(LIBRARY_STAGE_KEY, null)?.takeIf { it.isNotBlank() } ?: "PRI"
        applyTabFromIntent(intent)
        restoreStudyResume()
        // 暖橙底色很浅：浅色主题下必须把状态栏图标改成深色，否则时间/电量几乎看不见
        val isDark =
            when (Prefs.appTheme) {
                AppTheme.NIGHT -> true
                AppTheme.DAY -> false
                else ->
                    (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                        Configuration.UI_MODE_NIGHT_YES
            }
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !isDark
        val root =
            ComposeView(this).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    // 词书词表页进练习/小测时会暂时离开组合；用 SaveableStateHolder 把
                    // 已选的单元/课次/搜索词存住，返回词表页时原样带出。
                    val bookWordsStateHolder = rememberSaveableStateHolder()
                    VikiTheme {
                        SideEffect {
                            val page =
                                when {
                                    studyOpen.value ->
                                        "study:" +
                                            (studyScopeLabel.value?.let { "scope:$it" } ?: studyMode.value.name)
                                    weakOpen.value -> "weak"
                                    bookWords.value != null -> "book_words:${bookWords.value?.code.orEmpty()}"
                                    openBookId.value != null -> "wordbook:${openBookId.value}"
                                    wordbooksOpen.value -> "wordbooks"
                                    badgesOpen.value -> "badges"
                                    quizOpen.value -> "quiz"
                                    else ->
                                        when (tab.value) {
                                            VikiTab.REPORT -> "report"
                                            VikiTab.DECKS -> "library:${libraryStage.value}"
                                            else -> "home"
                                        }
                                }
                            VikiAudit.setPage(page)
                        }
                        if (studyOpen.value) {
                            VikiStudyScreen(
                                library = library.value,
                                // 限定范围时统一按「先清已学、再补新词」，和首页「开始学习」同一口径
                                order =
                                    if (studyScope.value != null) {
                                        BatchOrder.DUE_FIRST
                                    } else {
                                        when (studyMode.value) {
                                            StudyMode.NEW_FIRST -> BatchOrder.NEW_FIRST
                                            StudyMode.REVIEW_FIRST -> BatchOrder.QUEUE_AS_IS
                                            StudyMode.NORMAL -> BatchOrder.DUE_FIRST
                                        }
                                    },
                                // 主会话出词范围：开始学习混出 / 只看新词 / 该复习啦；限定词集路径不使用
                                filter =
                                    if (studyScope.value != null) {
                                        StudyFilter.MIXED
                                    } else {
                                        when (studyMode.value) {
                                            StudyMode.NEW_FIRST -> StudyFilter.NEW_ONLY
                                            StudyMode.REVIEW_FIRST -> StudyFilter.REVIEW_ONLY
                                            StudyMode.NORMAL -> StudyFilter.MIXED
                                        }
                                    },
                                title =
                                    studyScopeLabel.value ?: when (studyMode.value) {
                                        StudyMode.NEW_FIRST -> "先学新词"
                                        StudyMode.REVIEW_FIRST -> "先复习学过的词"
                                        StudyMode.NORMAL -> "先清目标池"
                                    },
                                onExit = ::exitStudy,
                                wordbookWords = wordbookWords.value,
                                scopeWords = studyScope.value,
                                scopeLabel = studyScopeLabel.value,
                                wordbooks = wordbooks.value,
                                onToggleWordbook = { bookId, w ->
                                    VikiWordbook.toggle(this@VikiHomeActivity, bookId, w.word, w.cn, w.pos, w.bookCode)
                                    refreshWordbook()
                                },
                                onCreateWordbookAndAdd = { name, w ->
                                    val book = VikiWordbook.create(this@VikiHomeActivity, name)
                                    VikiWordbook.toggle(this@VikiHomeActivity, book.id, w.word, w.cn, w.pos, w.bookCode)
                                    refreshWordbook()
                                },
                                backRequest = backQuitTick.intValue,
                            )
                        } else if (weakOpen.value) {
                            VikiWeakScreen(
                                onBack = { weakOpen.value = false },
                                onStartStudy = { words ->
                                    VikiAudit.click("weak_start_study", "words=${words.size}")
                                    // 和首页「开始学习」同一套逻辑，只是把范围限定在这批错题
                                    android.util.Log.w("VikiStudy", "错题本进练习 words=${words.size} $words")
                                    studyScope.value = words.map { it.lowercase() }.toSet()
                                    studyScopeLabel.value = "错题本"
                                    markOriginFromWeak()
                                    weakOpen.value = false
                                    studyOpen.value = true
                                    saveStudyResume()
                                },
                                onStartPractice = { words ->
                                    VikiAudit.click("weak_start_practice", "words=${words.size}")
                                    // 不预设题型：进选型页，池子只有这几个词；
                                    // 顶部范围胶囊默认选中来源「错题本」（2026-12-09 用户定）
                                    drillWords.value = words
                                    drillMode.value = null
                                    quizStartScope.value = QuizScope.WEAK
                                    quizStartBookId.value = null
                                    quizStartPlacement.value = null
                                    markOriginFromWeak()
                                    weakOpen.value = false
                                    quizOpen.value = true
                                },
                            )
                        } else if (bookWords.value != null) {
                            val book = bookWords.value!!
                            val stateKey = "bookWords:${book.code}"
                            bookWordsStateHolder.SaveableStateProvider(stateKey) {
                                VikiBookWordsScreen(
                                    book = book,
                                    library = library.value,
                                    onBack = {
                                        VikiAudit.click("book_words_back", "book=${book.code}")
                                        bookWordsStateHolder.removeState(stateKey)
                                        bookWords.value = null
                                    },
                                    onStartStudy = { words ->
                                        VikiAudit.click("book_words_start_study", "book=${book.code} words=${words.size}")
                                        // 和首页同一套会话，只是把范围限定成这一册
                                        studyScope.value = words.map { it.lowercase() }.toSet()
                                        studyScopeLabel.value = book.title
                                        markOriginFromBookWords(book)
                                        bookWords.value = null
                                        studyOpen.value = true
                                        saveStudyResume()
                                    },
                                    onStartQuiz = { words, placement ->
                                        VikiAudit.click("book_words_start_quiz", "book=${book.code} words=${words.size}")
                                        // 小测设置页预选「本页 N 词」：就是词表/课次当前命中的这一批词，
                                        // 不按是否学过筛（预习也能测）；继续带上当前课次筛选作为初始过滤。
                                        drillWords.value = words
                                        drillMode.value = null
                                        quizStartScope.value = QuizScope.PAGE
                                        quizStartBookId.value = null
                                        quizStartPlacement.value = placement
                                        markOriginFromBookWords(book)
                                        bookWords.value = null
                                        quizOpen.value = true
                                    },
                                )
                            }
                        } else if (openBookId.value != null) {
                            val bookId = openBookId.value!!
                            VikiWordbookDetailScreen(
                                bookId = bookId,
                                library = library.value,
                                onBack = {
                                    VikiAudit.click("wordbook_detail_back", "book=$bookId")
                                    openBookId.value = null
                                    refreshWordbook()
                                },
                                onStartStudy = { words ->
                                    VikiAudit.click("wordbook_start_study", "book=$bookId words=${words.size}")
                                    studyScope.value = words.map { it.lowercase() }.toSet()
                                    studyScopeLabel.value = wordbooks.value.firstOrNull { it.id == bookId }?.name ?: "我的词本"
                                    markOriginFromWordbook(bookId)
                                    openBookId.value = null
                                    studyOpen.value = true
                                    saveStudyResume()
                                },
                                onStartPractice = { words ->
                                    VikiAudit.click("wordbook_start_practice", "book=$bookId words=${words.size}")
                                    drillWords.value = words
                                    drillMode.value = null
                                    // 范围胶囊默认选中「我的词本」并点名这一本（2026-12-09 用户定）
                                    quizStartScope.value = QuizScope.WORDBOOK
                                    quizStartBookId.value = bookId
                                    quizStartPlacement.value = null
                                    markOriginFromWordbook(bookId)
                                    openBookId.value = null
                                    // 2026-12-09 修：wordbooksOpen 不关掉的话，下面 when 先命中
                                    // 词本列表分支，小测页根本出不来（点「选择题型再练」弹回列表）
                                    wordbooksOpen.value = false
                                    quizOpen.value = true
                                },
                            )
                        } else if (wordbooksOpen.value) {
                            VikiWordbooksScreen(
                                onBack = {
                                    VikiAudit.click("wordbooks_back")
                                    wordbooksOpen.value = false
                                    refreshWordbook()
                                },
                                onOpenBook = { id ->
                                    VikiAudit.click("open_wordbook", "book=$id")
                                    openBookId.value = id
                                },
                            )
                        } else if (badgesOpen.value) {
                            VikiBadgesScreen(
                                unlocked = unlockedBadges.value,
                                stats = stats.value,
                                onBack = {
                                    VikiAudit.click("badges_back")
                                    badgesOpen.value = false
                                },
                            )
                        } else if (quizOpen.value) {
                            VikiQuizScreen(
                                library = library.value,
                                planCodes = planCodes.value,
                                onExit = ::exitQuiz,
                                startWords = drillWords.value,
                                startMode = drillMode.value,
                                wordbooks = wordbooks.value,
                                startScope = quizStartScope.value,
                                startBookId = quizStartBookId.value,
                                startPlacement = quizStartPlacement.value,
                                backRequest = backQuitTick.intValue,
                            )
                        } else {
                            when (tab.value) {
                                VikiTab.REPORT ->
                                    VikiReportScreen(
                                        stats = stats.value,
                                        unlockedBadges = unlockedBadges.value,
                                        onOpenBadges = {
                                            VikiAudit.click("open_badges")
                                            badgesOpen.value = true
                                        },
                                        onOpenHome = {
                                            VikiAudit.click("open_home")
                                            tab.value = VikiTab.HOME
                                        },
                                        onOpenDecks = {
                                            VikiAudit.click("open_library")
                                            tab.value = VikiTab.DECKS
                                        },
                                        onOpenSettings = ::openSettings,
                                    )
                                VikiTab.DECKS ->
                                    VikiLibraryScreen(
                                        library = library.value,
                                        stageId = libraryStage.value,
                                        query = libraryQuery.value,
                                        planCodes = planCodes.value,
                                        weakCount = weakCount.value,
                                        onOpenWeak = {
                                            VikiAudit.click("open_weak")
                                            weakOpen.value = true
                                        },
                                        wordbookCount = wordbookWords.value.size,
                                        onOpenWordbook = {
                                            VikiAudit.click("open_wordbooks")
                                            wordbooksOpen.value = true
                                        },
                                        wordbooks = wordbooks.value,
                                        currentBookId = currentBookId.value,
                                        onPickWordbook = { id ->
                                            VikiWordbook.setLastBookId(this@VikiHomeActivity, id)
                                            currentBookId.value = id
                                        },
                                        onOpenWordbookDetail = { id ->
                                            VikiAudit.click("open_wordbook_detail", "book=$id")
                                            openBookId.value = id
                                        },
                                        onWordbooksChanged = ::refreshWordbook,
                                        onTab = { target ->
                                            VikiAudit.click("tab", target.name)
                                            when (target) {
                                                VikiTab.SETTINGS -> openSettings()
                                                VikiTab.DECKS -> Unit
                                                else -> tab.value = target
                                            }
                                        },
                                        onStageChange = { id ->
                                            VikiAudit.click("library_stage", id)
                                            libraryStage.value = id
                                            sharedPrefs().edit().putString(LIBRARY_STAGE_KEY, id).apply()
                                        },
                                        onQueryChange = { libraryQuery.value = it },
                                        onOpenBook = {
                                            VikiAudit.click("unimported_book_tap")
                                            // 学生端不提供导入入口，避免从词书卡片拉起系统文件选择器；
                                            // 家长统一在 设置 → 数据与备份 → 导入词书（家长密码）里导入。
                                            Toast
                                                .makeText(
                                                    this@VikiHomeActivity,
                                                    "请在 设置 → 数据与备份 → 导入词书 里导入",
                                                    Toast.LENGTH_LONG,
                                                ).show()
                                        },
                                        onOpenBookWords = { book ->
                                            VikiAudit.click("open_book_words", "book=${book.code}")
                                            bookWordsStateHolder.removeState("bookWords:${book.code}")
                                            bookWords.value = book
                                        },
                                        onTogglePlan = { book ->
                                            VikiAudit.click("toggle_plan", "book=${book.code}")
                                            VikiPlan.toggle(this@VikiHomeActivity, book.code)
                                            planCodes.value = VikiPlan.books(this@VikiHomeActivity).toSet()
                                            // 勾上/取消后会改「今天该学的新词」，必须顺手重算统计，
                                            // 否则回首页还是勾选前的旧数字（#130 起不再有学习筛牌组要重建）
                                            lifecycleScope.launch {
                                                withContext(Dispatchers.IO) {
                                                    runCatching {
                                                        VikiDeckPreset.applyIfNeeded(this@VikiHomeActivity)
                                                        VikiPlan.migrateOffStudyDecks()
                                                    }.onFailure {
                                                        android.util.Log.w("VikiPlan", "勾选计划后准备学习牌组失败", it)
                                                    }
                                                }
                                                refreshStats()
                                                refreshLibrary()
                                            }
                                        },
                                    )
                                else ->
                                    VikiHomeScreen(
                                        stats = stats.value,
                                        onStartStudy = ::startStudy,
                                        onOpenDecks = {
                                            VikiAudit.click("open_library")
                                            tab.value = VikiTab.DECKS
                                        },
                                        onOpenReport = {
                                            VikiAudit.click("open_report")
                                            tab.value = VikiTab.REPORT
                                        },
                                        onOpenSettings = ::openSettings,
                                        onOpenQuiz = {
                                            VikiAudit.click("open_quiz")
                                            clearOrigin()
                                            drillWords.value = emptyList()
                                            drillMode.value = null
                                            quizStartScope.value = null
                                            quizStartBookId.value = null
                                            quizStartPlacement.value = null
                                            quizOpen.value = true
                                        },
                                        weakCount = weakCount.value,
                                        onOpenWeak = { weakOpen.value = true },
                                        newBadges = newBadges.value,
                                        onDismissNewBadges = {
                                            VikiAudit.click("dismiss_new_badges")
                                            newBadges.value = emptyList()
                                        },
                                    )
                            }
                        }
                    }
                }
            }
        setContentView(root)
        // 系统返回键 / 侧边滑动返回：先按页面层级往回退，退到底才真的退出 App。
        // 以前没接管，任何叠层（学习页、词书详情、词本、小测、报告页）一按返回就直接回桌面。
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (handleVikiBack()) return
                    // 已经是最外层：关掉自己这个回调，交回系统默认行为（退出 App）
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            },
        )
    }

    /** 有叠层就退一层并返回 true；已在最外层返回 false。 */
    private fun handleVikiBack(): Boolean =
        when {
            studyOpen.value -> {
                backQuitTick.intValue++
                true
            }
            quizOpen.value -> {
                backQuitTick.intValue++
                true
            }
            weakOpen.value -> {
                weakOpen.value = false
                true
            }
            bookWords.value != null -> {
                bookWords.value = null
                true
            }
            openBookId.value != null -> {
                openBookId.value = null
                refreshWordbook()
                true
            }
            wordbooksOpen.value -> {
                wordbooksOpen.value = false
                refreshWordbook()
                true
            }
            badgesOpen.value -> {
                badgesOpen.value = false
                true
            }
            tab.value != VikiTab.HOME -> {
                tab.value = VikiTab.HOME
                true
            }
            else -> false
        }

    /** 学习页进度兜底：切后台被系统回收 / 桌面图标重入时，回到学习页而不是丢失进度回首页 */
    private fun saveStudyResume() {
        val prefs = sharedPrefs().edit()
        if (studyOpen.value) {
            val scope = studyScope.value
            prefs
                .putBoolean(STUDY_RESUME_OPEN, true)
                .putLong(STUDY_RESUME_AT, System.currentTimeMillis())
                .putString(STUDY_RESUME_MODE, studyMode.value.name)
                .putString(STUDY_RESUME_LABEL, studyScopeLabel.value)
                .putString(STUDY_RESUME_SCOPE, scope?.joinToString("\u0001"))
        } else {
            prefs
                .putBoolean(STUDY_RESUME_OPEN, false)
                .remove(STUDY_RESUME_AT)
                .remove(STUDY_RESUME_MODE)
                .remove(STUDY_RESUME_LABEL)
                .remove(STUDY_RESUME_SCOPE)
        }
        prefs.apply()
    }

    private fun restoreStudyResume() {
        val prefs = sharedPrefs()
        if (!prefs.getBoolean(STUDY_RESUME_OPEN, false)) return
        // 只恢复当天的学习会话，避免隔天重开还停在旧卡片
        val at = prefs.getLong(STUDY_RESUME_AT, 0L)
        if (System.currentTimeMillis() - at > 24L * 3600L * 1000L) {
            saveStudyResumeClear()
            return
        }
        val mode =
            runCatching {
                StudyMode.valueOf(prefs.getString(STUDY_RESUME_MODE, StudyMode.NORMAL.name) ?: StudyMode.NORMAL.name)
            }.getOrDefault(StudyMode.NORMAL)
        val raw = prefs.getString(STUDY_RESUME_SCOPE, null)
        studyMode.value = mode
        studyScope.value = raw?.split("\u0001")?.filter { it.isNotEmpty() }?.toSet()
        studyScopeLabel.value = prefs.getString(STUDY_RESUME_LABEL, null)
        studyOpen.value = true
    }

    private fun saveStudyResumeClear() {
        sharedPrefs()
            .edit()
            .putBoolean(STUDY_RESUME_OPEN, false)
            .remove(STUDY_RESUME_AT)
            .remove(STUDY_RESUME_MODE)
            .remove(STUDY_RESUME_LABEL)
            .remove(STUDY_RESUME_SCOPE)
            .apply()
    }

    private fun exitStudy() {
        VikiAudit.click("exit_study", "page=${VikiAudit.currentPage()}")
        studyOpen.value = false
        saveStudyResumeClear()
        studyScope.value = null
        studyScopeLabel.value = null
        restoreOrigin()
        refreshStats()
        refreshLibrary()
        refreshWeakCount()
        refreshWordbook()
    }

    private fun exitQuiz() {
        VikiAudit.click("exit_quiz", "page=${VikiAudit.currentPage()}")
        quizOpen.value = false
        drillWords.value = emptyList()
        drillMode.value = null
        quizStartScope.value = null
        quizStartBookId.value = null
        quizStartPlacement.value = null
        restoreOrigin()
        refreshStats()
        refreshLibrary()
    }

    // ---- 来源记忆（只一层）-----------------------------------------------

    /** 首页自己进来的：退出就回首页/当前 tab，不退回任何临时页 */
    private fun clearOrigin() {
        backToWeak.value = false
        backToBookId.value = null
        backToBookWords.value = null
    }

    private fun markOriginFromWeak() {
        clearOrigin()
        backToWeak.value = true
    }

    private fun markOriginFromWordbook(bookId: String) {
        clearOrigin()
        backToBookId.value = bookId
    }

    private fun markOriginFromBookWords(book: VikiBook) {
        clearOrigin()
        backToBookWords.value = book
    }

    /** 退出学习/小测时把来源页放回来：错题本 > 某册词表 > 我的词本详情，只命中一个 */
    private fun restoreOrigin() {
        val weak = backToWeak.value
        val bookId = backToBookId.value
        val book = backToBookWords.value
        clearOrigin()
        when {
            weak -> weakOpen.value = true
            book != null -> bookWords.value = book
            bookId != null -> openBookId.value = bookId
        }
    }

    override fun onResume() {
        super.onResume()
        VikiAudit.event("lifecycle", "resume", VikiAudit.currentPage())
        // 计划可能在别的页面被改过，回来同步一次
        planCodes.value = VikiPlan.books(this).toSet()
        currentBookId.value = VikiWordbook.lastBookId(this)
        // A1：进首页即先按快照/设置发一条 plan（0 也发），覆盖「打开就退出」；
        // 库存收窄值等统计就绪后由 vikiGoalPlan 再发一条纠正，同日同值幂等不重发。
        runCatching { WordReport.sendPlan(this) }
        // #81 回前台补报：退出/切后台/被杀重拉后，把当日账本与待发包一并带上
        runCatching { WordReport.flushQueue(this) }
        // 从复习页回来要刷新进度条与统计，否则会显示上一次的旧数字
        refreshStats()
        refreshLibrary()
        refreshWeakCount()
        refreshWordbook()
        // 每天第一次进 App 打一份自动快照（同一天只写一份，保留 7 天）
        lifecycleScope.launch(Dispatchers.IO) { VikiBackup.maybeDailySnapshot(this@VikiHomeActivity) }
    }

    /** 从设置页底部 tab 切回来时复用本实例，走这里改当前页；同时关掉叠在首页上的临时页。 */
    override fun onPause() {
        VikiAudit.event("lifecycle", "pause", VikiAudit.currentPage())
        super.onPause()
    }

    /** 根 View 兜底记录每一次“短按”（排除滑动/长按），保证没单独命名按钮的点击也留下痕迹。 */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = ev.x
                touchDownY = ev.y
                touchDownAt = System.currentTimeMillis()
            }
            MotionEvent.ACTION_UP -> {
                val dx = ev.x - touchDownX
                val dy = ev.y - touchDownY
                val slop = 24f * resources.displayMetrics.density
                if (System.currentTimeMillis() - touchDownAt <= 700L && dx * dx + dy * dy <= slop * slop) {
                    VikiAudit.tap(ev.x, ev.y)
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // 只有明确带「切 tab」参数（设置页底部 tab 返回 / 灵动岛入口）才关掉叠层；
        // 从桌面图标把后台任务拉回前台时 Intent 不带 EXTRA_TAB，必须保留正在学习/小测的页面与进度
        if (intent.getStringExtra(EXTRA_TAB) == null) return
        studyOpen.value = false
        quizOpen.value = false
        weakOpen.value = false
        wordbooksOpen.value = false
        openBookId.value = null
        bookWords.value = null
        badgesOpen.value = false
        saveStudyResumeClear()
        applyTabFromIntent(intent)
    }

    private fun applyTabFromIntent(intent: Intent?) {
        val want = intent?.getStringExtra(EXTRA_TAB) ?: return
        when (want) {
            "DECKS" -> tab.value = VikiTab.DECKS
            "REPORT" -> tab.value = VikiTab.REPORT
            else -> tab.value = VikiTab.HOME
        }
        // 用掉就清掉，旋转重建时不要再按旧 target 覆盖用户后来的切换
        intent.removeExtra(EXTRA_TAB)
    }

    private fun refreshStats() {
        lifecycleScope.launch {
            val loaded =
                withContext(Dispatchers.IO) {
                    // #130 根治：每次进首页顺手清一次旧学习筛牌组（幂等空操作），卡归还原册后再算统计
                    runCatching { VikiPlan.migrateOffStudyDecks() }
                    loadVikiStats(this@VikiHomeActivity)
                }
            stats.value = loaded
            // 每次统计刷新顺手结算一次徽章：新达标的并进永久集合
            if (loaded != null) {
                // A1：首页统计就绪即算今日计划并上报 plan（vikiGoalPlan 内部带收窄目标发一条）；
                // 显式调一次，不依赖 Compose 是否渲染目标卡。
                runCatching { vikiGoalPlan(this@VikiHomeActivity, loaded) }
                val before = unlockedBadges.value
                val merged = withContext(Dispatchers.IO) { refreshBadges(this@VikiHomeActivity, loaded) }
                unlockedBadges.value = merged
                // 只提示这一次刷新里新增的；会话第一次刷新只灌数据
                if (badgesPrimed) {
                    val added = merged - before
                    if (added.isNotEmpty()) {
                        newBadges.value = added.mapNotNull { vikiBadgeOf(it) }
                    }
                }
                badgesPrimed = true
            }
        }
    }

    private fun refreshWeakCount() {
        lifecycleScope.launch {
            weakCount.value = withContext(Dispatchers.IO) { VikiWeak.count() }
        }
    }

    /** 词本只存在 prefs 里，读一次就够快，直接在主线程读（一行 JSON） */
    private fun refreshWordbook() {
        val all = VikiWordbook.books(this)
        wordbooks.value = all
        wordbookWords.value = all.flatMap { b -> b.words.map { it.word.lowercase() } }.toSet()
    }

    private fun refreshLibrary() {
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) { loadVikiLibraryWithProgress(this@VikiHomeActivity) }
            library.value = loaded
        }
    }

    /** 首启判定：存储位置没定、或存储权限没给，都要先走一遍 Anki 的引导 */
    private fun needsAnkiSetup(): Boolean =
        CollectionHelper.storageDecision(sharedPrefs()) != StorageDecision.Decided ||
            !grantedStoragePermissions(this, showToast = false)

    private fun openDecks() {
        VikiAudit.external("anki_deck_picker", "open_decks")
        startActivity(Intent(this, DeckPicker::class.java))
    }

    /**
     * 首页「开始学习/新词/复习」统一入口：不再弹牌组树，
     * 直接按「学习计划」重建筛牌组（新词、复习都只取计划各册，#110 甲）然后进复习页。
     * 没有计划时把用户送到词库页去勾选教材。
     */
    private fun startStudy(mode: StudyMode) {
        VikiAudit.click("start_study", "mode=${mode.name}")
        android.util.Log.w("VikiStudy", "首页 startStudy mode=$mode 残留scope=${studyScope.value}")
        lifecycleScope.launch {
            val prepared =
                withContext(Dispatchers.IO) {
                    runCatching {
                        VikiDeckPreset.applyIfNeeded(this@VikiHomeActivity)
                        // #130 根治：清掉旧学习筛牌组残留（卡归还原册），再确认计划册至少导入了一册
                        VikiPlan.migrateOffStudyDecks()
                        VikiPlan.hasPlanBooks(this@VikiHomeActivity)
                    }.onFailure { android.util.Log.w("VikiPlan", "准备学习失败", it) }.getOrNull()
                }
            if (prepared != true) {
                // 计划为空 / 计划里的册还没导入：去词库页选教材，别把人扔进空牌组树
                tab.value = VikiTab.DECKS
                return@launch
            }
            studyMode.value = mode
            // 首页三个入口永远是今日队列：防御性清掉之前限定词集可能残留的 scope/label，
            // 否则会被 VikiStudyScreen 当成错题本 / 词本入口（走 nextBatchInWords 且标题串台）。
            studyScope.value = null
            studyScopeLabel.value = null
            clearOrigin()
            studyOpen.value = true
            saveStudyResume()
        }
    }

    private fun openSettings() {
        VikiAudit.click("open_settings")
        // 设置页是自己的 Activity（VikiSettingsActivity），不经过 Anki 的 PreferencesActivity 外壳
        startActivity(Intent(this, VikiSettingsActivity::class.java))
        // Android 13 及以下：设置页进入不播转场动画，与其它底部 tab 一致
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    override fun onDestroy() {
        VikiPronEngine.destroy()
        super.onDestroy()
    }

    private fun dateLabel(): String {
        // 学习日口径：日界 04:00，取学习日起点日期（00:00–04:00 归属前一个学习日）
        val today =
            LocalDate.ofInstant(
                Instant.ofEpochMilli(VikiDay.learningStartMs()),
                ZoneId.systemDefault(),
            )
        val weekdays = listOf("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")
        return "${today.year}年${today.monthValue}月${today.dayOfMonth}日 ${weekdays[today.dayOfWeek.value - 1]}"
    }

    companion object {
        /** 设置页底部 tab 切回本页时带的参数：HOME / DECKS / REPORT。 */
        const val EXTRA_TAB = "viki_tab"

        private const val STUDY_RESUME_OPEN = "viki_study_resume_open"
        private const val STUDY_RESUME_AT = "viki_study_resume_at"
        private const val STUDY_RESUME_MODE = "viki_study_resume_mode"
        private const val STUDY_RESUME_LABEL = "viki_study_resume_label"
        private const val STUDY_RESUME_SCOPE = "viki_study_resume_scope"
    }
}
