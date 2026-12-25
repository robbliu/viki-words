// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words 通用组件（UI_SPEC v2.3 §6）。所有页面只从这里取组件，禁止在落地页里手搓样式。

package com.ichi2.anki.viki.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ichi2.anki.viki.VikiAudit
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicLong

// ------------------------------------------------------------------ 语义色调

/** 语义色组：底 / 边 / 字 / 深字。新页面要新色必须先写进 UI_SPEC §3，再在这里加一项。 */
enum class VikiTone { Neutral, Orange, Green, Yellow, Purple, Blue, Coral }

@Composable
fun VikiTone.bg(): Color {
    val c = MaterialTheme.vikiColors
    return when (this) {
        VikiTone.Neutral -> c.surface
        VikiTone.Orange -> c.highlight
        VikiTone.Green -> c.greenBg
        VikiTone.Yellow -> c.yellowBg
        VikiTone.Purple -> c.purpleBg
        VikiTone.Blue -> c.blueBg
        VikiTone.Coral -> c.coralBg
    }
}

@Composable
fun VikiTone.line(): Color {
    val c = MaterialTheme.vikiColors
    return when (this) {
        VikiTone.Neutral -> c.outline
        VikiTone.Orange -> c.outlineStrong
        VikiTone.Green -> c.greenBorder
        VikiTone.Yellow -> c.yellowBorder
        VikiTone.Purple -> c.purpleBorder
        VikiTone.Blue -> c.blueBorder
        VikiTone.Coral -> c.coralBorder
    }
}

@Composable
fun VikiTone.fg(): Color {
    val c = MaterialTheme.vikiColors
    return when (this) {
        VikiTone.Neutral -> c.textSecondary
        VikiTone.Orange -> c.primaryDark
        VikiTone.Green -> c.green
        VikiTone.Yellow -> c.yellow
        VikiTone.Purple -> c.purple
        VikiTone.Blue -> c.blue
        VikiTone.Coral -> c.coral
    }
}

@Composable
fun VikiTone.fgDark(): Color {
    val c = MaterialTheme.vikiColors
    return when (this) {
        VikiTone.Neutral -> c.textPrimary
        VikiTone.Orange -> c.primaryDark
        VikiTone.Green -> c.greenDark
        VikiTone.Yellow -> c.yellowDark
        VikiTone.Purple -> c.purpleDark
        VikiTone.Blue -> c.blueDark
        VikiTone.Coral -> c.coralDark
    }
}

// ------------------------------------------------------------------ 卡片

/**
 * 白卡（§6.1）：白底 + 1.8dp 描边 + 24 圆角 + 双层阴影（近层 `0 5dp 0` 制造「厚纸片」）。
 * 语义卡传 [tone]，当前/选中态传 [selected]（描边换 `#FFC79E`）。
 */
@Composable
fun VikiCard(
    modifier: Modifier = Modifier,
    tone: VikiTone = VikiTone.Neutral,
    selected: Boolean = false,
    corner: Dp = MaterialTheme.vikiDimens.cardCorner,
    contentPaddingH: Dp = MaterialTheme.vikiDimens.cardPaddingH,
    contentPaddingV: Dp = MaterialTheme.vikiDimens.cardPadding,
    /** 设计稿上个别卡有专属底色（今日目标 `#FFEFE0`），传它就按稿走 */
    fillOverride: Color? = null,
    borderOverride: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    val shape = RoundedCornerShape(corner)
    val fill = fillOverride ?: if (tone == VikiTone.Neutral) c.surface else tone.bg()
    val border = borderOverride ?: if (selected) c.outlineStrong else tone.line()
    // v3.0 轻质感卡片：1dp 低对比描边 + 柔和环境阴影，去掉实色「厚纸片」近层。
    val bw = if (selected) 1.4.dp else (if (tone == VikiTone.Neutral && borderOverride == null) 0.8.dp else d.border)
    Box(
        modifier = modifier.fillMaxWidth(),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .shadow(5.dp, shape, clip = false, ambientColor = c.shadowSoft, spotColor = c.shadowSoft)
                .clip(shape)
                .background(fill)
                .then(if (bw > 0.dp) Modifier.border(BorderStroke(bw, border), shape) else Modifier)
                .then(
                    if (onClick != null) {
                        Modifier.clickable {
                            VikiAudit.click("card")
                            onClick()
                        }
                    } else {
                        Modifier
                    },
                ).padding(horizontal = contentPaddingH, vertical = contentPaddingV),
        ) {
            Column(content = content)
        }
    }
}

// ------------------------------------------------------------------ 按钮

/**
 * 主按钮（§6.2）：高 74、胶囊、上橙渐变、白字 24/800、下沿 `0 5.5dp 0 #E0631F`。
 * 按下时整体下压 3dp、阴影同步变薄——「可按下来的厚纸片」。
 * 每屏只允许一个主按钮。
 */
