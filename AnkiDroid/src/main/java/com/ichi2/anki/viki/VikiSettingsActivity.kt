// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：设置页的 Compose 宿主 Activity（不再套在 Anki 的 PreferencesActivity 外壳里）
package com.ichi2.anki.viki

import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.ichi2.anki.AnkiActivity
import com.ichi2.anki.DeckPicker
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.AppTheme
import com.ichi2.anki.viki.ui.VikiParentPinScreen
import com.ichi2.anki.viki.ui.VikiPrompt
import com.ichi2.anki.viki.ui.VikiPromptAction
import com.ichi2.anki.viki.ui.VikiSettingsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 设置页自己一个 Activity，页面内容仍是 `VikiSettingsScreen`（暖橙色卡片风）。
 *
 * 以前是 `PreferencesActivity` + `VikiSettingsFragment`，页面上会带 Anki 偏好页的
 * toolbar、分组样式和「出错了，请重试」那套壳；换成自建 Activity 后整页都是 Viki 自己的观感。
 * 关于里的版本号连点 5 次仍是暗门，从这里进 Anki 的 DeckPicker。
 */
class VikiSettingsActivity : AnkiActivity() {
    /** 站内统一样式的提示弹层（导入来源 / 恢复预览 / 覆盖确认 / 撤销） */
    private val prompt = mutableStateOf<VikiPrompt?>(null)

    /** 家长密码独立页：true 时盖在设置页之上，返回即回设置 */
    private val pinOpen = mutableStateOf(false)

    private var touchDownX = 0f
    private var touchDownY = 0f
    private var touchDownAt = 0L

