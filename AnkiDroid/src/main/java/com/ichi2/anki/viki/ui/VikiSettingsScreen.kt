// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：设置页（v15-settings）——分组卡 + 57dp 行 + 细线；老 preference XML 已废弃
package com.ichi2.anki.viki.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.ichi2.anki.BuildConfig
import com.ichi2.anki.R
import com.ichi2.anki.report.WordReport
import com.ichi2.anki.viki.VikiAudit
import com.ichi2.anki.viki.VikiBackup
import com.ichi2.anki.viki.VikiParentPin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val DAILY_LIMIT_KEY = "viki_daily_limit_min"
private const val PRESET_KEY = "viki_deck_preset"
private const val NEW_PER_DAY_KEY = "viki_new_per_day"
private const val BATCH_SIZE_KEY = "viki_batch_size"
private const val QUIZ_COUNT_KEY = "viki_quiz_count"
private const val OPTION_COUNT_KEY = "viki_option_count"
private const val WEAK_LIMIT_KEY = "viki_weak_limit"
private const val WEAK_BATCH_KEY = "viki_weak_batch"
private const val QUIZ_LEVEL_KEY = "viki_quiz_level"
private const val BLOCK_KEY = "viki_block_when_done"
private const val SOUND_KEY = "viki_sound_enabled"
private const val ACCENT_KEY = "viki_voice_accent"
private const val RATE_KEY = "viki_speech_rate"
private const val PIN_KEY = "viki_parent_pin"
private const val APP_THEME_KEY = "appTheme"
private const val KEEP_SCREEN_ON_KEY = "keepScreenOn"

/** 弹层按钮：label + 是否主按钮 + 点击动作 */
data class VikiPromptAction(
    val label: String,
    val primary: Boolean = false,
    val onPick: () -> Unit = {},
)

/** 站内统一样式的提示弹层内容 */
data class VikiPrompt(
    val title: String,
    val message: String,
    val actions: List<VikiPromptAction>,
)

private data class OptionRequest(
    val title: String,
    val values: Array<String>,
    val labels: Array<String>,
    val current: String,
    val onPick: (String) -> Unit,
    /** 弹层副标题：直接用设置行那句说明，弹层里不用再猜这个选项影响什么（v15-sheet-option） */
    val summary: String = "",
)

/**
 * Viki 设置页（Compose 版，替换原来的 preference XML 列表）。
 *
 * 只放 §6.1 A 组可见项 + 关于；Anki 原始设置仍隐藏。
 * 「评分方式」暂不出现：手动/自动两档必须等复习页支持自动映射后再上。
 */