@Composable
fun VikiPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    height: Dp = MaterialTheme.vikiDimens.primaryButtonHeight,
) {
    val c = MaterialTheme.vikiColors
    val shape = RoundedCornerShape(99.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // v3.0：取消 5.5dp 实色鞋底，改 2dp 柔和同色投影 + 按下轻微下沉。
    val sink = if (pressed && enabled) 1.dp else 0.dp
    Box(modifier.fillMaxWidth().padding(bottom = 2.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .offset(y = sink)
                .shadow(
                    6.dp,
                    shape,
                    clip = false,
                    ambientColor = c.primaryDark.copy(alpha = 0.28f),
                    spotColor = c.primaryDark.copy(alpha = 0.28f),
                ).clip(shape)
                .background(
                    if (enabled) {
                        Brush.verticalGradient(listOf(c.primaryLight, c.primary))
                    } else {
                        Brush.verticalGradient(listOf(c.neutralSoft, c.neutralMid))
                    },
                ).clickable(interactionSource = interaction, indication = null, enabled = enabled) {
                    if (enabled) VikiAudit.click("primary:${text.replace('\n', ' ').take(40)}")
                    if (enabled) onClick()
                },
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (icon != null) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = if (enabled) Color.White else c.textTertiary,
                        modifier = Modifier.size(24.dp),
                    )
                }
                if (text.contains('\n')) {
                    // 显式两行主按钮（如「下一组」/「还剩 9 个词」）：主次两行都完整展示，不截字
                    val lines = text.split('\n', limit = 2)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = lines[0],
                            style = MaterialTheme.vikiType.t20.copy(fontWeight = FontWeight.ExtraBold),
                            color = if (enabled) Color.White else c.textTertiary,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = lines[1],
                            style = MaterialTheme.vikiType.t135.copy(fontWeight = FontWeight.Bold),
                            color = if (enabled) Color.White.copy(alpha = 0.92f) else c.textTertiary,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    Text(
                        text = text,
                        // 2026-12-12：结算页「继续下一组 · 还剩 N 个词」被省略号吃掉。按钮宽度固定（主位 1.15），
                        // 动态文案一律按字数降一档字号，宁可小一号也不截字（长文案本身也应在设计上收短）。
                        style =
                            when {
                                text.length <= 8 -> MaterialTheme.vikiType.button
                                text.length <= 12 -> MaterialTheme.vikiType.t20.copy(fontWeight = FontWeight.ExtraBold)
                                else -> MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.ExtraBold)
                            },
                        color = if (enabled) Color.White else c.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** 次按钮（§6.2 次档）：白底 + 描边 + 棕字，高 64；与主按钮并排时它是「另一条路」。 */
@Composable
fun VikiSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = MaterialTheme.vikiDimens.secondaryButtonHeight,
) {
    val c = MaterialTheme.vikiColors
    val shape = RoundedCornerShape(99.dp)
    // v3.0 次按钮：扁平浅底 + 1dp 细边，不再套一层厚纸片硬阴影
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(height)
                .clip(shape)
                .background(c.neutralSoft.copy(alpha = 0.55f))
                .border(BorderStroke(1.dp, c.outline), shape)
                .clickable(enabled = enabled) {
                    if (enabled) {
                        VikiAudit.click("secondary:${text.take(40)}")
                        onClick()
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.ExtraBold),
            color = if (enabled) c.textSecondary else c.textQuaternary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 页面底部的「练习入口条」（§6.2.1）：主按钮 + 次按钮并排，**两枚同高**（都取 primaryButtonHeight，
 * 次按钮不再用 64dp 的默认档，否则底边会差 12dp 形成「长短腿」）。
 *
 * 错题本、我的词本这类「同一批词、两条练法」的页面必须用它，禁止各页自己拼「满宽主按钮 + 文字链」或
 * 「主次按钮 weight 组合」——同一组操作只允许一种呈现（§10 第 14 条）。
 */
@Composable
fun VikiPracticeActionBar(
    primaryText: String,
    onPrimary: () -> Unit,
    secondaryText: String,
    onSecondary: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val buttonHeight = MaterialTheme.vikiDimens.primaryButtonHeight
    Row(
        modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VikiPrimaryButton(
            text = primaryText,
            onClick = onPrimary,
            enabled = enabled,
            height = buttonHeight,
            modifier = Modifier.weight(1.15f),
        )
        VikiSecondaryButton(
            text = secondaryText,
            onClick = onSecondary,
            enabled = enabled,
            height = buttonHeight,
            modifier = Modifier.weight(1f),
        )
    }
}

/** 工具条里的小按钮（高 54）：只许用在「页内工具条」场景（如词书详情的两格），不要当页面底部动作条用。 */
@Composable
fun VikiCompactButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
) {
    val c = MaterialTheme.vikiColors
    val shape = RoundedCornerShape(99.dp)
    Box(modifier.height(MaterialTheme.vikiDimens.compactButtonHeight)) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(shape)
                .background(
                    if (primary) {
                        Brush.verticalGradient(
                            listOf(c.primaryLight, c.primary),
                        )
                    } else {
                        Brush.verticalGradient(listOf(c.neutralSoft.copy(alpha = 0.55f), c.neutralSoft.copy(alpha = 0.55f)))
                    },
                ).border(BorderStroke(1.dp, if (primary) Color.Transparent else c.outline), shape)
                .clickable(enabled = enabled) {
                    if (enabled) {
                        VikiAudit.click("compact:${text.take(40)}")
                        onClick()
                    }
                }.padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.Bold),
                color =
                    when {
                        !enabled -> c.textQuaternary
                        primary -> Color.White
                        else -> c.textSecondary
                    },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ------------------------------------------------------------------ 胶囊 / chip / tag

/** 状态胶囊（§6.3，不可点）：高 44，白底 + 描边，左图标 22。用于「连续 6 天」「在学 2 本」。
 *
 * `bgOverride` / `lineOverride` / `fgOverride` 供「跟字标走」的场合覆盖配色
 * （首页页头的「达标 N 天」用米白卡面 + 卡框棕，见 UI_SPEC 附录 O）。
 */
@Composable
fun VikiPill(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tone: VikiTone = VikiTone.Neutral,
    bgOverride: Color? = null,
    lineOverride: Color? = null,
    fgOverride: Color? = null,
    heightOverride: Dp? = null,
) {
    val c = MaterialTheme.vikiColors
    val shape = RoundedCornerShape(99.dp)
    Row(
        modifier =
            modifier
                .height(heightOverride ?: MaterialTheme.vikiDimens.pillHeight)
                .clip(shape)
                .background(bgOverride ?: c.surface)
                .border(BorderStroke(1.dp, lineOverride ?: if (tone == VikiTone.Neutral) c.outline else tone.line()), shape)
                .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fgOverride ?: tone.fg(), modifier = Modifier.size(22.dp))
        }
        Text(text, style = MaterialTheme.vikiType.pill, color = fgOverride ?: c.textPrimary, maxLines = 1)
    }
}

/** 可点筛选 chip（§6.3）：高 46，选中橙渐变白字，未选白底棕字。 */
@Composable
fun VikiChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.vikiColors
    val shape = RoundedCornerShape(99.dp)
    Box(
        modifier =
            modifier
                .height(MaterialTheme.vikiDimens.chipHeight)
                .clip(shape)
                .background(
                    if (selected) {
                        Brush.verticalGradient(
                            listOf(c.primaryLight, c.primary),
                        )
                    } else {
                        Brush.verticalGradient(listOf(c.surface, c.surface))
                    },
                ).border(BorderStroke(MaterialTheme.vikiDimens.borderThin, if (selected) Color.Transparent else c.outline), shape)
                .clickable {
                    VikiAudit.click("chip:${text.take(40)}")
                    onClick()
                }.padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.Bold),
            color = if (selected) Color.White else c.textSecondary,
            maxLines = 1,
        )
    }
}

/** 标签（§6.4）：高 30，语义底 + 同色边 + 12/800 字。中性档按 v15 稿是米底无边 */
@Composable
fun VikiTag(
    text: String,
    tone: VikiTone = VikiTone.Orange,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.vikiColors
    val neutral = tone == VikiTone.Neutral
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier =
            modifier
                .height(MaterialTheme.vikiDimens.tagHeight)
                .clip(shape)
                .background(if (neutral) c.track else tone.bg())
                .then(if (neutral) Modifier else Modifier.border(BorderStroke(1.dp, tone.line()), shape))
                .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.vikiType.tag,
            color = if (neutral) c.textSecondary else tone.fgDark(),
            maxLines = 1,
        )
    }
}

/** 贴纸圆底图标（§6.5）：直径 [size]，白底 + 语义边，图标 [iconSize] 语义色。 */
@Composable
fun VikiStickerIcon(
    icon: ImageVector,
    tone: VikiTone,
    size: Dp = 48.dp,
    iconSize: Dp = 26.dp,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
) {
    val c = MaterialTheme.vikiColors
    Box(
        modifier =
            modifier
                .size(size)
                .clip(RoundedCornerShape(99.dp))
                .background(if (filled) (if (tone == VikiTone.Neutral) c.surface else tone.bg()) else Color.Transparent)
                .border(BorderStroke(1.dp, if (tone == VikiTone.Neutral) c.outline else tone.line()), RoundedCornerShape(99.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tone.fg(), modifier = Modifier.size(iconSize))
    }
}

/**
 * 彩色实心插画图标（ref-01 首页三入口用）：直接画位图，**不染色**。
 * 首页三枚是彩色插画，不能用 Icon + tint（会被染成单色），所以走 painterResource。
 */
@Composable
fun VikiArtIcon(
    res: Int,
    size: Dp = 40.dp,
    modifier: Modifier = Modifier,
) {
    Image(
        painter = painterResource(res),
        contentDescription = null,
        modifier = modifier.size(size),
    )
}

// ------------------------------------------------------------------ 搜索框

/** 搜索框（§6.7）：高 58、白底、18 圆角、左放大镜、占位字 16。 */
@Composable
fun VikiSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onClear: (() -> Unit)? = null,
) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    val shape = RoundedCornerShape(d.smallCorner)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(d.inputHeight)
                .clip(shape)
                .background(c.surface)
                .border(BorderStroke(d.borderThin, if (value.isNotEmpty()) c.outlineStrong else c.outline), shape)
                .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(VikiIcons.search, contentDescription = null, tint = c.textQuaternary, modifier = Modifier.size(24.dp))
        // 文本/占位要跟放大镜一条水平中线：输入框本身只有一行高，撑满 58dp 后文字会贴顶，
        // 所以外层 Box 负责居中，输入区自己撑满整块（别再在外层套 pointerInput 抢点击——
        // 外层消费掉 tap 后，第三方输入法（如微信输入法）拿不到一次真正的点按，键盘弹不出来）。
        val focusRequester = remember { FocusRequester() }
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            contentAlignment = Alignment.CenterStart,
        ) {
            androidx.compose.foundation.text.BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                // 微信输入法等第三方 IME 需要明确的输入类型与动作，否则只是拿到焦点不弹候选条
                // （2026-12-07：配合 Activity 的 adjustResize 一起修）
                keyboardOptions =
                    androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Text,
                        imeAction = androidx.compose.ui.text.input.ImeAction.Search,
                    ),
                textStyle = MaterialTheme.vikiType.t16.copy(color = c.textPrimary),
                cursorBrush =
                    androidx.compose.ui.graphics
                        .SolidColor(c.primary),
                // 2026-12-14 真机：输入框撑满 58dp 高度时，光标跟着拉满整块、末端还伸出框沿，
                // 看上去是一滴橙色水滴落在输入框下面。改成只占一行高（由外层 Box 垂直居中）。
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                decorationBox = { inner ->
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) {
                            Text(placeholder, style = MaterialTheme.vikiType.t16, color = c.textQuaternary, maxLines = 1)
                        }
                        inner()
                    }
                },
            )
        }
        if (value.isNotEmpty() && onClear != null) {
            Box(Modifier.size(30.dp).clip(RoundedCornerShape(99.dp)).clickable(onClick = onClear), contentAlignment = Alignment.Center) {
                Icon(VikiIcons.close, contentDescription = "清空", tint = c.textTertiary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

// ------------------------------------------------------------------ 页头 / 分组标题

/**
 * 二级页统一页头（§7.2，2026-12-07 统一口径）：
 * 第一行「44dp 返回圆钮 + 标题 22/800」，行高 ≥76dp（44 圆 + 上下各 16）；
 * 副标另起一行：B2 13.5 + text-2 + 距标题 2dp，**不限行数**——原来塞在标题右侧、
 * 只有 250dp 可用宽、还带 maxLines=1，长说明会被省略号吃掉，各页只好自己另起一行，
 * 于是长出 15sp / text-3 / 24dp 各种野值。
 * 页面在页头前统一留 8dp；页头与下方内容之间用 9dp（cardGap），由调用方保证。
 */
@Composable
fun VikiPageHeader(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // v15：返回是 44dp 圆形图标按钮（白底细橙边），不再是「‹ 返回」文字
            // 触控区按规范放大到 56dp，视觉圆仍 44dp（版式自检 L1）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(56.dp).clickable(onClick = onBack),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(c.surface)
                            .border(BorderStroke(1.dp, c.outlineStrong.copy(alpha = 0.45f)), CircleShape),
                ) {
                    Icon(VikiIcons.back, contentDescription = "返回", tint = c.primaryDark, modifier = Modifier.size(22.dp))
                }
            }
            Spacer(Modifier.width(14.dp))
            Text(
                title,
                style = MaterialTheme.vikiType.t24,
                color = c.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            trailing?.invoke(this)
            Spacer(Modifier.width(d.space4))
        }
        if (!subtitle.isNullOrBlank()) {
            Text(
                subtitle,
                style = MaterialTheme.vikiType.t135,
                color = c.textSecondary,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/** 分组标题（§4 H4）：20/800，右边可挂一行说明。 */
@Composable
fun VikiSectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
) {
    val c = MaterialTheme.vikiColors
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.vikiType.t20, color = c.textPrimary, modifier = Modifier.weight(1f).alignByBaseline())
        if (trailing != null) {
            Text(
                trailing,
                style = MaterialTheme.vikiType.t135,
                color = c.textTertiary,
                modifier = Modifier.alignByBaseline(),
            )
        }
    }
}

// ------------------------------------------------------------------ 进度

/** 线性进度（§6.6）：高 11 胶囊，轨道浅棕、填充橙渐变。 */
@Composable
fun VikiPillProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    countLabel: String? = null,
) {
    val c = MaterialTheme.vikiColors
    val h = MaterialTheme.vikiDimens.progressHeight
    val safe = progress.coerceIn(0f, 1f)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier
                .weight(1f)
                .height(h)
                .clip(RoundedCornerShape(99.dp))
                .background(c.track),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(safe)
                    .height(h)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Brush.horizontalGradient(listOf(c.primaryLight, c.primary))),
            )
        }
        if (countLabel != null) Text(countLabel, style = MaterialTheme.vikiType.t12, color = c.textTertiary)
    }
}