    /** 系统文件选择器：可一次多选 .apkg。用通配 MIME 是因为各家 apkg 报的 type 不一致。 */
    private val importApkgLauncher =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNullOrEmpty()) return@registerForActivityResult
            importBooks(uris)
        }

    /** 备份包（.viki）没有固定 MIME，统一用通配 MIME 让系统文件选择器放行。 */
    private val restoreLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val parsed = VikiBackup.read(this, uri)
            previewRestore(parsed)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        VikiAudit.init(this)
        VikiAudit.event("lifecycle", "settings_create", "")
        // 底部 tab 切到设置页不播转场动画，与其它 tab 的瞬时切换保持一致
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        }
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
        setContentView(
            ComposeView(this).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    SideEffect { VikiAudit.setPage(if (pinOpen.value) "parent_pin" else "settings") }
                    // VikiSettingsScreen 自己会套 VikiTheme，这里不再重复套一层
                    if (pinOpen.value) {
                        VikiParentPinScreen(onBack = { pinOpen.value = false })
                    } else {
                        VikiSettingsScreen(
                            onBack = {
                                VikiAudit.click("settings_back")
                                finish()
                            },
                            onOpenHome = {
                                VikiAudit.click("tab", "HOME")
                                openTab("HOME")
                            },
                            onOpenDecks = {
                                VikiAudit.click("tab", "DECKS")
                                openTab("DECKS")
                            },
                            onOpenReport = {
                                VikiAudit.click("tab", "REPORT")
                                openTab("REPORT")
                            },
                            onOpenAdmin = {
                                VikiAudit.click("open_admin")
                                // 暗门：换成 Anki 管理界面（DeckPicker），给导入 apkg / 备份 / 模板调试用
                                VikiAudit.external("anki_deck_picker", "settings_admin_door")
                                startActivity(Intent(this@VikiSettingsActivity, DeckPicker::class.java))
                            },
                            onOpenParentPin = {
                                VikiAudit.click("open_parent_pin")
                                pinOpen.value = true
                            },
                            onImportBooks = ::askImportSource,
                            onExportBackup = ::exportBackup,
                            onRestoreBackup = {
                                VikiAudit.click("restore_backup")
                                VikiAudit.external("file_picker", "restore_backup")
                                restoreLauncher.launch(arrayOf("*/*"))
                            },
                            onRestoreSnapshot = ::restoreLatestSnapshot,
                            onUndoRestore = ::askUndoRestore,
                            prompt = prompt.value,
                            onPromptDismiss = { prompt.value = null },
                        )
                    }
                }
            },
        )
    }

    override fun onResume() {
        super.onResume()
        VikiAudit.event("lifecycle", "resume", VikiAudit.currentPage())
    }

    override fun onPause() {
        VikiAudit.event("lifecycle", "pause", VikiAudit.currentPage())
        super.onPause()
    }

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

    /** 导出：A 学习状态 + B 设置与计划 + B2 我的词本，落到 Download/VikiWords/ */
    private fun exportBackup() {
        VikiAudit.click("export_backup")
        lifecycleScope.launch {
            val outcome =
                withContext(Dispatchers.IO) {
                    runCatching { VikiBackup.exportToDownloads(this@VikiSettingsActivity) }
                }
            outcome
                .onSuccess { r ->
                    VikiAudit.event("result", "export_backup", "ok words=${r.words}")
                    Toast
                        .makeText(
                            this@VikiSettingsActivity,
                            "已导出 ${r.words} 个词的学习状态、${r.settings} 项设置、${r.books} 本我的词本，共 ${sizeText(r.bytes)}\n${r.path}",
                            Toast.LENGTH_LONG,
                        ).show()
                }.onFailure { e ->
                    Toast.makeText(this@VikiSettingsActivity, "导出失败：${e.message}", Toast.LENGTH_LONG).show()
                }
        }
    }

    private fun restoreLatestSnapshot() {
        VikiAudit.click("restore_latest_snapshot")
        val file = VikiBackup.latestSnapshot(this)
        if (file == null) {
            Toast.makeText(this, "还没有自动快照", Toast.LENGTH_SHORT).show()
            return
        }
        lifecycleScope.launch {
            val parsed = withContext(Dispatchers.IO) { VikiBackup.read(file) }
            previewRestore(parsed)
        }
    }

    /** 预览：先给人看清楚「来自哪、装了什么、和本机差多少」，再决定合并还是覆盖 */
    private fun previewRestore(parsed: com.ichi2.anki.viki.ParsedBackup) {
        if (!parsed.ok) {
            Toast.makeText(this, parsed.error ?: "备份包不可用", Toast.LENGTH_LONG).show()
            return
        }
        val pv = VikiBackup.preview(this, parsed)
        val info = pv.info
        val text =
            buildString {
                appendLine("来自：${info.deviceName} · ${VikiBackup.prettyExportedAt(info)}")
                appendLine(
                    "包含：${info.wordCount} 个词的学习状态 / ${info.settingCount} 项设置 / ${pv.booksInPackage} 本我的词本",
                )
                appendLine(
                    "对比：新增 ${pv.newWords} 个词，进度更高 ${pv.improvedWords} 个词，本机更高 ${pv.weakerWords} 个词",
                )
                if (pv.bookWordAdds > 0) appendLine("我的词本：会并进 ${pv.bookWordAdds} 个新词")
                if (pv.changedSettings > 0) {
                    append("设置：${pv.changedSettings} 项会用备份里的值（设置整组以备份为准）")
                }
            }
        prompt.value =
            VikiPrompt(
                title = "恢复预览",
                message = text.trimEnd(),
                actions =
                    listOf(
                        VikiPromptAction(label = "合并（推荐）", primary = true) { doRestore(parsed, overwrite = false) },
                        VikiPromptAction(label = "覆盖本机") { askOverwrite(parsed, info.wordCount) },
                        VikiPromptAction(label = "取消"),
                    ),
            )
    }

    private fun askOverwrite(
        parsed: com.ichi2.anki.viki.ParsedBackup,
        wordCount: Int,
    ) {
        prompt.value =
            VikiPrompt(
                title = "覆盖本机？",
                message = "会先清掉本机这 $wordCount 个词的进度，再整体替换成备份里的状态。\n写入前会自动打一份恢复前快照，导入后可撤销。",
                actions =
                    listOf(
                        VikiPromptAction(label = "确定覆盖", primary = true) { doRestore(parsed, overwrite = true) },
                        VikiPromptAction(label = "取消"),
                    ),
            )
    }

    private fun doRestore(
        parsed: com.ichi2.anki.viki.ParsedBackup,
        overwrite: Boolean,
    ) {
        lifecycleScope.launch {
            val outcome =
                withContext(Dispatchers.IO) {
                    runCatching { VikiBackup.restore(this@VikiSettingsActivity, parsed, overwrite) }
                }
            outcome
                .onSuccess { r ->
                    Toast
                        .makeText(
                            this@VikiSettingsActivity,
                            "已${if (overwrite) "覆盖" else "合并"}：${r.words} 条词进度、${r.settings} 项设置、我的词本 ${r.books} 本，可撤销",
                            Toast.LENGTH_LONG,
                        ).show()
                    recreate()
                }.onFailure { e ->
                    Toast.makeText(this@VikiSettingsActivity, "恢复失败：${e.message}", Toast.LENGTH_LONG).show()
                }
        }
    }

    private fun askUndoRestore() {
        VikiAudit.click("ask_undo_restore")
        if (!VikiBackup.hasPreRestore(this)) {
            Toast.makeText(this, "没有恢复前快照", Toast.LENGTH_SHORT).show()
            return
        }
        prompt.value =
            VikiPrompt(
                title = "撤销上次恢复",
                message = "恢复成恢复前的学习状态和设置。这一步也会先打快照。",
                actions =
                    listOf(
                        VikiPromptAction(label = "撤销", primary = true) {
                            lifecycleScope.launch {
                                val outcome =
                                    withContext(Dispatchers.IO) { runCatching { VikiBackup.undoRestore(this@VikiSettingsActivity) } }
                                outcome
                                    .onSuccess {
                                        Toast.makeText(this@VikiSettingsActivity, "已撤销，回到恢复前的状态", Toast.LENGTH_LONG).show()
                                        recreate()
                                    }.onFailure { e ->
                                        Toast.makeText(this@VikiSettingsActivity, "撤销失败：${e.message}", Toast.LENGTH_LONG).show()
                                    }
                            }
                        },
                        VikiPromptAction(label = "取消"),
                    ),
            )
    }

    private fun sizeText(bytes: Long): String =
        when {
            bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / 1024.0 / 1024.0)
            bytes >= 1024 -> "${bytes / 1024} KB"
            else -> "$bytes B"
        }

    /**
     * 底部 tab 切页：首页 Activity 在栈里，用 CLEAR_TOP + SINGLE_TOP 复用同一个实例，
     * 由它的 onNewIntent 接收 `viki_tab` 决定停在哪一页，然后关掉设置页。
     */
    private fun openTab(tab: String) {
        startActivity(
            Intent(this, VikiHomeActivity::class.java).apply {
                putExtra(VikiHomeActivity.EXTRA_TAB, tab)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
        )
        finish()
    }

    override fun finish() {
        super.finish()
        // Android 13 及以下：进出设置页都不播转场动画，与其它底部 tab 一致
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    /** 两条入口：手机固定文件夹（无需选文件）或系统文件选择器（可跨目录多选）。 */
    private fun askImportSource() {
        VikiAudit.click("ask_import_source")
        val folder = VikiImport.downloadDir()
        val count = VikiImport.apkgFilesIn(folder).size
        prompt.value =
            VikiPrompt(
                title = "导入词书",
                message =
                    if (count > 0) {
                        "Download/viki 里找到 $count 个 .apkg。也可以从别的目录挑文件。"
                    } else {
                        "Download/viki 里还没放 .apkg。可以从手机其他目录挑文件。"
                    },
                actions =
                    listOf(
                        VikiPromptAction(
                            label = if (count > 0) "从 Download/viki 导入（$count 本）" else "从 Download/viki 导入",
                            primary = true,
                        ) {
                            VikiAudit.click("import_from_download_viki", "count=$count")
                            importFolder(folder)
                        },
                        VikiPromptAction(label = "从系统文件选择器挑选") {
                            VikiAudit.click("import_from_file_picker")
                            VikiAudit.external("file_picker", "import_apkg")
                            importApkgLauncher.launch(arrayOf("*/*"))
                        },
                        VikiPromptAction(label = "取消") { VikiAudit.click("import_cancel") },
                    ),
            )
    }

    private fun importFolder(dir: File) {
        val files = VikiImport.apkgFilesIn(dir)
        if (files.isEmpty()) {
            Toast.makeText(this, "Download/viki 里没有 .apkg 文件", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(this, "正在导入 ${files.size} 本词书…", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val outcome = VikiImport.importFolder(this@VikiSettingsActivity, dir)
            Toast.makeText(this@VikiSettingsActivity, outcome.summary(), Toast.LENGTH_LONG).show()
        }
    }

    /** 逐个导入，最后一次性报结果；文件多时中途 Toast 提示避免以为卡死。 */
    private fun importBooks(uris: List<android.net.Uri>) {
        val total = uris.size
        Toast.makeText(this, "正在导入 $total 本词书…", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            var done = 0
            var skipped = 0
            val failures = mutableListOf<String>()
            uris.forEachIndexed { index, uri ->
                val error = VikiImport.importApkg(this@VikiSettingsActivity, uri)
                when {
                    error == null -> done++
                    error == VikiImport.ALREADY_IMPORTED -> skipped++
                    else -> failures.add("第 ${index + 1} 本：$error")
                }
            }
            Toast
                .makeText(
                    this@VikiSettingsActivity,
                    VikiImportOutcome(done, skipped, failures).summary(),
                    if (failures.isEmpty()) Toast.LENGTH_SHORT else Toast.LENGTH_LONG,
                ).show()
        }
    }
}
