// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：设置页（v15-settings）——分组卡 + 57dp 行 + 细线；老 preference XML 已废弃
package com.ichi2.anki.viki.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.ichi2.anki.BuildConfig
import com.ichi2.anki.R
import com.ichi2.anki.report.WordReport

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

private data class OptionRequest(
    val title: String,
    val values: Array<String>,
    val labels: Array<String>,
    val current: String,
    val onPick: (String) -> Unit,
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
    onImportBooks: (() -> Unit)? = null,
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
            pinState = PinRequest(action)
        }

        fun openOptions(
            title: String,
            valuesRes: Int,
            labelsRes: Int,
            key: String,
            fallback: String,
            gated: Boolean,
        ) {
            val values = ctx.resources.getStringArray(valuesRes)
            val labels = ctx.resources.getStringArray(labelsRes)
            val current = prefs.getString(key, fallback) ?: fallback
            optionRequest =
                OptionRequest(title, values, labels, current) { picked ->
                    if (gated) {
                        withParentPin { putString(key, picked) }
                    } else {
                        putString(key, picked)
                    }
                }
        }

        fun openOptionsRaw(
            title: String,
            values: List<String>,
            labels: List<String>,
            current: String,
            onPick: (String) -> Unit,
        ) {
            optionRequest = OptionRequest(title, values.toTypedArray(), labels.toTypedArray(), current, onPick)
        }

        val streak = remember(revision) { WordReport.unknownStreak(ctx) }
        val pendingReports = remember(revision) { WordReport.pendingCount(ctx) }
        var versionTaps by remember { mutableStateOf(0) }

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
        ) { padding, _ ->
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = dims.screenEdge),
                verticalArrangement = Arrangement.spacedBy(dims.cardGap),
            ) {
                Spacer(Modifier.height(4.dp))
                Text("设置", style = MaterialTheme.vikiType.h1, color = colors.textPrimary)
                Text(
                    "改完立刻生效，孩子的词不会丢",
                    style = MaterialTheme.vikiType.b2,
                    color = colors.textTertiary,
                )

                if (streak >= 3) {
                    VikiCard(contentPaddingH = 17.dp, contentPaddingV = 13.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("同步异常，数据已本地留存", style = MaterialTheme.vikiType.h5.copy(fontSize = 15.5.sp), color = colors.textPrimary)
                                Text(
                                    "待续传 $pendingReports 条 · 连续 $streak 次未收到回执",
                                    style = MaterialTheme.vikiType.b3,
                                    color = colors.textSecondary,
                                )
                            }
                            Text(
                                "立即重发",
                                style = MaterialTheme.vikiType.pill,
                                color = colors.primary,
                                modifier =
                                    Modifier
                                        .clickable {
                                            WordReport.retryNow(ctx)
                                            revision++
                                        }.padding(8.dp),
                            )
                        }
                    }
                }

                SettingsGroup("每日学习目标") {
                    SettingRow(
                        title = "每天学几个新词",
                        summary = "1 组 = 7 个；改这里也会同步每日新词上限",
                        value = "${vikiGoalNew(ctx)} 个",
                    ) {
                        openOptionsRaw(
                            "每天学几个新词",
                            listOf("3", "5", "7", "10", "14", "21"),
                            listOf("3 个", "5 个", "7 个（1 组）", "10 个", "14 个（2 组）", "21 个（3 组）"),
                            vikiGoalNew(ctx).toString(),
                        ) { picked ->
                            withParentPin {
                                val n = picked.toIntOrNull() ?: VIKI_GOAL_NEW_DEFAULT
                                setVikiGoalNew(ctx, n)
                                // 同步 Anki 的每日新词上限，否则目标 7 个、队列却给 20 个
                                prefs.edit().putString(NEW_PER_DAY_KEY, n.toString()).apply()
                                revision++
                            }
                        }
                    }
                    SettingRow(
                        title = "每天复习上限",
                        summary = "到期太多时只清这么多，剩下的留到明天",
                        value = if (vikiGoalReview(ctx) <= 0) "不限" else "${vikiGoalReview(ctx)} 个",
                        last = true,
                    ) {
                        openOptionsRaw(
                            "每天复习上限",
                            listOf("10", "20", "30", "40", "0"),
                            listOf("10 个", "20 个", "30 个", "40 个", "不限"),
                            vikiGoalReview(ctx).toString(),
                        ) { picked ->
                            withParentPin {
                                setVikiGoalReview(ctx, picked.toIntOrNull() ?: VIKI_GOAL_REVIEW_DEFAULT)
                                revision++
                            }
                        }
                    }
                }

                SettingsGroup(ctx.getString(R.string.viki_cat_amount)) {
                    SettingRow(
                        title = ctx.getString(R.string.viki_deck_preset_title),
                        summary = ctx.getString(R.string.viki_deck_preset_summary),
                        value =
                            labelFor(
                                ctx,
                                R.array.viki_preset_values,
                                R.array.viki_preset_entries,
                                prefs.getString(PRESET_KEY, "standard") ?: "standard",
                            ),
                    ) {
                        openOptions(
                            ctx.getString(R.string.viki_deck_preset_title),
                            R.array.viki_preset_values,
                            R.array.viki_preset_entries,
                            PRESET_KEY,
                            "standard",
                            gated = true,
                        )
                    }
                    SettingRow(
                        title = ctx.getString(R.string.viki_batch_size_title),
                        summary = ctx.getString(R.string.viki_batch_size_summary),
                        value =
                            labelFor(
                                ctx,
                                R.array.viki_batch_size_values,
                                R.array.viki_batch_size_entries,
                                prefs.getString(BATCH_SIZE_KEY, "7") ?: "7",
                            ),
                        last = true,
                    ) {
                        openOptions(
                            ctx.getString(R.string.viki_batch_size_title),
                            R.array.viki_batch_size_values,
                            R.array.viki_batch_size_entries,
                            BATCH_SIZE_KEY,
                            "7",
                            gated = false,
                        )
                    }
                }

                SettingsGroup(ctx.getString(R.string.viki_cat_quiz)) {
                    SettingRow(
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
                        )
                    }
                    SettingRow(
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
                        )
                    }
                    SettingRow(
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
                            gated = false,
                        )
                    }
                    SettingRow(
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
                        )
                    }
                    SettingRow(
                        title = ctx.getString(R.string.viki_quiz_level_title),
                        // 值只放短档名，题型差别写进说明行，避免「长值折成两行 + 说明被截断成省略号」
                        summary = "入门只认读，标准要拼写，挑战要听写",
                        value =
                            when (prefs.getString(QUIZ_LEVEL_KEY, "standard")) {
                                "easy" -> "入门"
                                "hard" -> "挑战"
                                else -> "标准"
                            },
                        last = true,
                    ) {
                        openOptions(
                            ctx.getString(R.string.viki_quiz_level_title),
                            R.array.viki_quiz_level_values,
                            R.array.viki_quiz_level_entries,
                            QUIZ_LEVEL_KEY,
                            "standard",
                            gated = false,
                        )
                    }
                }

                SettingsGroup(ctx.getString(R.string.viki_cat_voice)) {
                    SwitchSettingRow(
                        title = ctx.getString(R.string.viki_sound_enabled_title),
                        summary = ctx.getString(R.string.viki_sound_enabled_summary),
                        checked = prefs.getBoolean(SOUND_KEY, true),
                        onCheckedChange = { target -> putBoolean(SOUND_KEY, target) },
                    )
                    SettingRow(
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
                        )
                    }
                    SettingRow(
                        title = ctx.getString(R.string.viki_speech_rate_title),
                        summary = ctx.getString(R.string.viki_speech_rate_summary),
                        value = "×" + (prefs.getString(RATE_KEY, "1.0") ?: "1.0"),
                    ) {
                        openOptions(
                            ctx.getString(R.string.viki_speech_rate_title),
                            R.array.viki_speech_rate_values,
                            R.array.viki_speech_rate_entries,
                            RATE_KEY,
                            "1.0",
                            gated = false,
                        )
                    }
                    SettingRow(
                        title = ctx.getString(R.string.viki_dark_mode_title),
                        summary = "只切明暗，暖橙主色不变",
                        value = themeLabel(ctx, prefs.getString(APP_THEME_KEY, "0") ?: "0"),
                    ) { optionRequest = themeRequest(ctx) }
                    SwitchSettingRow(
                        title = ctx.getString(R.string.viki_keep_screen_on_title),
                        summary = ctx.getString(R.string.viki_keep_screen_on_summary),
                        checked = prefs.getBoolean(KEEP_SCREEN_ON_KEY, true),
                        onCheckedChange = { target -> putBoolean(KEEP_SCREEN_ON_KEY, target) },
                        last = true,
                    )
                }

                SettingsGroup("词库") {
                    // SAF：shell 推进来的 content:// 才拿得到读权限
                    SettingRow(
                        title = "导入词书",
                        summary = "选 .apkg 导入，可多选；导完回词书页自动刷新",
                        value = null,
                        last = true,
                    ) { onImportBooks?.invoke() }
                }

                SettingsGroup(ctx.getString(R.string.viki_cat_about)) {
                    // 暗门：连点版本号 5 次进 Anki 管理界面
                    SettingRow(
                        title = ctx.getString(R.string.viki_version_title),
                        summary =
                            if (versionTaps in 1..4) {
                                "${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）· 还差 ${5 - versionTaps} 次"
                            } else {
                                "${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）"
                            },
                        value = null,
                    ) {
                        versionTaps++
                        if (versionTaps >= 5) {
                            versionTaps = 0
                            onOpenAdmin?.invoke()
                        }
                    }
                    SettingRow(
                        title = ctx.getString(R.string.viki_license_title),
                        summary = ctx.getString(R.string.viki_license_summary),
                        value = "GPL-3.0",
                        last = true,
                    ) { openLicense(ctx) }
                }

                Text(
                    "新卡/复习上限、学习步骤由「复习节奏」统一写入，不单独暴露数值。",
                    style = MaterialTheme.vikiType.b3,
                    color = colors.textTertiary,
                    modifier = Modifier.padding(top = 10.dp, bottom = 16.dp),
                )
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
            val stored = prefs.getString(PIN_KEY, null)
            ParentPinDialog(
                isSetup = stored.isNullOrEmpty(),
                onDismiss = { pinState = null },
                onConfirm = { entered ->
                    if (stored.isNullOrEmpty()) {
                        prefs.edit().putString(PIN_KEY, entered).apply()
                        pinState = null
                        req.action()
                        true
                    } else if (entered == stored) {
                        pinState = null
                        req.action()
                        true
                    } else {
                        false
                    }
                },
            )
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
            style = MaterialTheme.vikiType.b3.copy(fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.4.sp),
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
    onClick: () -> Unit,
) {
    val c = MaterialTheme.vikiColors
    // 值太长（> 10 字）就别挤在右边，挪到标题下面一行，否则标题会被压成竖排一列字
    val longValue = value != null && value.length > 10
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 57.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.vikiType.b1.copy(fontSize = 15.5.sp, fontWeight = FontWeight.Bold), color = c.textPrimary)
                if (summary.isNotEmpty()) {
                    Text(
                        summary,
                        style = MaterialTheme.vikiType.b3.copy(fontSize = 11.8.sp),
                        color = c.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (longValue) {
                    Text(
                        value.orEmpty(),
                        style = MaterialTheme.vikiType.b2.copy(fontSize = 13.sp),
                        color = c.textTertiary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (value != null && !longValue) {
                Text(
                    value,
                    style = MaterialTheme.vikiType.b2.copy(fontSize = 13.5.sp),
                    color = c.textTertiary,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Icon(
                VikiIcons.chevron,
                contentDescription = null,
                tint = Color(0xFFC9B4A2),
                modifier = Modifier.padding(start = 4.dp).size(20.dp),
            )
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
                Text(title, style = MaterialTheme.vikiType.b1.copy(fontSize = 15.5.sp, fontWeight = FontWeight.Bold), color = c.textPrimary)
                if (summary.isNotEmpty()) {
                    Text(
                        summary,
                        style = MaterialTheme.vikiType.b3.copy(fontSize = 11.8.sp),
                        color = c.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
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
    isSetup: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Boolean,
) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isSetup) "设置家长密码" else "请输入家长密码",
                style = MaterialTheme.vikiType.h5,
            )
        },
        text = {
            Column {
                Text(
                    text = if (isSetup) "首次使用需要设 4 位数字密码，之后改学习设置都要验证。" else "4 位数字密码，用于保护学习设置。",
                    style = MaterialTheme.vikiType.b2,
                    color = MaterialTheme.vikiColors.textSecondary,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { input ->
                        text = input.filter { it.isDigit() }.take(4)
                        error = false
                    },
                    singleLine = true,
                    isError = error,
                    label = { Text("4 位数字") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.padding(top = 12.dp),
                )
                if (error) {
                    Text(
                        text = "密码不对，再试一次",
                        style = MaterialTheme.vikiType.b3,
                        color = MaterialTheme.vikiColors.coral,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.length == 4,
                onClick = {
                    if (!onConfirm(text)) {
                        error = true
                        text = ""
                    }
                },
            ) { Text(if (isSetup) "保存" else "确认", color = MaterialTheme.vikiColors.primary, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = MaterialTheme.vikiColors.textSecondary) }
        },
        containerColor = MaterialTheme.vikiColors.surface,
    )
}

@Composable
private fun OptionDialog(
    request: OptionRequest,
    onDismiss: () -> Unit,
    onPicked: (String) -> Unit,
) {
    var selected by remember { mutableStateOf(request.current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = request.title, style = MaterialTheme.vikiType.h5) },
        text = {
            Column(modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                request.values.forEachIndexed { index, value ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable { selected = value }
                                .padding(vertical = 4.dp),
                    ) {
                        RadioButton(selected = selected == value, onClick = { selected = value })
                        Text(text = request.labels[index], style = MaterialTheme.vikiType.b1.copy(fontSize = 16.sp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onPicked(selected) },
            ) { Text("确定", color = MaterialTheme.vikiColors.primary, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = MaterialTheme.vikiColors.textSecondary) }
        },
        containerColor = MaterialTheme.vikiColors.surface,
    )
}

private fun themeRequest(ctx: Context): OptionRequest {
    val prefs = PreferenceManager.getDefaultSharedPreferences(ctx)
    val values = ctx.resources.getStringArray(R.array.viki_theme_values)
    val labels = ctx.resources.getStringArray(R.array.app_theme_labels)
    val current = prefs.getString(APP_THEME_KEY, "0") ?: "0"
    return OptionRequest("深色模式", values, labels, current) { picked ->
        prefs.edit().putString(APP_THEME_KEY, picked).apply()
        (ctx as? Activity)?.recreate()
    }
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