@Composable
fun VikiSettingsScreen(
    onBack: () -> Unit,
    onOpenHome: () -> Unit = onBack,
    onOpenDecks: () -> Unit = onBack,
    onOpenReport: () -> Unit = onBack,
    onOpenAdmin: (() -> Unit)? = null,
    /** 家长密码独立入口：设置 / 修改 / 找回都在那一页里做 */
    onOpenParentPin: (() -> Unit)? = null,
    onImportBooks: (() -> Unit)? = null,
    onExportBackup: (() -> Unit)? = null,
    onRestoreBackup: (() -> Unit)? = null,
    onRestoreSnapshot: (() -> Unit)? = null,
    onUndoRestore: (() -> Unit)? = null,
    /** 恢复预览 / 覆盖确认 / 撤销 / 导入来源：统一走站内弹层样式（原来是系统 AlertDialog，风格不搭） */
    prompt: VikiPrompt? = null,
    onPromptDismiss: () -> Unit = {},
) {
    VikiTheme {
        val ctx = LocalContext.current
        val prefs = remember { PreferenceManager.getDefaultSharedPreferences(ctx) }
        remember { migrateLegacyDailyLimit(ctx, prefs) }
        var revision by remember { mutableIntStateOf(0) }
        var optionRequest by remember { mutableStateOf<OptionRequest?>(null) }
        var pinState by remember { mutableStateOf<PinRequest?>(null) }
        val colors = MaterialTheme.vikiColors
        val dims = MaterialTheme.vikiDimens

        fun putString(
            key: String,
            value: String,
        ) {
            prefs.edit().putString(key, value).apply()
            revision++
        }

        fun putBoolean(
            key: String,
            value: Boolean,
        ) {
            prefs.edit().putBoolean(key, value).apply()
            revision++
        }

        fun withParentPin(action: () -> Unit) {
            VikiAudit.click("parent_pin_required")
            pinState = PinRequest(action)
        }

        fun openOptions(
            title: String,
            valuesRes: Int,
            labelsRes: Int,
            key: String,
            fallback: String,
            gated: Boolean,
            summary: String = "",
        ) {
            val values = ctx.resources.getStringArray(valuesRes)
            val labels = ctx.resources.getStringArray(labelsRes)
            val current = prefs.getString(key, fallback) ?: fallback
            optionRequest =
                OptionRequest(title, values, labels, current, { picked ->
                    if (gated) {
                        withParentPin { putString(key, picked) }
                    } else {
                        putString(key, picked)
                    }
                }, summary)
        }

        fun openOptionsRaw(
            title: String,
            values: List<String>,
            labels: List<String>,
            current: String,
            summary: String = "",
            onPick: (String) -> Unit,
        ) {
            optionRequest = OptionRequest(title, values.toTypedArray(), labels.toTypedArray(), current, onPick, summary)
        }

        val streak = remember(revision) { WordReport.unknownStreak(ctx) }
        val pendingReports = remember(revision) { WordReport.pendingCount(ctx) }
        // 快照/恢复前快照的显示值：只在进页面时读一次，恢复动作后重新进页面即可刷新
        val snapshotText = remember { VikiBackup.snapshotLabel(ctx) }
        val hasPreRestore = remember { VikiBackup.hasPreRestore(ctx) }
        var versionTaps by remember { mutableStateOf(0) }

        // 「这台设备」卡片要显示的实时数字：词库本数/词数、今日目标进度
        var bookInfo by remember { mutableStateOf<Pair<Int, Int>?>(null) }
        var goalDone by remember { mutableStateOf<Pair<Int, Int>?>(null) }
        LaunchedEffect(revision) {
            val lib = withContext(Dispatchers.IO) { runCatching { loadVikiLibraryWithProgress(ctx) }.getOrNull() }
            // 设置页「词库规模」展示去重后的唯一词数（跨书重复只算一个，大小写不敏感，与记录页 3957 口径一致）
            bookInfo =
                lib?.let { l ->
                    l.books.size to
                        l.words
                            .map { it.word.trim().lowercase() }
                            .distinct()
                            .count()
                }
            val stats = withContext(Dispatchers.IO) { runCatching { loadVikiStats(ctx) }.getOrNull() }
            val plan = vikiGoalPlan(ctx, stats)
            goalDone = plan?.let { it.done to it.total }
        }

        // 设置也是底部四个 tab 之一：窄屏底部 tab、宽屏左侧 rail，切换方式和首页/词书/报告一致
        VikiAdaptiveScaffold(
            selected = VikiTab.SETTINGS,
            onTab = { tab ->
                when (tab) {
                    VikiTab.HOME -> onOpenHome()
                    VikiTab.DECKS -> onOpenDecks()
                    VikiTab.REPORT -> onOpenReport()
                    VikiTab.SETTINGS -> Unit
                }
            },
        ) { padding, wide ->
            // ---- 设置项数据：窄屏带一行说明，宽屏按 t15 平板稿只留「标题 + 橙色当前值 + ›」
            val amountRows =
                listOf(
                    // 顺序对齐 v15-settings「学习量」：先节奏，再今天的量
                    RowSpec(
                        title = "复习节奏",
                        summary = ctx.getString(R.string.viki_deck_preset_summary),
                        value = presetShortLabel(prefs.getString(PRESET_KEY, "standard") ?: "standard"),
                    ) {
                        openOptions(
                            "复习节奏",
                            R.array.viki_preset_values,
                            R.array.viki_preset_entries,
                            PRESET_KEY,
                            "standard",
                            gated = true,
                            summary = ctx.getString(R.string.viki_deck_preset_summary),
                        )
                    },
                    RowSpec(
                        title = "每天学几个新词",
                        summary = "每天先学这么多；学完可继续加量，当天最多 20 个新词",
                        value = "${vikiGoalNew(ctx)} 个词",
                    ) {
                        withParentPin {
                            openOptionsRaw(
                                "每天学几个新词",
                                listOf("3", "5", "7", "10", "14", "20"),
                                listOf("3 个词", "5 个词", "7 个词", "10 个词", "14 个词", "20 个词"),
                                vikiGoalNew(ctx).toString(),
                                summary = "每天先学这么多；学完可继续加量，当天最多 20 个新词",
                            ) { picked ->
                                val n = picked.toIntOrNull() ?: VIKI_GOAL_NEW_DEFAULT
                                setVikiGoalNew(ctx, n)
                                // A3：目标被改即重发一条 plan（库存收窄由下次首页刷新纠正）
                                runCatching { WordReport.sendPlan(ctx, goalNew = n) }
                                // 同步 Anki 的每日新词上限，否则目标 7 个、队列却给 20 个
                                prefs.edit().putString(NEW_PER_DAY_KEY, n.toString()).apply()
                                revision++
                            }
                        }
                    },
                    RowSpec(
                        title = "每天复习目标（至少）",
                        summary = "做到这么多算达标；达标后可以额外多复习，超出部分不算达标；当天最多复习 100 个",
                        value = if (vikiGoalReview(ctx) <= 0) "不限" else "${vikiGoalReview(ctx)} 个词",
                    ) {
                        withParentPin {
                            openOptionsRaw(
                                "每天复习目标（至少）",
                                listOf("10", "20", "30", "40", "0"),
                                listOf("10 个词", "20 个词", "30 个词", "40 个词", "不限（当天最多 100）"),
                                vikiGoalReview(ctx).toString(),
                                summary = "做到这么多算达标；达标后可以额外多复习，超出部分不算达标；当天最多复习 100 个",
                            ) { picked ->
                                val r = picked.toIntOrNull() ?: VIKI_GOAL_REVIEW_DEFAULT
                                setVikiGoalReview(ctx, r)
                                // A3：目标被改即重发一条 plan（库存收窄由下次首页刷新纠正）
                                runCatching { WordReport.sendPlan(ctx, goalReview = r) }
                                revision++
                            }
                        }
                    },
                    RowSpec(
                        title = ctx.getString(R.string.viki_batch_size_title),
                        summary = ctx.getString(R.string.viki_batch_size_summary),
                        value =
                            labelFor(
                                ctx,
                                R.array.viki_batch_size_values,
                                R.array.viki_batch_size_entries,
                                prefs.getString(BATCH_SIZE_KEY, "7") ?: "7",
                            ),
                    ) {
                        openOptions(
                            ctx.getString(R.string.viki_batch_size_title),
                            R.array.viki_batch_size_values,
                            R.array.viki_batch_size_entries,
                            BATCH_SIZE_KEY,
                            "7",
                            gated = true,
                            summary = ctx.getString(R.string.viki_batch_size_summary),
                        )
                    },
                    RowSpec(
                        title = "一组里给新词留几个位置",
                        summary = "复习再多也至少留这么多给新词，防止复习堆成山、新词一个不学（0 = 不保底）",
                        value = "${vikiMixNewQuota(ctx)} 个词",
                    ) {
                        withParentPin {
                            openOptionsRaw(
                                "一组里给新词留几个位置",
                                listOf("0", "1", "2", "3"),
                                listOf("0 个词", "1 个词", "2 个词（默认）", "3 个词"),
                                vikiMixNewQuota(ctx).toString(),
                                summary = "复习再多也至少留这么多给新词，防止复习堆成山、新词一个不学（0 = 不保底）",
                            ) { picked ->
                                val q = picked.toIntOrNull() ?: VIKI_MIX_NEW_QUOTA_DEFAULT
                                setVikiMixNewQuota(ctx, q)
                                revision++
                            }
                        }
                    },
                )

            val quizRows =
                listOf(
                    RowSpec(
                        title = ctx.getString(R.string.viki_quiz_count_title),
                        summary = ctx.getString(R.string.viki_quiz_count_summary),
                        value =
                            labelFor(
                                ctx,
                                R.array.viki_quiz_count_values,
                                R.array.viki_quiz_count_entries,
                                prefs.getString(QUIZ_COUNT_KEY, "10") ?: "10",
                            ),
                    ) {
                        openOptions(
                            ctx.getString(R.string.viki_quiz_count_title),
                            R.array.viki_quiz_count_values,
                            R.array.viki_quiz_count_entries,
                            QUIZ_COUNT_KEY,
                            "10",
                            gated = false,
                            summary = ctx.getString(R.string.viki_quiz_count_summary),
                        )
                    },
                    RowSpec(
                        title = ctx.getString(R.string.viki_option_count_title),
                        summary = ctx.getString(R.string.viki_option_count_summary),
                        value =
                            labelFor(
                                ctx,
                                R.array.viki_option_count_values,
                                R.array.viki_option_count_entries,
                                prefs.getString(OPTION_COUNT_KEY, "4") ?: "4",
                            ),
                    ) {
                        openOptions(
                            ctx.getString(R.string.viki_option_count_title),
                            R.array.viki_option_count_values,
                            R.array.viki_option_count_entries,
                            OPTION_COUNT_KEY,
                            "4",
                            gated = false,
                            summary = ctx.getString(R.string.viki_option_count_summary),
                        )
                    },
                    // 答题行为两项从「学习量」挪到「题型与难度」：和题量 / 选项数 / 难度是同一类事
                    RowSpec(
                        title = "拼写答错后补答几次",
                        summary = "只对「开始学习」「该复习啦」的复习词拼写/听写生效；补对不降档、不算掌握",
                        value = if (vikiAnswerRetry(ctx) <= 0) "不补" else "补 ${vikiAnswerRetry(ctx)} 次",
                    ) {
                        withParentPin {
                            openOptionsRaw(
                                "拼写答错后补答几次",
                                listOf("0", "1", "2", "3"),
                                listOf("不补", "补 1 次", "补 2 次", "补 3 次"),
                                vikiAnswerRetry(ctx).toString(),
                                summary = "只对「开始学习」「该复习啦」的复习词拼写/听写生效；看卡后同题补拼，提示逐次变多，补对不降档、也不算「写得出」。小测、错题本、我的词本不补答",
                            ) { picked ->
                                setVikiAnswerRetry(ctx, picked.toIntOrNull() ?: VIKI_ANSWER_RETRY_DEFAULT)
                                revision++
                            }
                        }
                    },
                    RowSpec(
                        title = ctx.getString(R.string.viki_weak_limit_title),
                        summary = ctx.getString(R.string.viki_weak_limit_summary),
                        value =
                            labelFor(
                                ctx,
                                R.array.viki_weak_limit_values,
                                R.array.viki_weak_limit_entries,
                                prefs.getString(WEAK_LIMIT_KEY, "2") ?: "2",
                            ),
                    ) {
                        openOptions(
                            ctx.getString(R.string.viki_weak_limit_title),
                            R.array.viki_weak_limit_values,
                            R.array.viki_weak_limit_entries,
                            WEAK_LIMIT_KEY,
                            "2",
                            gated = true,
                            summary = ctx.getString(R.string.viki_weak_limit_summary),
                        )
                    },
                    RowSpec(
                        title = ctx.getString(R.string.viki_weak_batch_title),
                        summary = ctx.getString(R.string.viki_weak_batch_summary),
                        value =
                            labelFor(
                                ctx,
                                R.array.viki_weak_batch_values,
                                R.array.viki_weak_batch_entries,
                                prefs.getString(WEAK_BATCH_KEY, "10") ?: "10",
                            ),
                    ) {
                        openOptions(
                            ctx.getString(R.string.viki_weak_batch_title),
                            R.array.viki_weak_batch_values,
                            R.array.viki_weak_batch_entries,
                            WEAK_BATCH_KEY,
                            "10",
                            gated = false,
                            summary = ctx.getString(R.string.viki_weak_batch_summary),
                        )
                    },
                    RowSpec(
                        title = ctx.getString(R.string.viki_quiz_level_title),
                        // 值只放短档名，题型差别写进说明行，避免「长值折成两行 + 说明被截断成省略号」
                        summary = ctx.getString(R.string.viki_quiz_level_summary),
                        value =
                            when (prefs.getString(QUIZ_LEVEL_KEY, "standard")) {
                                "easy" -> "入门"
                                "hard" -> "挑战"
                                else -> "标准"
                            },
                    ) {
                        openOptions(
                            ctx.getString(R.string.viki_quiz_level_title),
                            R.array.viki_quiz_level_values,
                            R.array.viki_quiz_level_entries,
                            QUIZ_LEVEL_KEY,
                            "standard",
                            gated = true,
                            summary = ctx.getString(R.string.viki_quiz_level_summary),
                        )
                    },
                )

            val rateText = "×" + (prefs.getString(RATE_KEY, "1.0") ?: "1.0")
            val voiceRows =
                listOf(
                    // 屏幕常亮：按用户要求放到「声音与显示」组第一个（仍保留家长密码）
                    RowSpec(
                        title = ctx.getString(R.string.viki_keep_screen_on_title),
                        summary = ctx.getString(R.string.viki_keep_screen_on_summary),
                        switchChecked = prefs.getBoolean(KEEP_SCREEN_ON_KEY, true),
                        onToggle = { target -> withParentPin { putBoolean(KEEP_SCREEN_ON_KEY, target) } },
                    ),
                    RowSpec(
                        title = ctx.getString(R.string.viki_sound_enabled_title),
                        summary = ctx.getString(R.string.viki_sound_enabled_summary),
                        switchChecked = prefs.getBoolean(SOUND_KEY, true),
                        onToggle = { target -> putBoolean(SOUND_KEY, target) },
                    ),
                    RowSpec(
                        title = ctx.getString(R.string.viki_voice_accent_title),
                        summary = ctx.getString(R.string.viki_voice_accent_summary),
                        value =
                            labelFor(
                                ctx,
                                R.array.viki_voice_accent_values,
                                R.array.viki_voice_accent_entries,
                                prefs.getString(ACCENT_KEY, "us") ?: "us",
                            ),
                    ) {
                        openOptions(
                            ctx.getString(R.string.viki_voice_accent_title),
                            R.array.viki_voice_accent_values,
                            R.array.viki_voice_accent_entries,
                            ACCENT_KEY,
                            "us",
                            gated = false,
                            summary = ctx.getString(R.string.viki_voice_accent_summary),
                        )
                    },
                    RowSpec(
                        title = ctx.getString(R.string.viki_speech_rate_title),
                        summary = ctx.getString(R.string.viki_speech_rate_summary),
                        value = rateText,
                    ) {
                        openOptions(
                            ctx.getString(R.string.viki_speech_rate_title),
                            R.array.viki_speech_rate_values,
                            R.array.viki_speech_rate_entries,
                            RATE_KEY,
                            "1.0",
                            gated = false,
                            summary = ctx.getString(R.string.viki_speech_rate_summary),
                        )
                    },
                    RowSpec(
                        title = ctx.getString(R.string.viki_dark_mode_title),
                        summary = "跟随系统 / 浅色 / 深色；只切明暗，暖橙主色不变",
                        value = themeLabel(ctx, prefs.getString(APP_THEME_KEY, "0") ?: "0"),
                    ) { optionRequest = themeRequest(ctx) },
                )

            // 「数据与备份」：导出的只是 A 学习状态 + B 设置与计划 + B2 我的词本，不含词库本体
            // 导入词书也归在这里，放第一行，并加家长密码
            val backupRows =
                buildList {
                    // SAF：shell 推进来的 content:// 才拿得到读权限
                    add(
                        RowSpec(
                            title = "导入词书",
                            summary = "选 .apkg 导入，可多选，导完自动刷新",
                            value = "选文件",
                        ) { withParentPin { onImportBooks?.invoke() } },
                    )
                    add(
                        RowSpec(
                            title = "备份到本机",
                            summary = "只含学习进度、设置和我的词本",
                            value = "导出",
                        ) { withParentPin { onExportBackup?.invoke() } },
                    )
                    add(
                        RowSpec(
                            title = "从备份恢复",
                            summary = "选 .viki 文件，先看差异再合并",
                            value = "选文件",
                        ) { withParentPin { onRestoreBackup?.invoke() } },
                    )
                    add(
                        RowSpec(
                            title = "自动快照",
                            summary = "每天 1 份，留最近 7 天；含学习进度、设置和我的词本",
                            value = snapshotText,
                        ) { withParentPin { onRestoreSnapshot?.invoke() } },
                    )
                    if (hasPreRestore) {
                        add(
                            RowSpec(
                                title = "撤销上次恢复",
                                summary = "恢复成恢复前的学习状态和设置",
                                value = "撤销",
                            ) { withParentPin { onUndoRestore?.invoke() } },
                        )
                    }
                }

            // 「关于」只看不改：词库规模/版本按当前状态实时算，版本号连点 5 次后需家长密码，才能进 Anki 管理界面暗门
            // 原来的「发音：美音 · ×1.0」只读行已删（2026-12-05）：「声音与显示」组里的发音口音 / 播放速度才是入口，
            // 这行只是拆项前留下的镜像，点了没反应，设计稿 v15 也没有它。
            // 组名宽窄屏统一叫「关于」（原窄屏「关于」+ 宽屏「这台设备」两个名字，2026-12-05 合并）
            val deviceRows =
                listOf(
                    RowSpec(
                        title = "词库规模",
                        value = bookInfo?.let { "${it.first} 本 · ${it.second} 个词" } ?: "读取中…",
                        clickable = false,
                    ),
                    RowSpec(
                        title = "版本",
                        value = BuildConfig.VERSION_NAME,
                        clickable = true,
                        // 版本号只留「连点 5 次 + 家长密码」暗门，不给 ›：「词库规模」「版本」都不是能跳的页
                        chevron = false,
                    ) {
                        versionTaps++
                        if (versionTaps >= 5) {
                            versionTaps = 0
                            withParentPin { onOpenAdmin?.invoke() }
                        }
                    },
                )

            // 家长密码：单独一组一行，点进去设置 / 修改 / 找回（2026-12-09 用户要求独立入口）
            val pinRows =
                listOf(
                    RowSpec(
                        title = "家长密码",
                        summary = "改「学习量」整组 + 拼写补答/跨天次数/题型难度要密码；忘记可答密保重设",
                        value = if (VikiParentPin.hasPin(ctx)) "${VikiParentPin.length(ctx)} 位 · 已设置" else "未设置",
                    ) {
                        onOpenParentPin?.invoke()
                    },
                )

            val deviceFoot =
                goalDone?.let { "今日已学 ${it.first} / ${it.second} 个词" } ?: "正在统计今天的学习进度…"

            if (wide) {
                // t15-settings：左 rail 之外是 3 列卡片网格，两排：学习量 / 题型与难度 / 声音与显示，
                // 数据与备份 / 关于 / 家长（组名与窄屏完全一致，2026-12-05 统一；导入词书已并入数据与备份）
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 28.dp),
                ) {
                    Spacer(Modifier.height(8.dp))
                    Text("设置", style = MaterialTheme.vikiType.t40, color = colors.textPrimary)
                    Text(
                        "改完立刻生效，学习记录不会丢",
                        style = MaterialTheme.vikiType.t135,
                        color = colors.textSecondary,
                    )
                    if (streak >= 3) {
                        Spacer(Modifier.height(14.dp))
                        SyncIssueCard(pendingReports = pendingReports, streak = streak, onRetry = {
                            WordReport.retryNow(ctx)
                            revision++
                        })
                    }
                    Spacer(Modifier.height(20.dp))
                    // 手机横屏（914 x 411dp）三列会把每列压到 ~270dp：行标题「每天学几个新词」被截成
                    // 「每天学几个新」，值又占掉一半宽度（2026-12-12 手机横屏实测）。矮屏横屏退成两列。
                    val shortLand = LocalConfiguration.current.screenHeightDp < 520
                    if (shortLand) {
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                WideSettingsCard("学习量", amountRows)
                                WideSettingsCard(
                                    "数据与备份",
                                    backupRows,
                                    footnote = "包只带学习进度、设置和我的词本；换机后重新导入同版词书即可",
                                )
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                WideSettingsCard("题型与难度", quizRows)
                                WideSettingsCard("声音与显示", voiceRows)
                                WideSettingsCard("关于", deviceRows, footnote = deviceFoot)
                                WideSettingsCard(
                                    "家长",
                                    pinRows,
                                    footnote = "「学习量」整组、拼写补答次数、跨天写对次数、题型难度需要家长密码；其它项可直接改，想改回去选默认值即可。",
                                )
                            }
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                WideSettingsCard("学习量", amountRows)
                                WideSettingsCard(
                                    "数据与备份",
                                    backupRows,
                                    footnote = "包只带学习进度、设置和我的词本；换机后重新导入同版词书即可",
                                )
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                WideSettingsCard("题型与难度", quizRows)
                                WideSettingsCard("关于", deviceRows, footnote = deviceFoot)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                WideSettingsCard("声音与显示", voiceRows)
                                WideSettingsCard(
                                    "家长",
                                    pinRows,
                                    footnote = "「学习量」整组、拼写补答次数、跨天写对次数、题型难度需要家长密码；其它项可直接改，想改回去选默认值即可。",
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    SettingsFooter(color = colors.textTertiary, modifier = Modifier)
                    Spacer(Modifier.height(20.dp))
                }
            } else {
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = dims.screenEdge),
                    verticalArrangement = Arrangement.spacedBy(dims.cardGap),
                ) {
                    Spacer(Modifier.height(8.dp))
                    Text("设置", style = MaterialTheme.vikiType.t40, color = colors.textPrimary)
                    Text(
                        "改完立刻生效，学习记录不会丢",
                        style = MaterialTheme.vikiType.t135,
                        color = colors.textSecondary,
                    )

                    if (streak >= 3) {
                        SyncIssueCard(pendingReports = pendingReports, streak = streak, onRetry = {
                            WordReport.retryNow(ctx)
                            revision++
                        })
                    }

                    SettingsGroupSpec(ctx.getString(R.string.viki_cat_amount), amountRows)
                    SettingsGroupSpec(ctx.getString(R.string.viki_cat_quiz), quizRows)
                    SettingsGroupSpec(ctx.getString(R.string.viki_cat_voice), voiceRows)
                    SettingsGroupSpec("数据与备份", backupRows)
                    SettingsGroupSpec("家长", pinRows)
                    SettingsGroupSpec(ctx.getString(R.string.viki_cat_about), deviceRows)

                    SettingsFooter(color = colors.textTertiary, modifier = Modifier.padding(top = 2.dp, bottom = 16.dp))
                }
            }
        }

        // 备份预览、覆盖确认、撤销、导入来源：和站内其他弹层同一套（VikiDialogCard + 胶囊按钮）
        prompt?.let { p ->
            VikiDialogCard(onDismissRequest = onPromptDismiss, alignStart = true) {
                Text(
                    p.title,
                    style = MaterialTheme.vikiType.t20.copy(fontWeight = FontWeight.ExtraBold),
                    color = colors.textPrimary,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    p.message,
                    style = MaterialTheme.vikiType.t135.copy(lineHeight = 22.sp),
                    color = colors.textSecondary,
                )
                Spacer(Modifier.height(18.dp))
                p.actions.forEach { action ->
                    VikiDialogButton(
                        text = action.label,
                        primary = action.primary,
                        onClick = {
                            onPromptDismiss()
                            action.onPick()
                        },
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }
        }

        optionRequest?.let { req ->
            OptionDialog(
                request = req,
                onDismiss = { optionRequest = null },
                onPicked = { picked ->
                    optionRequest = null
                    if (picked != req.current) req.onPick(picked)
                },
            )
        }

        pinState?.let { req ->
            // 还没设过密码：不在这弹「设置」，直接带去独立入口，那边能同时选位数和密保问题
            if (!VikiParentPin.hasPin(ctx)) {
                pinState = null
                onOpenParentPin?.invoke()
            } else {
                ParentPinDialog(
                    length = VikiParentPin.length(ctx),
                    onDismiss = {
                        VikiAudit.click("parent_pin_cancel")
                        pinState = null
                    },
                    onConfirm = { entered ->
                        if (VikiParentPin.check(ctx, entered)) {
                            VikiAudit.click("parent_pin_ok")
                            pinState = null
                            req.action()
                            true
                        } else {
                            VikiAudit.click("parent_pin_wrong")
                            false
                        }
                    },
                )
            }
        }
    }
}