/** 环形指示（§6.6）：size 直径、stroke 环宽，中心内容自定义。 */
@Composable
fun VikiRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 146.dp,
    stroke: Dp = 14.dp,
    color: Color? = null,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val c = MaterialTheme.vikiColors
    val ringColor = color ?: c.primary
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = stroke.toPx()
            val inset = sw / 2
            val arcSize = Size(this.size.width - sw, this.size.height - sw)
            drawArc(
                color = c.track,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = sw, cap = StrokeCap.Round),
            )
            val sweep = 360f * progress.coerceIn(0f, 1f)
            if (sweep > 0f) {
                drawArc(
                    brush = Brush.sweepGradient(listOf(ringColor.copy(alpha = 0.85f), ringColor)),
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = sw, cap = StrokeCap.Round),
                )
            }
        }
        content()
    }
}

// ------------------------------------------------------------------ 底部导航

/**
 * tab 图标：**ref-01 的「填充 + 描边」两层画法**（`VikiTabGlyph`），选中只换颜色不换图形。
 * ref-01 底栏不是纯色块：书/柱状图/齿轮都是浅色填充压一道深色描边，房子是纯橙 + 浅色门。
 * v15 稿的细线描边与 ref-01 不是一套，首页 01 页以 ref-01 为准。
 */
@Composable
fun VikiTabIcon(
    glyph: VikiTabGlyph,
    selected: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
) {
    val c = MaterialTheme.vikiColors
    val fillColor = if (selected) c.primary else c.outline
    val lineColor = if (selected) c.primaryDark else c.textTertiary
    Box(modifier.size(size)) {
        Icon(glyph.fill, contentDescription = null, tint = fillColor, modifier = Modifier.fillMaxSize())
        glyph.door?.let { Icon(it, contentDescription = null, tint = c.surface, modifier = Modifier.fillMaxSize()) }
        glyph.line?.let { Icon(it, contentDescription = null, tint = lineColor, modifier = Modifier.fillMaxSize()) }
        glyph.detail?.let { Icon(it, contentDescription = null, tint = lineColor, modifier = Modifier.fillMaxSize()) }
    }
}

/**
 * 首页入口 / 词本入口的双色图标（2026-12-08 用户选定「实心 + 深描边」）。
 * 叠画顺序：fill 主色 → detail 白细节 → line 深描边。白细节必须在描边之下，否则边缘会被描边切掉。
 */
@Composable
fun VikiGlyphIcon(
    glyph: VikiTabGlyph,
    tone: VikiTone,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    val c = MaterialTheme.vikiColors
    // v3.0 图标统一：所有入口图标统一「淡语义色圆角底托 + 双色三层矢量图标」，
    // 不再用 100% 高饱和实心方块，和底部导航线性图标的冲突感也一并收敛。
    val fillColor = if (tone == VikiTone.Orange) c.primary else tone.fg()
    val lineColor = if (tone == VikiTone.Orange) c.primaryDark else tone.fgDark()
    val glyphSize = size * 0.62f
    Box(
        modifier = modifier.size(size).clip(RoundedCornerShape(12.dp)).background(tone.bg()),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(glyphSize)) {
            Icon(glyph.fill, contentDescription = null, tint = fillColor, modifier = Modifier.fillMaxSize())
            glyph.detail?.let {
                Icon(it, contentDescription = null, tint = c.surface, modifier = Modifier.fillMaxSize())
            }
            glyph.line?.let {
                Icon(it, contentDescription = null, tint = lineColor, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

/** 底部导航（§6.8）：高 76、白底 + 上边线、4 项均分、图标 26 + 字 15。 */
@Composable
fun VikiBottomBar(
    selected: VikiTab,
    onSelect: (VikiTab) -> Unit,
) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    Column(
        Modifier
            .fillMaxWidth()
            .background(c.surface)
            .navigationBarsPadding(),
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.outline))
        Row(
            Modifier.fillMaxWidth().height(d.navHeight),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VikiTab.entries.forEach { tab ->
                val isSelected = tab == selected
                val tint = if (isSelected) c.primary else c.textTertiary
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = d.touchMin)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                VikiAudit.click("nav:${tab.name}")
                                onSelect(tab)
                            },
                ) {
                    VikiTabIcon(tab.glyph, isSelected, Modifier.size(26.dp))
                    Spacer(Modifier.height(3.dp))
                    Text(
                        tab.label,
                        style =
                            MaterialTheme.vikiType.t16.copy(fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Normal),
                        color = tint,
                    )
                }
            }
        }
    }
}

/**
 * 宽屏左侧竖排导航（t15 平板稿）：宽 92、白底 + 右边线、图标 26 + 字 12.5 竖排，
 * 选中项浅橙底胶囊。横屏/平板时替换底部 tab，内容区从它右侧开始。
 */
@Composable
fun VikiSideRail(
    selected: VikiTab,
    onSelect: (VikiTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.vikiColors
    Column(
        modifier =
            modifier
                .width(92.dp)
                .fillMaxHeight()
                .background(c.surface)
                .statusBarsPadding()
                .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Spacer(Modifier.height(10.dp))
        VikiTab.entries.forEach { tab ->
            val isSelected = tab == selected
            val tint = if (isSelected) c.primary else c.textTertiary
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier =
                    Modifier
                        .width(68.dp)
                        .height(64.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (isSelected) c.primarySoft.copy(alpha = 0.5f) else Color.Transparent)
                        .clickable {
                            VikiAudit.click("nav:${tab.name}")
                            onSelect(tab)
                        },
            ) {
                VikiTabIcon(tab.glyph, isSelected, Modifier.size(26.dp))
                Spacer(Modifier.height(3.dp))
                Text(
                    tab.label,
                    style =
                        MaterialTheme.vikiType.t12.copy(fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Normal),
                    color = tint,
                )
            }
        }
    }
}

