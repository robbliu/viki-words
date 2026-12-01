// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.viki.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicLong

/**
 * 暖橙卡片：白底 + 1dp 描边（§4：卡片用描边替代阴影），圆角 24dp，内边 20dp。
 */
@Composable
fun VikiCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val dimens = MaterialTheme.vikiDimens
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(dimens.cardCorner),
        color = MaterialTheme.vikiColors.surface,
        border = BorderStroke(1.dp, MaterialTheme.vikiColors.outline),
    ) {
        Column(modifier = Modifier.padding(dimens.cardPadding), content = content)
    }
}

/** 主操作按钮：胶囊 28dp、最小高 64dp、主色底白字（§4）。 */
@Composable
fun VikiPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val dimens = MaterialTheme.vikiDimens
    val colors = MaterialTheme.vikiColors
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = dimens.primaryButtonHeight)
                .clip(RoundedCornerShape(dimens.buttonCorner))
                .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(dimens.buttonCorner),
        color = if (enabled) colors.primary else colors.ratingHard,
    ) {
        Box(modifier = Modifier.fillMaxWidth().heightIn(min = dimens.primaryButtonHeight), contentAlignment = Alignment.Center) {
            Text(
                text = text,
                style = MaterialTheme.vikiType.button,
                color = if (enabled) Color.White else colors.textTertiary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** 次要按钮：透明底 + 1dp 描边，用于「回首页」「退出小测」等不抢主操作的场合。 */
@Composable
fun VikiSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val dimens = MaterialTheme.vikiDimens
    val colors = MaterialTheme.vikiColors
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = dimens.touchMin)
                .clip(RoundedCornerShape(dimens.buttonCorner))
                .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(dimens.buttonCorner),
        color = Color.Transparent,
        border = BorderStroke(1.dp, colors.outline),
    ) {
        Box(modifier = Modifier.fillMaxWidth().heightIn(min = dimens.touchMin), contentAlignment = Alignment.Center) {
            Text(
                text = text,
                style = MaterialTheme.vikiType.button.copy(fontSize = 22.sp),
                color = if (enabled) colors.textSecondary else colors.textTertiary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * 工具条里的小一号按钮（高 48dp）：一行要塞得下「练这 N 个」+「选题型再练」。
 */
@Composable
fun VikiCompactButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.vikiColors
    val bg = if (primary) colors.primary else Color.Transparent
    Surface(
        modifier =
            modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(22.dp))
                .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = if (enabled) bg else colors.ratingHard,
        border = if (primary) null else BorderStroke(1.dp, colors.outline),
    ) {
        Box(modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            Text(
                text = text,
                style = MaterialTheme.vikiType.caption.copy(fontSize = 17.sp),
                color =
                    when {
                        !enabled -> colors.textTertiary
                        primary -> Color.White
                        else -> colors.textSecondary
                    },
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

/**
 * 对话框按钮规范（2026-12-01 定）：**一个对话框只允许一个实心主色按钮**。
 * 主操作（继续 / 确定 / 收下 / 取消一次误操作）用 [VikiDialogPrimaryButton]；
 * 结束类、破坏类（退出 / 删除 / 移除）一律用 [VikiDialogSecondaryButton]（描边灰字，danger=true 时红字红边）。
 */
@Composable
fun VikiDialogPrimaryButton(
    text: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    Surface(
        modifier = Modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(26.dp),
        color = colors.primary,
    ) {
        Box(modifier = Modifier.heightIn(min = 52.dp).padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
            Text(text, style = MaterialTheme.vikiType.caption.copy(fontSize = 20.sp), color = Color.White)
        }
    }
}

@Composable
fun VikiDialogSecondaryButton(
    text: String,
    onClick: () -> Unit,
    danger: Boolean = false,
) {
    val colors = MaterialTheme.vikiColors
    val tint = if (danger) colors.errorSoft else colors.textSecondary
    Surface(
        modifier = Modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(26.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, if (danger) colors.errorSoft else colors.outline),
    ) {
        Box(modifier = Modifier.heightIn(min = 52.dp).padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
            Text(text, style = MaterialTheme.vikiType.caption.copy(fontSize = 20.sp), color = tint)
        }
    }
}

/**
 * 轻量退出钮（参考百词斩/万词王）：顶栏左侧一个「× 退出」，不占主操作位、不做成显眼大按钮。
 * 视觉淡（灰字），但可点区域仍留 40dp 高，孩子点得到。
 */
@Composable
fun VikiQuitChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.vikiColors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier =
            modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(22.dp))
                .clickable(onClick = onClick)
                .padding(start = 4.dp, end = 10.dp),
    ) {
        Text(text = "×", fontSize = 18.sp, color = colors.textTertiary)
        Text(text = text, style = MaterialTheme.vikiType.caption.copy(fontSize = 14.sp), color = colors.textTertiary)
    }
}

/**
 * 二次页面的统一页头（2026-12-01 定）：**左上角固定「‹ 返回」**，右边是标题 + 一行副标题。
 *
 * 全 App 所有从首页或其它页跳进来的二级页面（错题本、我的词本、词本详情、小测选型、徽章、设置）
 * 都用这一个页头：返回永远在同一处，不要有的放左上、有的放页底——页底那个位置已经被主操作占了。
 */
@Composable
fun VikiPageHeader(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val dims = MaterialTheme.vikiDimens
    val colors = MaterialTheme.vikiColors
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dims.space8),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .heightIn(min = dims.touchMin)
                    .clip(RoundedCornerShape(dims.buttonCorner))
                    .clickable(onClick = onBack)
                    .padding(start = 2.dp, end = 10.dp),
        ) {
            Text("‹", style = MaterialTheme.vikiType.caption.copy(fontSize = 24.sp), color = colors.primary)
            Text("返回", style = MaterialTheme.vikiType.caption.copy(fontSize = 17.sp), color = colors.primary)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.vikiType.pageTitle.copy(fontSize = 28.sp),
                color = colors.primary,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.vikiType.caption.copy(fontSize = 14.sp),
                    color = colors.textSecondary,
                )
            }
        }
        trailing?.invoke(this)
    }
}