/** 分组：小标题 14/800 + 一整张卡，卡内行之间 1.2dp 细线。 */
@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = MaterialTheme.vikiColors
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Text(
            title,
            style = MaterialTheme.vikiType.t135.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 0.4.sp),
            color = Color(0xFFA08573),
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        VikiCard(contentPaddingH = 17.dp, contentPaddingV = 2.dp) { content() }
    }
}

/**
 * 设置行：左标题 15.5/700（+ 说明 12 灰一行）+ 右值 13.5 灰 + ›。
 * 最小高 57，行间细线由 [last] 控制。
 */
@Composable
private fun SettingRow(
    title: String,
    summary: String,
    value: String?,
    last: Boolean = false,
    showChevron: Boolean = true,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.vikiColors
    // 值太长（> 10 字）就别挤在右边，挪到标题下面一行，否则标题会被压成竖排一列字
    val longValue = value != null && value.length > 10
    Column(
        Modifier
            .fillMaxWidth()
            .clickable {
                VikiAudit.click("setting:${title.take(40)}")
                onClick()
            },
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 57.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.Bold), color = c.textPrimary)
                if (summary.isNotEmpty()) {
                    // 2026-12-09 批 3（P1-8）：说明允许折两行，不再单行截成「到期更多可以继续学，超额…」
                    Text(
                        summary,
                        style = MaterialTheme.vikiType.t12,
                        color = c.textTertiary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (longValue) {
                    Text(
                        value.orEmpty(),
                        style = MaterialTheme.vikiType.t135,
                        color = c.textTertiary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (value != null && !longValue) {
                Text(
                    value,
                    style = MaterialTheme.vikiType.t135,
                    color = c.textTertiary,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            // 只读行 / 不跳转的行不要 ›，否则会给人「点了会进下一页」的错觉（2026-12-07）
            if (showChevron) {
                Icon(
                    VikiIcons.chevron,
                    contentDescription = null,
                    tint = Color(0xFFC9B4A2),
                    modifier = Modifier.padding(start = 4.dp).size(20.dp),
                )
            }
        }
        if (!last) VikiHairLine()
    }
}

/** 开关行：同 [SettingRow]，右侧换原生 Switch（已按主色配好）。 */
@Composable
private fun SwitchSettingRow(
    title: String,
    summary: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    last: Boolean = false,
) {
    val c = MaterialTheme.vikiColors
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 57.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.Bold), color = c.textPrimary)
                if (summary.isNotEmpty()) {
                    // 2026-12-09 批 3（P1-8）：说明允许折两行，不再单行截成「到期更多可以继续学，超额…」
                    Text(
                        summary,
                        style = MaterialTheme.vikiType.t12,
                        color = c.textTertiary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = checked,
                onCheckedChange = {
                    VikiAudit.click("switch:${title.take(40)}", "to=$it")
                    onCheckedChange(it)
                },
                colors =
                    SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = c.primary,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = c.neutralMid,
                        uncheckedBorderColor = Color.Transparent,
                    ),
            )
        }
        if (!last) VikiHairLine()
    }
}