/**
 * 自适应外壳：宽屏（横屏 / 平板 ≥840dp）左侧竖排 rail、无底部 tab；
 * 窄屏保持底部 tab。content 拿到 padding 与是否宽屏。
 */
@Composable
fun VikiAdaptiveScaffold(
    selected: VikiTab,
    onTab: (VikiTab) -> Unit,
    content: @Composable (PaddingValues, Boolean) -> Unit,
) {
    val c = MaterialTheme.vikiColors
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp
        Row(Modifier.fillMaxSize()) {
            if (wide) {
                VikiSideRail(selected = selected, onSelect = onTab)
            }
            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = c.background,
                bottomBar = { if (!wide) VikiBottomBar(selected = selected, onSelect = onTab) },
            ) { padding ->
                content(padding, wide)
            }
        }
    }
}

// ------------------------------------------------------------------ 空态 / 弹层

/** 空态（§6.10）：96 图标 + 主文案 16/700 + 说明 + 一个可点胶囊。 */
@Composable
fun VikiEmptyState(
    icon: ImageVector,
    title: String,
    desc: String,
    modifier: Modifier = Modifier,
    tone: VikiTone = VikiTone.Orange,
    action: (@Composable () -> Unit)? = null,
) {
    val c = MaterialTheme.vikiColors
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(120.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(tone.bg()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tone.fg(), modifier = Modifier.size(56.dp))
        }
        Text(title, style = MaterialTheme.vikiType.t18, color = c.textPrimary, textAlign = TextAlign.Center)
        Text(desc, style = MaterialTheme.vikiType.t135, color = c.textTertiary, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(4.dp))
            action()
        }
    }
}

/**
 * 搜索空态（§9.11）：中间 120dp 浅橙圆 + 放大镜 + 「没找到「x」」+ 说明 + 清空搜索胶囊。
 */
@Composable
fun VikiSearchEmpty(
    query: String,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.vikiColors
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(120.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(c.primarySoft.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(VikiIcons.search, contentDescription = null, tint = c.primary, modifier = Modifier.size(56.dp))
        }
        // v15：空态只留一段主文案 + 一个次级操作，不再堆三行提示
        Text("没找到「$query」", style = MaterialTheme.vikiType.t20, color = c.textPrimary, textAlign = TextAlign.Center)
        Text(
            "换个写法试试，或者只搜中文",
            style = MaterialTheme.vikiType.t135,
            color = c.textTertiary,
            textAlign = TextAlign.Center,
        )
        // 次级操作走文字链接，不占一个带框按钮的分量；触控仍按 44dp 兜住
        Box(
            Modifier
                .height(44.dp)
                .clip(RoundedCornerShape(99.dp))
                .clickable(onClick = onClear)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("清空搜索", style = MaterialTheme.vikiType.pill, color = c.primaryDark)
        }
    }
}

/**
 * 居中弹层外框（§6.9）：24 圆角、白卡、遮罩 45%，宽度用 [widthFraction] 控制。
 * 单选、确认、奖励三种都套这个框，不要再直接用 AlertDialog 默认样式。
 */
@Composable
fun VikiDialogCard(
    onDismissRequest: () -> Unit = {},
    dismissible: Boolean = true,
    widthFraction: Float = 0.82f,
    /** v15：文字型弹层（退出确认）内容左对齐；徽章等展示型保持居中 */
    alignStart: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    val shape = RoundedCornerShape(26.dp)
    Dialog(
        onDismissRequest = { if (dismissible) onDismissRequest() },
        properties =
            DialogProperties(
                dismissOnBackPress = dismissible,
                dismissOnClickOutside = dismissible,
                // 平台默认宽度只有屏宽 ~65%，而 Dialog 窗口并不随内容居中，
                // 实测卡片会整体偏左（还在学习吗？弹层）。改成全屏窗口 + 自己按比例居中。
                usePlatformDefaultWidth = false,
            ),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.layout.BoxWithConstraints(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                val w = maxWidth * widthFraction
                // v3.0：弹层卡片去掉米色厚底，柔和环境阴影 + 1dp 暖灰描边
                Box(Modifier.width(w)) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .shadow(14.dp, shape, clip = false, ambientColor = c.shadowSoft, spotColor = c.shadowSoft)
                            .clip(shape)
                            .background(c.surface)
                            .border(BorderStroke(d.borderThin, c.outline), shape)
                            .padding(horizontal = 22.dp, vertical = 22.dp),
                    ) {
                        Column(
                            horizontalAlignment = if (alignStart) Alignment.Start else Alignment.CenterHorizontally,
                            content = content,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 弹层里的全宽按钮（v15）：高 56dp 胶囊，下沿一层实色厚边。
 * [primary] = true 橙渐变白字；false 白底细橙边深字。弹层里一律全宽、上下排列。
 *
 * 2026-12-09 批 2：高度 52dp → 56dp。52 是规范外的高度（§附录 D 触控短边 ≥56），
 * 而弹层按钮全宽、高度是唯一短边，12 屏自检里 dialog_pick / dialog_exit 报的就是它。
 */
@Composable
fun VikiDialogButton(
    text: String,
    onClick: () -> Unit,
    primary: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.vikiColors
    val shape = RoundedCornerShape(99.dp)
    // v3.0：弹层按钮也去厚底；主按钮橙渐变，次按钮浅暖底细边
    Box(Modifier.fillMaxWidth().then(modifier).height(56.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(shape)
                .background(
                    if (primary) {
                        Brush.verticalGradient(listOf(c.primaryLight, c.primary))
                    } else {
                        Brush.verticalGradient(listOf(c.neutralSoft.copy(alpha = 0.55f), c.neutralSoft.copy(alpha = 0.55f)))
                    },
                ).then(if (primary) Modifier else Modifier.border(BorderStroke(1.dp, c.outline), shape))
                .clickable {
                    VikiAudit.click("dialog:${text.take(40)}")
                    onClick()
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text,
                style = MaterialTheme.vikiType.t18,
                color = if (primary) Color.White else c.textPrimary,
            )
        }
    }
}

/**
 * 贴底 sheet 的圆角（§6.9）：只有上圆角 24，全站 sheet 共用这一个值。
 *
 * 必须显式传给 Material3 的 `ModalBottomSheet(shape = ...)`：它的默认值是
 * `MaterialTheme.shapes.extraLarge`，而本站把 extraLarge 定义成 99dp（胶囊，给按钮用），
 * 不传就会得到一个顶角接近半圆的「巨大圆角」弹层。
 */
val VikiSheetShape: RoundedCornerShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

/**
 * 贴底 sheet 外框（§6.9）：上圆角 24、暖米白底（`sheetBg` #FFFBF4，与纯白卡片区分）。
 *
 * [showHandle] / [showOutline]：设计稿 v15-sheet-book 的选词本浮层没有抓手、没有描边，
 * 那两处由调用方关掉；其余 sheet 沿用默认（有抓手、有描边）。
 */
@Composable
fun VikiBottomSheet(
    onDismissRequest: () -> Unit,
    showHandle: Boolean = true,
    showOutline: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = MaterialTheme.vikiColors
    val shape = VikiSheetShape
    Dialog(onDismissRequest = onDismissRequest, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(c.sheetBg)
                    .then(
                        if (showOutline) {
                            Modifier.border(BorderStroke(1.dp, c.outline), shape)
                        } else {
                            Modifier
                        },
                    ).navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                Column {
                    if (showHandle) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier
                                    .width(56.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(c.neutralMid),
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    content()
                }
            }
        }
    }
}

// ------------------------------------------------------------------ 数据小件

/** 三列统计里的一列：数字 26/800 + 说明 13.5。 */
@Composable
fun VikiStatColumn(
    value: String,
    label: String,
    tone: VikiTone = VikiTone.Neutral,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.vikiColors
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value, style = MaterialTheme.vikiType.t24, color = tone.fgDark())
        Text(label, style = MaterialTheme.vikiType.t12, color = c.textSecondary)
    }
}

/** 四档调度条（§A.1）：等宽四钮「重来 / 困难 / 良好 / 简单」，下方间隔小字。 */
@Composable
fun VikiRatingBar(
    labels: List<String>,
    intervals: List<String>,
    onRate: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    require(labels.size == 4 && intervals.size == 4) { "VikiRatingBar 需要 4 个档位" }
    val c = MaterialTheme.vikiColors
    val backgrounds = listOf(c.ratingAgain, c.ratingHard, c.ratingGood, c.ratingEasy)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { index, label ->
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = MaterialTheme.vikiDimens.touchMin)
                        .clip(RoundedCornerShape(18.dp))
                        .background(backgrounds[index])
                        .clickable {
                            VikiAudit.click("rating:${labels[index]}")
                            onRate(index)
                        }.padding(vertical = 8.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(label, style = MaterialTheme.vikiType.t18, color = c.textPrimary, textAlign = TextAlign.Center, maxLines = 1)
                Text(
                    intervals[index],
                    style = MaterialTheme.vikiType.t12,
                    color = c.textSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 空闲守护（学习 / 小测）

/** 空闲阈值：60 秒没有触控就弹「还在学习吗？」（学习页同时停表，空转的这 60 秒不计入时长） */
const val VIKI_IDLE_TIMEOUT_MS = 60_000L

/** 空闲守护的触控时间戳：任何落在本页根容器内的触摸都会刷新，窗口模式里别处的触控不算 */
class VikiIdleTracker internal constructor(
    private val onTouch: (() -> Unit)? = null,
) {
    internal val last = AtomicLong(android.os.SystemClock.elapsedRealtime())

    fun bump() {
        last.set(android.os.SystemClock.elapsedRealtime())
    }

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

/** 「还在学习吗？」浮层：只有两个出路，接着干或退出，点遮罩不可关。 */
@Composable
fun VikiIdleDialog(
    onContinue: () -> Unit,
    onQuit: () -> Unit,
    idleSeconds: Long = VIKI_IDLE_TIMEOUT_MS / 1000,
    verb: String = "学",
) {
    val c = MaterialTheme.vikiColors
    VikiDialogCard(dismissible = false, widthFraction = 0.82f) {
        Text("还在学习吗？", style = MaterialTheme.vikiType.t20, color = c.textPrimary)
        Spacer(Modifier.height(8.dp))
        Text(
            "已经有 $idleSeconds 秒没动了。接着${verb}就点「继续」，不想${verb}了就点「退出」。",
            style = MaterialTheme.vikiType.t16,
            color = c.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        VikiDialogButton("继续", onContinue)
        Spacer(Modifier.height(10.dp))
        VikiDialogButton("退出", onQuit, primary = false)
    }
}

/**
 * 「还在学习吗？」页内浮层（2026-12-14 真机 P0）。
 *
 * 原来的 [VikiIdleDialog] 用 Dialog 独立窗口，真机上点「继续」无效、弹窗立刻回来（同屏点「退出」正常）。
 * 页内浮层的触控与页面同一条通道，点「继续」既能关掉浮层，也会把空闲计时一起推到当下，
 * 不会再出现「关掉又弹回来」。视觉沿用同一张白卡（26 圆角 + 米色厚底 + 双胶囊按钮）。
 */
@Composable
fun VikiIdleOverlay(
    onContinue: () -> Unit,
    onQuit: () -> Unit,
    idleSeconds: Long = VIKI_IDLE_TIMEOUT_MS / 1000,
    verb: String = "学",
) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f)),
        contentAlignment = Alignment.Center,
    ) {
        // 遮罩吃掉落在页面上的触控（点遮罩不可关，也不许穿透到底下的按钮）。
        // 不能用 pointerInput 在 Main 阶段 consume：父节点 consume 会让按钮自己的
        // tap 检测判定成「取消」，实测两个按钮都点不动。改为垫一层吃点击的透明板，
        // 卡片在它之后绘制/命中，按钮优先级更高。
        Box(
            Modifier
                .matchParentSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        )
        androidx.compose.foundation.layout.BoxWithConstraints(
            Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            val w = maxWidth * 0.82f
            Box(Modifier.width(w)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .shadow(16.dp, shape, clip = false, ambientColor = c.shadowSoft, spotColor = c.shadowSoft)
                        .clip(shape)
                        .background(c.surface)
                        .border(BorderStroke(d.borderThin, c.outline), shape)
                        .padding(horizontal = 22.dp, vertical = 22.dp),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("还在学习吗？", style = MaterialTheme.vikiType.t20, color = c.textPrimary)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "已经有 $idleSeconds 秒没动了。接着${verb}就点「继续」，不想${verb}了就点「退出」。",
                            style = MaterialTheme.vikiType.t16,
                            color = c.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(18.dp))
                        VikiDialogButton("继续", onContinue)
                        Spacer(Modifier.height(10.dp))
                        VikiDialogButton("退出", onQuit, primary = false)
                    }
                }
            }
        }
    }
}