/**
 * 胶囊进度条（§5.1）：轨道 [VikiColors.primarySoft]，填充 [VikiColors.primary]，右侧跟随 `7/20` 数字。
 */
@Composable
fun VikiPillProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    countLabel: String? = null,
) {
    val dimens = MaterialTheme.vikiDimens
    val colors = MaterialTheme.vikiColors
    val safeProgress = progress.coerceIn(0f, 1f)
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dimens.space8),
    ) {
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .height(dimens.progressHeight)
                    .clip(RoundedCornerShape(dimens.progressHeight / 2))
                    .background(colors.primarySoft),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(safeProgress)
                        .clip(RoundedCornerShape(dimens.progressHeight / 2))
                        .background(colors.primary),
            )
        }
        if (countLabel != null) {
            Text(text = countLabel, style = MaterialTheme.vikiType.caption, color = colors.textSecondary)
        }
    }
}

/**
 * 四档调度条（§5.3）：等宽四钮「重来 / 困难 / 良好 / 简单」，底色浅红/浅灰/浅绿/浅蓝， * 每钮下方小字显示间隔。仅在「手动选择」评分方式下显示。
 *
 * @param ratings 固定为 Again / Hard / Good / Easy 四档，索引 0..3
 */
@Composable
fun VikiRatingBar(
    labels: List<String>,
    intervals: List<String>,
    onRate: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    require(labels.size == 4 && intervals.size == 4) { "VikiRatingBar 需要 4 个档位" }
    val colors = MaterialTheme.vikiColors
    val dimens = MaterialTheme.vikiDimens
    val backgrounds = listOf(colors.ratingAgain, colors.ratingHard, colors.ratingGood, colors.ratingEasy)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(dimens.space8),
    ) {
        labels.forEachIndexed { index, label ->
            RatingButton(
                label = label,
                hint = intervals[index],
                background = backgrounds[index],
                modifier = Modifier.weight(1f),
                onClick = { onRate(index) },
            )
        }
    }
}