/** 一行设置的纯数据描述：窄屏按 [SettingsGroupSpec] 渲染，宽屏按 [WideSettingsCard] 渲染同一份数据。 */
private data class RowSpec(
    val title: String,
    val summary: String = "",
    val value: String? = null,
    /** 非空表示这是一行开关（窄屏用 Switch，宽屏用「开/关」文字） */
    val switchChecked: Boolean? = null,
    /** false = 只读行：宽屏不出 ›，值用正文色 */
    val clickable: Boolean = true,
    /** 可点但不跳页的行（如版本号暗门）也关掉 › */
    val chevron: Boolean = true,
    val onToggle: ((Boolean) -> Unit)? = null,
    /** 必须放在最后一个参数：调用处一律用尾随 lambda 传点击，放反了会静默绑到 onToggle 上 */
    val onClick: () -> Unit = {},
)

/** 窄屏分组：和改造前完全一样的卡 + 行样式，只是行数据来自 [RowSpec]。 */
@Composable
private fun SettingsGroupSpec(
    title: String,
    rows: List<RowSpec>,
) {
    SettingsGroup(title) {
        rows.forEachIndexed { index, row ->
            val last = index == rows.lastIndex
            val checked = row.switchChecked
            if (checked != null) {
                SwitchSettingRow(row.title, row.summary, checked, { row.onToggle?.invoke(it) }, last)
            } else {
                SettingRow(row.title, row.summary, row.value, last, row.clickable && row.chevron, row.onClick)
            }
        }
    }
}