/** 确认型弹层（§6.9）：标题 + 说明 + 主按钮在上、次按钮在下的叠放。 */
@Composable
fun VikiConfirmDialog(
    title: String,
    message: String,
    primaryText: String,
    secondaryText: String,
    onPrimary: () -> Unit,
    onSecondary: () -> Unit,
    dismissible: Boolean = true,
    onDismiss: () -> Unit = {},
) {
    val c = MaterialTheme.vikiColors
    VikiDialogCard(onDismissRequest = onDismiss, dismissible = dismissible, widthFraction = 0.82f) {
        Text(title, style = MaterialTheme.vikiType.t20, color = c.textPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text(message, style = MaterialTheme.vikiType.t16, color = c.textSecondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        VikiDialogButton(primaryText, onPrimary)
        Spacer(Modifier.height(10.dp))
        VikiDialogButton(secondaryText, onSecondary, primary = false)
    }
}

/** 统一的列表分隔细线（1.2dp），比 Divider 更浅，不抢卡结构。 */
@Composable
fun VikiHairLine(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.vikiColors.outline.copy(alpha = 0.7f)))
}

/** 卡内一行「标签 + 内容」，用于背面的词形 / 常搭配 / 易混。 */
@Composable
fun VikiMiniField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.vikiColors
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.vikiType.t12, color = c.textQuaternary, modifier = Modifier.width(44.dp).alignByBaseline())
        Text(value, style = MaterialTheme.vikiType.t135, color = Color(0xFF7A5F4C), modifier = Modifier.alignByBaseline())
    }
}

/** 页面内容区常用内边距：左右 20、下留 24。 */
val VikiScreenPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 0.dp, bottom = 24.dp)

// ------------------------------------------------------------------ 旧口径兼容件（仍在 AlertDialog 里使用）

/** 弹层主按钮：一个弹层只允许一个实心主色按钮。 */
@Composable
fun VikiDialogPrimaryButton(
    text: String,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.vikiColors
    val shape = RoundedCornerShape(99.dp)
    Box(
        Modifier
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(c.primaryLight, c.primary)))
            .clickable {
                VikiAudit.click("dialog:${text.take(40)}")
                onClick()
            }.padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.Bold), color = Color.White)
    }
}

/** 弹层次按钮：结束类 / 破坏类操作（退出、删除、移除）用它。 */
@Composable
fun VikiDialogSecondaryButton(
    text: String,
    onClick: () -> Unit,
    danger: Boolean = false,
) {
    val c = MaterialTheme.vikiColors
    val shape = RoundedCornerShape(99.dp)
    val tint = if (danger) c.coral else c.textSecondary
    Box(
        Modifier
            .heightIn(min = 56.dp)
            .clip(shape)
            .border(BorderStroke(1.dp, if (danger) c.coralBorder else c.outline), shape)
            .clickable {
                VikiAudit.click("dialog:${text.take(40)}")
                onClick()
            }.padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.Bold), color = tint)
    }
}

/**
 * 学习 / 做题 / 回炉卡顶栏左上的关闭钮（设计稿：50dp 圆钮，白底 + 描边，只有 ✕）。
 * 全 App 只留这一种退出形态，不再出现「✕ + 退出」的文字版。
 */
@Composable
fun VikiQuitChip(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 50.dp,
    contentDesc: String = "退出",
) {
    val c = MaterialTheme.vikiColors
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(size)
                .clip(CircleShape)
                .background(c.surface)
                .border(BorderStroke(1.dp, c.outline), CircleShape)
                .clickable {
                    VikiAudit.click("quit:$contentDesc")
                    onClick()
                },
    ) {
        Icon(
            VikiIcons.close,
            contentDescription = contentDesc,
            tint = c.textTertiary,
            modifier = Modifier.size(size * 0.44f),
        )
    }
}

