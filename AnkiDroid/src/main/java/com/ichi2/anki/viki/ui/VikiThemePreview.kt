// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.viki.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview

/** 主题自检稿：把 §2 配色、§5 组件在明暗两套下各画一遍，用来核对落地效果。 */
@Composable
private fun VikiThemeSample() {
    val colors = MaterialTheme.vikiColors
    val dimens = MaterialTheme.vikiDimens
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(colors.background)
                .padding(dimens.screenEdge),
        verticalArrangement = Arrangement.spacedBy(dimens.cardGap),
    ) {
        Text(text = "今日目标", style = MaterialTheme.vikiType.t30, color = colors.textPrimary)
        VikiPillProgress(progress = 7f / 20f, countLabel = "7/20")
        VikiCard {
            Text(text = "hello", style = MaterialTheme.vikiType.t56, color = colors.textPrimary)
            Text(text = "/ˈheləʊ/", style = MaterialTheme.vikiType.t135.copy(fontFamily = FontFamily.Serif), color = colors.textTertiary)
            Text(text = "你好；喂", style = MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.Normal), color = colors.textPrimary)
            Text(
                text = "Say hello to your teacher.",
                style = MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.Normal),
                color = colors.textSecondary,
            )
            Text(text = "跟老师问好。", style = MaterialTheme.vikiType.t135, color = colors.textSecondary)
        }
        VikiRatingBar(
            labels = listOf("重来", "困难", "良好", "简单"),
            intervals = listOf("<1分", "<6分", "<10分", "3天"),
            onRate = {},
        )
        VikiPrimaryButton(text = "显示答案", onClick = {})
    }
}

@Preview(name = "Viki 亮色", widthDp = 393, heightDp = 760, showBackground = true)
@Composable
private fun VikiThemeLightPreview() {
    VikiTheme(darkTheme = false) { VikiThemeSample() }
}

@Preview(name = "Viki 暗色", widthDp = 393, heightDp = 760, showBackground = true)
@Composable
private fun VikiThemeDarkPreview() {
    VikiTheme(darkTheme = true) { VikiThemeSample() }
}