/**
 * 宽屏卡片（t15-settings）：标题在卡内、行是紧凑单行（标题 + 橙色当前值 + ›），行间细线。
 */
@Composable
private fun WideSettingsCard(
    title: String,
    rows: List<RowSpec>,
    footnote: String? = null,
) {
    val c = MaterialTheme.vikiColors
    VikiCard(modifier = Modifier.fillMaxWidth(), contentPaddingH = 22.dp, contentPaddingV = 18.dp) {
        Text(
            title,
            style = MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.ExtraBold),
            color = c.textPrimary,
        )
        Spacer(Modifier.height(4.dp))
        rows.forEachIndexed { index, row -> WideSettingRow(row, last = index == rows.lastIndex) }
        if (footnote != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                footnote,
                style = MaterialTheme.vikiType.t12,
                color = c.textTertiary,
            )
        }
    }
}

/** 宽屏紧凑行：48dp 高、标题 15.5/700、值 14/700 主色、› 20dp。 */
@Composable
private fun WideSettingRow(
    row: RowSpec,
    last: Boolean,
) {
    val c = MaterialTheme.vikiColors
    val checked = row.switchChecked
    val valueText = row.value ?: checked?.let { if (it) "开" else "关" }
    val tap: (() -> Unit)? =
        if (!row.clickable) {
            null
        } else {
            {
                VikiAudit.click("setting:${row.title.take(40)}", if (checked != null) "toggle" else "open")
                if (checked != null) row.onToggle?.invoke(!checked) else row.onClick()
            }
        }
    Column(Modifier.fillMaxWidth().then(if (tap != null) Modifier.clickable(onClick = tap) else Modifier)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.title,
                style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.Bold),
                color = c.textPrimary,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            if (valueText != null) {
                Text(
                    valueText,
                    style = MaterialTheme.vikiType.t135.copy(fontWeight = FontWeight.Bold),
                    color = if (row.clickable) c.primary else c.textPrimary,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            if (tap != null) {
                Icon(
                    VikiIcons.chevron,
                    contentDescription = null,
                    tint = Color(0xFFC9B4A2),
                    modifier = Modifier.padding(start = 4.dp).size(20.dp),
                )
            }
        }
        if (!last) VikiHairLine()
    }
}

