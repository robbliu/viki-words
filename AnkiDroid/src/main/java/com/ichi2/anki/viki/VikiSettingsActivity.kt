// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：设置页的 Compose 宿主 Activity（不再套在 Anki 的 PreferencesActivity 外壳里）
package com.ichi2.anki.viki

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.ichi2.anki.AnkiActivity
import com.ichi2.anki.DeckPicker
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.AppTheme
import com.ichi2.anki.viki.ui.VikiSettingsScreen
import kotlinx.coroutines.launch
import java.io.File

/**
 * 设置页自己一个 Activity，页面内容仍是 `VikiSettingsScreen`（暖橙色卡片风）。
 *
 * 以前是 `PreferencesActivity` + `VikiSettingsFragment`，页面上会带 Anki 偏好页的
 * toolbar、分组样式和「出错了，请重试」那套壳；换成自建 Activity 后整页都是 Viki 自己的观感。
 * 关于里的版本号连点 5 次仍是暗门，从这里进 Anki 的 DeckPicker。
 */
class VikiSettingsActivity : AnkiActivity() {
    /** 系统文件选择器：可一次多选 .apkg。用通配 MIME 是因为各家 apkg 报的 type 不一致。 */
    private val importApkgLauncher =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNullOrEmpty()) return@registerForActivityResult
            importBooks(uris)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                    // VikiSettingsScreen 自己会套 VikiTheme，这里不再重复套一层
                    VikiSettingsScreen(
                        onBack = { finish() },
                        onOpenHome = { openTab("HOME") },
                        onOpenDecks = { openTab("DECKS") },
                        onOpenReport = { openTab("REPORT") },
                        onOpenAdmin = {
                            // 暗门：换成 Anki 管理界面（DeckPicker），给导入 apkg / 备份 / 模板调试用
                            startActivity(Intent(this@VikiSettingsActivity, DeckPicker::class.java))
                        },
                        onImportBooks = ::askImportSource,
                    )
                }
            },
        )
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

    /** 两条入口：手机固定文件夹（无需选文件）或系统文件选择器（可跨目录多选）。 */
    private fun askImportSource() {
        val folder = VikiImport.downloadDir()
        val count = VikiImport.apkgFilesIn(folder).size
        androidx.appcompat.app.AlertDialog
            .Builder(this)
            .setTitle("导入词书")
            .setItems(
                arrayOf(
                    "从 Download/viki 导入（找到 $count 个 .apkg）",
                    "从系统文件选择器挑选",
                ),
            ) { _, which ->
                if (which == 0) {
                    importFolder(folder)
                } else {
                    importApkgLauncher.launch(arrayOf("*/*"))
                }
            }.show()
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
                    else -> failures.add("第 ${index + 1} 个：$error")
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