/**
 * 退出确认弹层（全 App 唯一一套）：白卡左对齐 + 两个全宽胶囊按钮。
 * 学习、小测、回炉都走这里，别再用系统 AlertDialog 或各写一份。
 *
 * 2026-12-09 批 2：宽度统一到 0.82（原来学习 0.74 / 闲置 0.84 / 确认 0.80 三种宽窄），
 * 按钮文案统一「继续 / 退出」（原来还有「接着做」「接着学」几种说法）。
 */
@Composable
fun VikiQuitConfirmDialog(
    body: String,
    onStay: () -> Unit,
    onQuit: () -> Unit,
    title: String = "还没做完，要走吗？",
    stayLabel: String = "继续",
    quitLabel: String = "退出",
    /** 可选第三个动作：小测用来「回到选型页换题型」，不传就不显示这一档 */
    extraLabel: String? = null,
    onExtra: (() -> Unit)? = null,
) {
    val c = MaterialTheme.vikiColors
    VikiDialogCard(onDismissRequest = onStay, widthFraction = 0.82f, alignStart = true) {
        Text(title, style = MaterialTheme.vikiType.t20, color = c.textPrimary)
        Spacer(Modifier.height(10.dp))
        Text(
            body,
            style = MaterialTheme.vikiType.t16.copy(lineHeight = 23.sp),
            color = c.textSecondary,
        )
        Spacer(Modifier.height(20.dp))
        VikiDialogButton(stayLabel, onClick = onStay)
        if (extraLabel != null && onExtra != null) {
            Spacer(Modifier.height(10.dp))
            VikiDialogButton(extraLabel, primary = false, onClick = onExtra)
        }
        Spacer(Modifier.height(10.dp))
        VikiDialogButton(quitLabel, primary = false, onClick = onQuit)
    }
}

/** 次要动作胶囊（白底细边 + 图标 + 文字）：回炉卡的「再听一遍」等用它，别再写成裸 TextButton。 */
@Composable
fun VikiSpeakChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = VikiIcons.speaker,
) {
    val c = MaterialTheme.vikiColors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier =
            modifier
                .heightIn(min = 46.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(c.surface)
                .border(BorderStroke(1.dp, c.outlineStrong), RoundedCornerShape(99.dp))
                .clickable {
                    VikiAudit.click("speak_chip:${text.take(40)}")
                    onClick()
                }.padding(horizontal = 18.dp),
    ) {
        Icon(icon, contentDescription = null, tint = c.primaryDark, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.Bold), color = c.primaryDark)
    }
}

/** 周柱的星期字：0 = 周日 … 6 = 周六 */
private val WEEK_CHARS = listOf("日", "一", "二", "三", "四", "五", "六")

/**
 * 7 根柱子的星期标签：index 0 = 6 天前 … 6 = 今天。
 * [todayDow] 用 Calendar.DAY_OF_WEEK（周日 = 1）。别再写死「一…日」，
 * 写死会把今天永远标成周日。
 */
fun vikiWeekLabels(todayDow: Int): List<String> {
    val dow = if (todayDow in 1..7) todayDow - 1 else 0
    return (0..6).map { i -> WEEK_CHARS[((dow - (6 - i)) % 7 + 7) % 7] }
}

/**
 * 首页「最近 7 天」与报告「最近 7 天」共用的一套柱子：同一套颜色、同一套归一化、同一套标签。
 * [barArea] 是柱区高度（首页 52dp / 报告 112dp），[showValues] 决定柱顶是否写分钟数。
 */