/** 「同步异常」横条，窄屏和宽屏共用一份。 */
@Composable
private fun SyncIssueCard(
    pendingReports: Int,
    streak: Int,
    onRetry: () -> Unit,
) {
    val c = MaterialTheme.vikiColors
    VikiCard(
        modifier = Modifier.fillMaxWidth(),
        contentPaddingH = 17.dp,
        contentPaddingV = 13.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "同步异常，数据已本地留存",
                    style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.ExtraBold),
                    color = c.textPrimary,
                )
                Text(
                    "待续传 $pendingReports 条 · 连续 $streak 次未收到回执",
                    style = MaterialTheme.vikiType.t12,
                    color = c.textSecondary,
                )
            }
            Text(
                "立即重发",
                style = MaterialTheme.vikiType.pill,
                color = c.primary,
                modifier =
                    Modifier
                        .clickable {
                            VikiAudit.click("retry_pending_report")
                            onRetry()
                        }.padding(8.dp),
            )
        }
    }
}

/** 「复习节奏」三个档在宽屏只留短值，长文案还是放在选项弹层里。 */
private fun presetShortLabel(value: String): String =
    when (value) {
        "light" -> "轻"
        "strict" -> "重"
        else -> "标准"
    }

/** 设置页底部：硬上限说明 + 空一行 + 两行版权（年份运行时取手机当前年，单行自动缩字号）。 */
@Composable
private fun SettingsFooter(
    color: Color,
    modifier: Modifier = Modifier,
) {
    val year =
        remember {
            java.util.Calendar
                .getInstance()
                .get(java.util.Calendar.YEAR)
        }
    Column(modifier) {
        Text(
            "每天硬上限固定：新词 20、复习 100（「不限」也封 100）；「每天目标」是达标线，达标后可继续到硬上限。" +
                "学习步骤 / 错词重学步长 / 间隔系数由「复习节奏」写入牌组配置，不单独暴露数值。",
            style = MaterialTheme.vikiType.t12,
            color = color,
        )
        Spacer(Modifier.height(12.dp))
        CopyrightLine("This application is designed and developed by Robb.", color)
        CopyrightLine("Copyright © $year Robb. All rights reserved.", color)
    }
}

