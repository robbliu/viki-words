// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：设置页的 Compose 宿主 Activity（不再套在 Anki 的 PreferencesActivity 外壳里）
package com.ichi2.anki.viki

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowCompat
import com.ichi2.anki.AnkiActivity
import com.ichi2.anki.DeckPicker
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.AppTheme
import com.ichi2.anki.viki.ui.VikiSettingsScreen

/**
 * 设置页自己一个 Activity，页面内容仍是 `VikiSettingsScreen`（暖橙色卡片风）。
 *
 * 以前是 `PreferencesActivity` + `VikiSettingsFragment`，页面上会带 Anki 偏好页的
 * toolbar、分组样式和「出错了，请重试」那套壳；换成自建 Activity 后整页都是 Viki 自己的观感。
 * 关于里的版本号连点 5 次仍是暗门，从这里进 Anki 的 DeckPicker。
 */
class VikiSettingsActivity : AnkiActivity() {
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
                        onOpenAdmin = {
                            // 暗门：换成 Anki 管理界面（DeckPicker），给导入 apkg / 备份 / 模板调试用
                            startActivity(Intent(this@VikiSettingsActivity, DeckPicker::class.java))
                        },
                    )
                }
            },
        )
    }
}