@Composable
fun VikiWeekBars(
    minutes: IntArray,
    todayDow: Int,
    modifier: Modifier = Modifier,
    barArea: Dp = 52.dp,
    barWidth: Dp = 28.dp,
    showValues: Boolean = false,
) {
    val c = MaterialTheme.vikiColors
    val max = (minutes.maxOrNull() ?: 0).coerceAtLeast(1)
    val labels = vikiWeekLabels(todayDow)
    val valueH = if (showValues) 22.dp else 0.dp
    Row(
        modifier = modifier.fillMaxWidth().padding(top = if (showValues) 10.dp else 9.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        repeat(7) { index ->
            val m = minutes.getOrElse(index) { 0 }
            val today = index == 6
            val h = if (m <= 0) 8.dp else ((m.toFloat() / max) * barArea.value).coerceIn(14f, barArea.value).dp
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (showValues) {
                    Box(Modifier.height(valueH), contentAlignment = Alignment.BottomCenter) {
                        if (m > 0) {
                            Text(
                                "$m",
                                style = MaterialTheme.vikiType.t12.copy(fontWeight = FontWeight.ExtraBold),
                                color = c.primaryDark,
                                maxLines = 1,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
                // 柱区固定高度，柱子只在这个框里长，永远压不到下面的星期字
                Box(Modifier.height(barArea), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        Modifier
                            .width(barWidth)
                            .height(h)
                            .clip(RoundedCornerShape(9.dp))
                            .background(
                                when {
                                    m <= 0 -> Brush.verticalGradient(listOf(c.neutralMid, c.neutralMid))
                                    today -> Brush.verticalGradient(listOf(Color(0xFFFF9558), c.primary))
                                    else -> Brush.verticalGradient(listOf(c.primarySoft, c.primarySoft))
                                },
                            ).then(
                                when {
                                    m <= 0 -> Modifier
                                    today -> Modifier.border(1.dp, c.outlineStrong, RoundedCornerShape(9.dp))
                                    else -> Modifier.border(1.dp, c.outline, RoundedCornerShape(9.dp))
                                },
                            ),
                    )
                }
                Text(
                    labels[index],
                    style =
                        MaterialTheme.vikiType.t12.copy(
                            fontWeight = if (today) FontWeight.ExtraBold else FontWeight.Normal,
                        ),
                    color = if (today) c.primaryDark else c.textTertiary,
                    modifier = Modifier.padding(top = if (showValues) 7.dp else 5.dp),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- 单词卡三段（学习背面 / 答题回炉共用）
// 同一套尺寸和颜色，别在落地页里再手搓一份：词形行、释义（按词性分行）、例句卡。

/** 释义里的一个义项：词性 + 中文 */
internal data class VikiSense(
    val pos: String,
    val cn: String,
)

/** 词性缩写 -> 中文。只影响显示，数据里仍是 n./v. 这种原样 */
private val POS_CN =
    mapOf(
        "n." to "名词",
        "v." to "动词",
        "vt." to "及物动词",
        "vi." to "不及物动词",
        "adj." to "形容词",
        "adv." to "副词",
        "prep." to "介词",
        "conj." to "连词",
        "pron." to "代词",
        "num." to "数词",
        "art." to "冠词",
        "int." to "感叹词",
        "aux." to "助动词",
        "phr." to "短语",
    )

/** 把 `adj.` 这类缩写翻成「形容词」；认不出的原样返回 */
internal fun posCn(pos: String): String = POS_CN[pos.trim().lowercase()] ?: pos

/**
 * 把「名词 银行」这类题面/选项拆成（词性徽标, 正文）。
 * 选项文本是 meaningZh 拼出来的，词性在前；选项行里要用和卡片一致的黄徽标，
 * 所以这里按已知中文词性前缀切一刀。切不出来返回 null（整段当正文）。
 */
internal fun splitPosBody(s: String): Pair<String, String>? {
    val t = s.trim()
    val pos =
        POS_CN.values
            .filter { t.startsWith("$it ") || t.startsWith("$it\u3000") }
            .maxByOrNull { it.length }
            ?: return null
    val body = t.removePrefix(pos).trimStart(' ', '\u3000').trim()
    if (body.isEmpty()) return null
    return pos to body
}

/** `n.` / `vt.` 这类词性标记，出现在释义中间也要认 */
private val POS_MARK_RE =
    Regex("(?i)(?:n|v|vt|vi|adj|adv|prep|conj|pron|num|art|int|aux|phr)\\.\\s*")

/** 只留中文：把释义里残留的「n.」「v.」这类标记去掉（数据里 `cn` 常自带词性前缀） */
internal fun cnOnly(cn: String): String =
    POS_MARK_RE
        .replace(cn, " ")
        .trim()
        .trimStart('；', ';', '，', ',', '、')
        .split(' ', '　')
        .filter { it.isNotBlank() }
        .joinToString(" ")
        .trim()

/**
 * 题面/选项/朗读统一用的中文释义：词性先说中文，再接释义，如「名词 游泳」。
 * 一词多词性时按「；」分句（「形容词 南方的；名词 南」），TTS 逐句读也是这个顺序。
 */
internal fun meaningZh(
    pos: String,
    cn: String,
): String {
    val senses = vikiSenses(pos, cn)
    val parts =
        senses
            .map { s ->
                listOf(posCn(s.pos), s.cn.trim()).filter { it.isNotBlank() }.joinToString(" ")
            }.filter { it.isNotBlank() }
    return parts.joinToString("；").ifBlank { cnOnly(cn) }
}

/**
 * 把 POS / CN 合并成「一词性一行」。
 *
 * 数据里常见 `adj. 南方的，南部的； n. 南，南方，南部` 这种一行塞多个词性的写法，
 * 这里按词性标记（n. / v. / adj. …）切开；切不出来就整段当一行、不带徽标。
 */
internal fun vikiSenses(
    pos: String,
    cn: String,
): List<VikiSense> {
    val raw = listOf(pos, cn).filter { it.isNotBlank() }.joinToString(" ").trim()
    if (raw.isEmpty()) return listOf(VikiSense("", ""))
    val marks =
        Regex("(?:^|[\\s；;，,])((?:n|v|vt|vi|adj|adv|prep|conj|pron|num|art|int|aux|phr)\\.)\\s*")
            .findAll(raw)
            .toList()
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
internal fun vikiHighlight(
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

/** 音节胶囊：浅黄底 + 细边（设计稿），点一下读这一段 */
@Composable
internal fun VikiSyllableChip(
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
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.vikiType.t20.copy(fontWeight = FontWeight.ExtraBold),
            color = colors.yellowDark,
            maxLines = 1,
        )
    }
}

/**
 * 词形行：单词 / 音标 / 音节胶囊 + 右上角橙色大喇叭。
 * 学习卡背面和答错回炉卡共用，长词自动降字号，保证不被喇叭挤断。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VikiWordHead(
    word: String,
    ipa: String,
    chunks: List<String>,
    onSpeak: () -> Unit,
    onSpeakChunk: (String, Int) -> Unit,
    /** 回炉卡整体信息少，词可以再大一号 */
    bigInLookBack: Boolean = false,
    /** 手机横屏（宽但矮）：词头整体收小，把纵向空间让给释义/搭配/例句（2026-12-12） */
    compact: Boolean = false,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    val size =
        when {
            compact ->
                when {
                    word.length <= 8 -> 32.sp
                    word.length <= 11 -> 28.sp
                    word.length <= 14 -> 24.sp
                    else -> 22.sp
                }
            word.length <= 8 -> if (bigInLookBack) 52.sp else 48.sp
            word.length <= 11 -> 40.sp
            word.length <= 14 -> 34.sp
            else -> 30.sp
        }
    val headTextWeight = FontWeight.ExtraBold
    val headBase = MaterialTheme.vikiType.t30
    Row(verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            // 2026-12-20：长词/词组在单行里被硬裁（how are you today 只剩 toda），
            // 紧贴喇叭像被挡住。按实际可用宽度逐级缩字号，仍放不下才省略号。
            val measurer = rememberTextMeasurer()
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val availPx = constraints.maxWidth
                val fitted =
                    remember(word, availPx, size, compact, headBase, headTextWeight) {
                        var fs = size.value
                        var measured =
                            measurer.measure(
                                word,
                                headBase.copy(fontSize = fs.sp, fontWeight = headTextWeight),
                                maxLines = 1,
                                softWrap = false,
                            )
                        val minFs = if (compact) 18f else 20f
                        while (measured.size.width > availPx && fs > minFs) {
                            fs -= 1f
                            measured =
                                measurer.measure(
                                    word,
                                    headBase.copy(fontSize = fs.sp, fontWeight = headTextWeight),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                        }
                        headBase.copy(
                            fontSize = fs.sp,
                            fontWeight = headTextWeight,
                            lineHeight = (fs * 1.125f).sp,
                        )
                    }
                Text(
                    word,
                    style = fitted,
                    color = colors.textPrimary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (ipa.isNotBlank()) {
                Spacer(Modifier.height(if (compact) 2.dp else 6.dp))
                Text(
                    ipa,
                    style =
                        if (compact) {
                            MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.Normal)
                        } else {
                            MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.Normal)
                        },
                    color = colors.textSecondary,
                )
            }
            if (chunks.isNotEmpty()) {
                Spacer(Modifier.height(if (compact) 6.dp else 12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(dims.space4),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    chunks.forEachIndexed { idx, chunk ->
                        VikiSyllableChip(chunk) { onSpeakChunk(chunk, idx) }
                    }
                }
            }
        }
        Spacer(Modifier.width(if (compact) 8.dp else 12.dp))
        val headSpeak = if (compact) 44.dp else 63.dp
        val headSpeakIcon = if (compact) 22.dp else 30.dp
        // v3.0：去掉 4~5dp 实色下沿硬阴影，扁平橙渐变圆
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(headSpeak)
                    .clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(colors.primaryLight, colors.primary)))
                    .clickable(onClick = onSpeak),
        ) {
            Icon(
                VikiIcons.speaker,
                contentDescription = "读这个词",
                tint = Color.White,
                modifier = Modifier.size(headSpeakIcon),
            )
        }
    }
}

/** 词性中文小徽标（浅黄底）。卡片里的释义、题目里的题面词性都用它，保证同一个样式 */
@Composable
internal fun VikiPosChip(
    text: String,
    compact: Boolean = true,
) {
    val colors = MaterialTheme.vikiColors
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .heightIn(min = if (compact) 26.dp else 30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.yellowBg)
                .padding(horizontal = if (compact) 7.dp else 8.dp, vertical = 2.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.vikiType.t135.copy(fontWeight = FontWeight.ExtraBold),
            color = colors.yellowDark,
        )
    }
}

/**
 * 释义按「；」切段，每段各自带中文词性。
 * 数据里一个词可能有好几种词性（farm = 「名词 农场，饲养场；动词 种田，经营农牧业」），
 * 卡片背面是每种词性一个徽标一行正文，题目里也照这个来。
 * 段落不以词性开头时（bank 的「；岸」）并回上一段。
 */
internal fun posSegments(s: String): List<Pair<String?, String>> {
    val t = s.trim()
    if (t.isEmpty()) return listOf(null to s)
    val out = mutableListOf<Pair<String?, String>>()
    for (raw in t.split('；', ';')) {
        val seg = raw.trim()
        if (seg.isEmpty()) continue
        val sp = splitPosBody(seg)
        if (sp == null && out.isNotEmpty()) {
            val prev = out.removeAt(out.size - 1)
            out += prev.first to "${prev.second}；$seg"
        } else {
            out += sp?.let { it.first to it.second } ?: (null to seg)
        }
    }
    return out.ifEmpty { listOf(null to s) }
}

/** 各段正文用「；」拼回去（词性已经单独做徽标了） */
internal fun cnJoinBody(segs: List<Pair<String?, String>>): String = segs.joinToString("；") { it.second }

/**
 * 一行「词性徽标（可多个）+ 释义正文」，和卡片背面的排法一致。
 * 中文词性原来直接混在释义文本里，看着不像卡片那块色块，这里统一收口。
 */
@Composable
internal fun VikiPosText(
    text: String,
    style: TextStyle,
    color: Color = MaterialTheme.vikiColors.textPrimary,
    centered: Boolean = false,
    maxLines: Int = Int.MAX_VALUE,
    modifier: Modifier = Modifier,
) {
    val segs = posSegments(text)
    val chips = segs.mapNotNull { it.first }
    Row(
        modifier = modifier,
        horizontalArrangement = if (centered) Arrangement.Center else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (chips.isNotEmpty()) {
            chips.forEach { chip ->
                VikiPosChip(chip)
                Spacer(Modifier.width(6.dp))
            }
            Spacer(Modifier.width(2.dp))
        }
        Text(
            cnJoinBody(segs),
            style = style,
            color = color,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 释义：按词性分行，词性做浅黄方徽标 */
@Composable
internal fun VikiSenseBlock(
    pos: String,
    cn: String,
    compact: Boolean = false,
) {
    val colors = MaterialTheme.vikiColors
    val senses = vikiSenses(pos, cn)
    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp)) {
        senses.forEach { sense ->
            Row(verticalAlignment = Alignment.Top) {
                if (sense.pos.isNotBlank()) {
                    // 词性用中文显示（n. -> 名词）。原来是 26/30dp 的方徽标，中文词性有 2–4 个字，
                    // 改成固定高度 + 左右内边距，宽度跟着字数走，别把字挤出框（UI_SPEC 附录 P.7）
                    VikiPosChip(posCn(sense.pos), compact)
                    Spacer(Modifier.width(if (compact) 8.dp else 10.dp))
                }
                Text(
                    sense.cn,
                    style =
                        MaterialTheme.vikiType.t20.copy(
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = if (compact) 26.sp else 31.sp,
                        ),
                    color = colors.textPrimary,
                )
            }
        }
    }
}

/** 例句卡：浅橙底，目标词高亮，右侧喇叭读整句；首条可带配图 */
@Composable
internal fun VikiExampleCard(
    en: String,
    cn: String,
    word: String,
    onSpeak: () -> Unit,
    image: ImageBitmap? = null,
    compact: Boolean = false,
) {
    val colors = MaterialTheme.vikiColors
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.exampleBg)
                .padding(if (compact) 12.dp else 14.dp),
    ) {
        // 2026-12-09 版式巡检 P0-1：原来配图在句子之上、且最高 104dp，实测把整句挤到卡片折叠之下，
        // 首屏只看得到图（用户以为"例句丢了"）。改成语 → 译文 → 配图，图压到 88dp 只当插图，
        // 保证整句一定在首屏可见。
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                vikiHighlight(en, word),
                style = MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.Normal, lineHeight = 26.sp),
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(if (compact) 40.dp else 44.dp)
                        .clip(CircleShape)
                        .background(colors.surface)
                        .border(BorderStroke(1.dp, colors.outline), CircleShape)
                        .clickable(onClick = onSpeak),
            ) {
                Icon(
                    VikiIcons.speaker,
                    contentDescription = "朗读例句",
                    tint = colors.primaryDark,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        if (cn.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                cn,
                style = MaterialTheme.vikiType.t135,
                color = colors.textSecondary,
            )
        }
        image?.let { bmp ->
            Spacer(Modifier.height(8.dp))
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 88.dp)
                        .clip(RoundedCornerShape(12.dp)),
            )
        }
    }
}