/** 版权文案固定单行：从 11sp 逐级缩到 9sp，仍放不下才裁切，不再折成 3–4 行。 */
@Composable
private fun CopyrightLine(
    text: String,
    color: Color,
) {
    val base = MaterialTheme.vikiType.copyright
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val maxWidth = constraints.maxWidth
        val fitted =
            remember(text, maxWidth, base) {
                var size = base.fontSize.value
                var measured = measurer.measure(text, base.copy(fontSize = size.sp), maxLines = 1, softWrap = false)
                while (measured.size.width > maxWidth && size > 9f) {
                    size -= 0.5f
                    measured = measurer.measure(text, base.copy(fontSize = size.sp), maxLines = 1, softWrap = false)
                }
                base.copy(fontSize = size.sp)
            }
        Text(text, style = fitted, color = color, maxLines = 1, softWrap = false)
    }
}

private fun migrateLegacyDailyLimit(
    ctx: Context,
    prefs: android.content.SharedPreferences,
) {
    if (prefs.contains(DAILY_LIMIT_KEY)) return
    val legacy = ctx.getSharedPreferences("viki_word_report", Context.MODE_PRIVATE).getInt(DAILY_LIMIT_KEY, -1)
    if (legacy >= 0) {
        prefs.edit().putString(DAILY_LIMIT_KEY, legacy.toString()).apply()
    }
}

private class PinRequest(
    val action: () -> Unit,
)