@Composable
private fun RowScope.RatingButton(
    label: String,
    hint: String,
    background: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val dimens = MaterialTheme.vikiDimens
    val colors = MaterialTheme.vikiColors
    Surface(
        modifier =
            modifier
                .heightIn(min = dimens.touchMin)
                .clip(RoundedCornerShape(dimens.tagCorner))
                .clickable(onClick = onClick),
        shape = RoundedCornerShape(dimens.tagCorner),
        color = background,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = dimens.space8, horizontal = dimens.space4),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(text = label, style = MaterialTheme.vikiType.definition, color = colors.textPrimary, textAlign = TextAlign.Center)
            Text(text = hint, style = MaterialTheme.vikiType.ratingHint, color = colors.textSecondary, textAlign = TextAlign.Center)
        }
    }
}

// ---------------------------------------------------------------- 空闲守护（学习 / 小测）

/** 空闲阈值：30 秒没有触控就弹「还在学习吗？」（学习页同时停表，空转的这 30 秒不计入时长） */
const val VIKI_IDLE_TIMEOUT_MS = 30_000L

/** 空闲守护的触控时间戳：任何落在本页根容器内的触摸都会刷新，窗口模式里别处的触控不算 */
class VikiIdleTracker internal constructor(
    /** 每次触摸都回调一次：学习页用它同步 WordReport.lastTouch，好把「点喇叭」算成学习 */
    private val onTouch: (() -> Unit)? = null,
) {
    internal val last = AtomicLong(android.os.SystemClock.elapsedRealtime())

    fun bump() {
        last.set(android.os.SystemClock.elapsedRealtime())
    }

    /** 挂在学习 / 小测根容器上：Initial 阶段就能收到事件，子组件的点击同样会经过这里 */
    val modifier: Modifier =
        Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial)
                    bump()
                    onTouch?.invoke()
                }
            }
        }

    internal fun idleMs(): Long = android.os.SystemClock.elapsedRealtime() - last.get()
}

@Composable
fun rememberVikiIdleTracker(onTouch: (() -> Unit)? = null): VikiIdleTracker = androidx.compose.runtime.remember { VikiIdleTracker(onTouch) }

/**
 * 空闲判定：连续 [timeoutMs] 没有触控就回调一次，回调后自己停下，等 [enabled] 重新变 true 才有下一次。
 * 浮层弹出期间把 [enabled] 置 false，就不会重复触发。
 */
@Composable
fun VikiIdleWatch(
    tracker: VikiIdleTracker,
    enabled: Boolean,
    timeoutMs: Long = VIKI_IDLE_TIMEOUT_MS,
    onIdle: () -> Unit,
) {
    LaunchedEffect(enabled, timeoutMs) {
        if (!enabled) return@LaunchedEffect
        tracker.bump()
        while (true) {
            delay(500)
            if (tracker.idleMs() >= timeoutMs) {
                onIdle()
                break
            }
        }
    }
}

/**
 * 「还在学习吗？」浮层：只有两个出路，接着干或退出。
 * 不用确认式对话框，避免孩子连点「×」把它划掉继续挂机。
 *
 * @param verb 接着做的事情，学习页传「学」，小测传「做」
 */
@Composable
fun VikiIdleDialog(
    onContinue: () -> Unit,
    onQuit: () -> Unit,
    idleSeconds: Long = VIKI_IDLE_TIMEOUT_MS / 1000,
    verb: String = "学",
) {
    AlertDialog(
        onDismissRequest = { },
        title = { Text("还在学习吗？", style = MaterialTheme.vikiType.definition) },
        text = {
            Text(
                "已经有 $idleSeconds 秒没动了。接着${verb}就点「继续」，不想${verb}了就点「退出」。",
                style = MaterialTheme.vikiType.exampleCn,
                color = MaterialTheme.vikiColors.textSecondary,
            )
        },
        confirmButton = { VikiDialogPrimaryButton(text = "继续", onClick = onContinue) },
        dismissButton = { VikiDialogSecondaryButton(text = "退出", onClick = onQuit) },
    )
}