/**
 * 答题反馈条（方案 A）：整宽浅底 + 同色细边 + 左圆形图标。
 * 位置固定在答题面板主按钮上方，答对答错共用一套；没有副行时压到 44dp，有副行 64dp。
 */
@Composable
internal fun VikiAnswerFeedback(
    ok: Boolean,
    main: String,
    sub: String = "",
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.vikiColors
    val bg = if (ok) colors.greenBg else colors.coralBg
    val bd = if (ok) colors.greenBorder else colors.coralBorder
    val fg = if (ok) colors.green else colors.errorSoft
    val shape = RoundedCornerShape(12.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = if (sub.isBlank()) 44.dp else 64.dp)
                .clip(shape)
                .background(bg)
                .border(BorderStroke(1.dp, bd), shape)
                .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(26.dp).clip(CircleShape).background(fg),
        ) {
            Icon(
                if (ok) VikiIcons.check else VikiIcons.refresh,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                main,
                style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.ExtraBold),
                color = fg,
            )
            if (sub.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    sub,
                    style = MaterialTheme.vikiType.t135,
                    color = colors.textSecondary,
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 题面喇叭 / 倒计时按钮（1206 小测交互统一）

/**
 * 题面喇叭：小测九型统一这一颗。
 *
 * - 默认 56dp 圆钮（浅橙底 + 深橙图标），钉在题面卡右上角；
 * - 纯听题（听音辨义 / 听写）传 [diameter] = 96dp，居中当整张题面用；
 * - 图标随直径缩放（0.46），触控热区不小于 48dp——30dp 的旧音节小喇叭低于可点下限。
 */
@Composable
fun VikiSpeakButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: Dp = 56.dp,
) {
    val c = MaterialTheme.vikiColors
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(if (diameter < 48.dp) 48.dp else diameter),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(if (diameter < 40.dp) 40.dp else maxOf(diameter, 48.dp))
                    .clip(CircleShape)
                    .background(if (diameter < 40.dp) Color.Transparent else c.primarySoft)
                    .clickable {
                        VikiAudit.click("speak:${diameter.value.toInt()}")
                        onClick()
                    },
        ) {
            if (diameter >= 40.dp) {
                Icon(
                    VikiIcons.speaker,
                    contentDescription = "朗读",
                    tint = c.primaryDark,
                    modifier = Modifier.size(diameter * 0.46f),
                )
            }
        }
        // 小尺寸（拼写槽上的 36dp）只画图标，不带底色
        if (diameter < 40.dp) {
            Icon(
                VikiIcons.speaker,
                contentDescription = "朗读",
                tint = c.primaryDark,
                modifier = Modifier.size(diameter * 0.8f),
            )
        }
    }
}

/** 答对后倒计时按钮的总时长（毫秒）：3 秒，够一年级读完「答对啦 + 中文」 */
internal const val NEXT_COUNTDOWN_MS = 3000L

/**
 * 答对后的「下一题」按钮：主按钮外形不变，右侧多一个 3 秒计数环 + 剩余秒数。
 *
 * - 环从 12 点顺时针消掉，数字 = 剩余秒数向上取整；
 * - [held] = 用户点了屏幕别处「停住」：环和数字整体消失，右侧换一个 ▶，此后不再自己跳；
 * - 点按钮本身 = 立即前进，不必等环走完。
 */
@Composable
internal fun VikiCountdownButton(
    remainingMs: Long,
    held: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "下一题",
) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    val shape = RoundedCornerShape(99.dp)
    val frac = (remainingMs.toFloat() / NEXT_COUNTDOWN_MS).coerceIn(0f, 1f)
    val secs =
        kotlin.math
            .ceil(remainingMs / 1000f)
            .toInt()
            .coerceAtLeast(1)
    val interaction = remember { MutableInteractionSource() }
    // v3.0：去厚底；倒计时环改成右侧独立白色圆形徽标（橙环橙字），不再白环压在橙底白字上
    Box(modifier.fillMaxWidth().padding(bottom = 2.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(d.primaryButtonHeight)
                .shadow(
                    6.dp,
                    shape,
                    clip = false,
                    ambientColor = c.primaryDark.copy(alpha = 0.28f),
                    spotColor = c.primaryDark.copy(alpha = 0.28f),
                ).clip(shape)
                .background(Brush.verticalGradient(listOf(c.primaryLight, c.primary)))
                .clickable(interactionSource = interaction, indication = null) {
                    VikiAudit.click("countdown:$label")
                    onClick()
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                style = MaterialTheme.vikiType.button,
                color = Color.White,
                maxLines = 1,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 16.dp),
            ) {
                if (held) {
                    Canvas(Modifier.size(18.dp)) {
                        val path =
                            androidx.compose.ui.graphics.Path().apply {
                                moveTo(size.width * 0.24f, size.height * 0.12f)
                                lineTo(size.width * 0.86f, size.height * 0.5f)
                                lineTo(size.width * 0.24f, size.height * 0.88f)
                                close()
                            }
                        drawPath(path, Color.White)
                    }
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(46.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.94f)),
                    ) {
                        Canvas(Modifier.size(38.dp)) {
                            val stroke = 3.dp.toPx()
                            drawCircle(
                                c.primarySoft,
                                radius = (size.minDimension - stroke) / 2f,
                                style = Stroke(width = stroke),
                            )
                            drawArc(
                                color = c.primary,
                                startAngle = -90f,
                                sweepAngle = 360f * frac,
                                useCenter = false,
                                style = Stroke(width = stroke, cap = StrokeCap.Round),
                            )
                        }
                        Text(
                            "$secs",
                            style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.ExtraBold),
                            color = c.primaryDark,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 填写类（拼写 / 听写 / 乱序 / 音节）在「还没填满」时占住底部按钮位的那条提示。
 *
 * 作用有两个：告诉孩子「不用找检查键，填满就判」，同时把 76dp 的按钮高度占住，
 * 免得按钮一出现把键帽顶上去。
 */
@Composable
internal fun VikiAutoJudgeHint(
    text: String,
    modifier: Modifier = Modifier,
    /** 手机横屏窄屏：提示条压成一条细带，别把题面挤没（2026-12-12） */
    compact: Boolean = false,
) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    val shape = RoundedCornerShape(99.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .fillMaxWidth()
                .height(if (compact) 26.dp else d.primaryButtonHeight)
                .clip(shape)
                .background(c.neutralSoft)
                .border(BorderStroke(1.dp, c.outline), shape),
    ) {
        Text(
            text,
            style = if (compact) MaterialTheme.vikiType.t135 else MaterialTheme.vikiType.t16,
            color = c.textSecondary,
        )
    }
}