@Composable
private fun ParentPinDialog(
    length: Int,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Boolean,
) {
    val c = MaterialTheme.vikiColors
    var error by remember { mutableStateOf(false) }
    // 弹层里的验证：iOS 风格圆点 + 数字键盘，输满自动验证（不再按「确定」）
    VikiDialogCard(onDismissRequest = onDismiss) {
        Text(
            "请输入家长密码",
            style = MaterialTheme.vikiType.t20.copy(fontWeight = FontWeight.ExtraBold),
            color = c.textPrimary,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "$length 位数字，输满自动验证",
            style = MaterialTheme.vikiType.t135,
            color = c.textSecondary,
        )
        Spacer(Modifier.height(14.dp))
        VikiPinPad(length) { entered ->
            if (!onConfirm(entered)) error = true
        }
        if (error) {
            Text(
                "密码不对，再试一次",
                style = MaterialTheme.vikiType.t12,
                color = c.coral,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        VikiDialogButton("取消", primary = false, onClick = onDismiss)
    }
}

@Composable
private fun OptionDialog(
    request: OptionRequest,
    onDismiss: () -> Unit,
    onPicked: (String) -> Unit,
) {
    var selected by remember { mutableStateOf(request.current) }
    val c = MaterialTheme.vikiColors
    // v15-sheet-option：设置项弹层是贴底 sheet，不是居中卡片（居中版只在退出确认那类文字弹层用）
    // P0-2：选项文字禁止截断——行高自适应、完整换行；「现在用的」不再和正文挤一行，改放在文字列下方
    VikiBottomSheet(onDismissRequest = onDismiss) {
        Text(
            request.title,
            style = MaterialTheme.vikiType.t20.copy(fontWeight = FontWeight.ExtraBold),
            color = c.textPrimary,
        )
        if (request.summary.isNotEmpty()) {
            Spacer(Modifier.height(5.dp))
            Text(
                request.summary,
                style = MaterialTheme.vikiType.t135,
                color = c.textSecondary,
            )
        }
        Spacer(Modifier.height(14.dp))
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
            request.values.forEachIndexed { index, value ->
                val checked = selected == value
                val rowShape = RoundedCornerShape(16.dp)
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(rowShape)
                            .then(
                                if (checked) {
                                    Modifier
                                        .background(c.highlight)
                                        .border(BorderStroke(1.4.dp, c.outlineStrong), rowShape)
                                } else {
                                    Modifier
                                },
                            ).clickable { selected = value }
                            // 每行左右内缩必须一致：选中/未选中的自绘 radio 要落在同一条竖线上（v15 稿 radio 距行缘 22dp）
                            .padding(start = 22.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
                ) {
                    // 自绘 radio：26 外圈 + 13 内点；与首行文字对齐
                    Box(
                        Modifier
                            .padding(top = 2.dp)
                            .size(24.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .border(
                                BorderStroke(2.dp, if (checked) c.primary else c.outlineStrong),
                                RoundedCornerShape(99.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (checked) {
                            Box(Modifier.size(12.dp).clip(RoundedCornerShape(99.dp)).background(c.primary))
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            request.labels[index],
                            style =
                                MaterialTheme.vikiType.t16.copy(
                                    fontWeight = if (checked) FontWeight.ExtraBold else FontWeight.Bold,
                                    lineHeight = 24.sp,
                                ),
                            color = if (checked) c.primaryDark else c.textPrimary,
                            // 完整展示：不设 maxLines / 省略号，长档位说明自动换行
                        )
                        if (value == request.current) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "现在用的",
                                style = MaterialTheme.vikiType.t12.copy(fontWeight = FontWeight.Bold),
                                color = c.primary,
                            )
                        }
                    }
                }
                // 行间细线（选中行自带底与描边时也保留分隔，避免相邻选项粘在一起）
                if (index < request.values.lastIndex) {
                    VikiHairLine()
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            VikiDialogButton("取消", primary = false, modifier = Modifier.weight(1f), onClick = onDismiss)
            VikiDialogButton("确定", primary = true, modifier = Modifier.weight(1f), onClick = { onPicked(selected) })
        }
    }
}

private fun themeRequest(ctx: Context): OptionRequest {
    val prefs = PreferenceManager.getDefaultSharedPreferences(ctx)
    val values = ctx.resources.getStringArray(R.array.viki_theme_values)
    val labels = ctx.resources.getStringArray(R.array.app_theme_labels)
    val current = prefs.getString(APP_THEME_KEY, "0") ?: "0"
    return OptionRequest(
        "外观",
        values,
        labels,
        current,
        onPick = { picked ->
            prefs.edit().putString(APP_THEME_KEY, picked).apply()
            (ctx as? Activity)?.recreate()
        },
        summary = "跟随系统 / 浅色 / 深色；只切明暗，暖橙主色不变",
    )
}

private fun labelFor(
    ctx: Context,
    valuesRes: Int,
    labelsRes: Int,
    current: String,
): String {
    val values = ctx.resources.getStringArray(valuesRes)
    val labels = ctx.resources.getStringArray(labelsRes)
    val idx = values.indexOf(current)
    return if (idx >= 0) labels[idx] else current
}

private fun themeLabel(
    ctx: Context,
    current: String,
): String {
    val values = ctx.resources.getStringArray(R.array.viki_theme_values)
    val labels = ctx.resources.getStringArray(R.array.app_theme_labels)
    val idx = values.indexOf(current)
    return if (idx >= 0) labels[idx] else labels.firstOrNull() ?: current
}

private fun openLicense(ctx: Context) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.gnu.org/licenses/gpl-3.0.html")))
    } catch (_: ActivityNotFoundException) {
        // 没有浏览器时静默忽略
    }
}
