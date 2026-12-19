// Viki Words：家长密码页（设置 / 修改 / 找回）+ iOS 风格数字键盘。
//
// 2026-12-09 用户定：
// - 设置页里单独一个入口，进去可以设置、修改、找回密码；
// - 纯数字 4 位或 6 位；修改要先输对原密码，再输两遍新密码；
// - 3 个密保问题（问题与答案参考 Windows 的安全问题），答对 3 题即可重设密码；
// - 验证一律用自绘数字键盘：原位是圆点，输入一位就把那一位换成数字，⌫ 退回圆点，
//   输满自动提交，不再按「确定」。

package com.ichi2.anki.viki.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ichi2.anki.viki.VikiParentPin

/** 一道题的作答状态 */
private enum class PinStep {
    SET_LEN,
    SET_NEW,
    SET_NEW_AGAIN,
    SET_QA,
    HUB,
    CHANGE_OLD,
    CHANGE_NEW,
    CHANGE_NEW_AGAIN,
    RECOVER_QA,
    RECOVER_NEW,
    RECOVER_NEW_AGAIN,
}

/**
 * iOS 风格数字键盘：一排圆点（已输入的位显示数字）+ 3×4 数字键。
 * 输满 [length] 位立刻回调 [onComplete]，不需要「确定」。
 */
@Composable
internal fun VikiPinPad(
    length: Int,
    modifier: Modifier = Modifier,
    onComplete: (String) -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    var input by remember(length) { mutableStateOf("") }
    val dotSize = 18.dp

    // 输满就回调整段密码，但不立刻清空 —— 让用户看见自己刚敲的 4 位（清了会像「没反应」）。
    // 之后再按任意数字键，等于从头重输一位；⌫ 从末位退。
    fun push(c: String) {
        if (input.length >= length) {
            input = c
        } else {
            input += c
        }
        if (input.length == length) onComplete(input)
    }

    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        // 每个位固定成同宽同高的盒子并居中：圆点和数字共用一个中心，
        // 否则圆点按 18dp 顶对齐、数字按 text 行高顶对齐，混排时高低差肉眼可见。
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            repeat(length) { i ->
                Box(
                    modifier = Modifier.width(30.dp).height(44.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val typed = input.getOrNull(i)
                    // v3.0：未填=空心暖灰圈，已填=实心橙点，一眼区分进度
                    if (typed == null) {
                        Box(
                            Modifier
                                .size(dotSize)
                                .clip(CircleShape)
                                .background(colors.surface)
                                .border(1.5.dp, colors.outlineStrong, CircleShape),
                        )
                    } else {
                        Box(
                            Modifier
                                .size(dotSize)
                                .clip(CircleShape)
                                .background(colors.primary),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    row.forEach { key ->
                        PinKey(key, Modifier.weight(1f)) { push(key) }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Spacer(Modifier.weight(1f))
                PinKey("0", Modifier.weight(1f)) { push("0") }
                PinKey("⌫", Modifier.weight(1f), secondary = true) {
                    if (input.isNotEmpty()) input = input.dropLast(1)
                }
            }
        }
    }
}

@Composable
private fun PinKey(
    label: String,
    modifier: Modifier = Modifier,
    secondary: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .heightIn(min = 56.dp)
                // v3.0：数字键改中性奶白圆角键 + 1dp 淡边，不再整片浅橙像计算器
                .clip(RoundedCornerShape(16.dp))
                .background(if (secondary) colors.neutralSoft.copy(alpha = 0.55f) else colors.surface)
                .border(1.dp, colors.outline, RoundedCornerShape(16.dp))
                .clickable(onClick = onClick),
    ) {
        Text(
            label,
            style = MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.Bold),
            color = colors.textPrimary,
        )
    }
}

/**
 * 家长密码页。
 *
 * @param onBack 返回设置页
 * @param forceVerifyAfterSet 只是用来区分入口，当前都回 hub
 */
@Composable
fun VikiParentPinScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens

    var hasPin by remember { mutableStateOf(VikiParentPin.hasPin(ctx)) }
    var step by remember { mutableStateOf(if (hasPin) PinStep.HUB else PinStep.SET_LEN) }
    var length by remember { mutableStateOf(if (hasPin) VikiParentPin.length(ctx) else 4) }
    var pending by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var ok by remember { mutableStateOf<String?>(null) }
    // 设置密保：3 个问题和 3 个答案（三题默认错开，别三行都是同一道题）
    var picks by remember { mutableStateOf(listOf(0, 1, 2)) }
    var answers by remember { mutableStateOf(List(3) { "" }) }

    // 只切步骤、清提示：**不要清 pending**。
    // pending 是「第一遍输入」跨到「再输一遍」唯一的手递变量，这里清掉就等于两遍永远不一致
    // （2026-12-09 真机踩到：明明两遍一样，却一直判「两遍不一样」并弹回输第一遍的屏）。
    fun restart(stepTo: PinStep) {
        error = null
        ok = null
        // 进「答密保」屏前清空输入框：刚设完密码就点「找回」，三格会留着上一步写的答案，
        // 等于把答案直接亮出来、点提交就过（2026-12-10 真机踩到）
        if (stepTo == PinStep.RECOVER_QA) answers = List(3) { "" }
        step = stepTo
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(colors.background)
                .statusBarsPadding()
                .navigationBarsPadding(),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = dims.screenEdge),
        ) {
            VikiPageHeader(
                title = "家长密码",
                onBack = onBack,
                subtitle = "保护「学习量」这类设置；密码只收数字，4 位或 6 位",
            )
            Spacer(Modifier.height(dims.cardGap))

            when (step) {
                PinStep.SET_LEN -> {
                    SectionCard("设置家长密码", "先选密码位数。以后改设置要输这个密码，忘了可以答密保问题重设。") {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            VikiSecondaryButton(
                                "4 位",
                                onClick = {
                                    pending = ""
                                    length = 4
                                    restart(PinStep.SET_NEW)
                                },
                                modifier = Modifier.weight(1f),
                            )
                            VikiSecondaryButton(
                                "6 位",
                                onClick = {
                                    pending = ""
                                    length = 6
                                    restart(PinStep.SET_NEW)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                PinStep.SET_NEW -> {
                    SectionCard("设置 $length 位数字密码", "输满 $length 位自动提交，下一屏再输一遍核对。") {
                        VikiPinPad(length) { pin ->
                            pending = pin
                            restart(PinStep.SET_NEW_AGAIN)
                        }
                        error?.let { ErrorLine(it) }
                    }
                }

                PinStep.SET_NEW_AGAIN -> {
                    SectionCard("再输一遍确认", "和刚才那遍一致就算设好。") {
                        VikiPinPad(length) { again ->
                            if (again != pending) {
                                error = "两遍不一样，重新设一次"
                                restart(PinStep.SET_NEW)
                            } else {
                                // 先记下密码，等密保问题也填完再一起算设置完成
                                step = PinStep.SET_QA
                                pending = again
                            }
                        }
                    }
                }

                PinStep.SET_QA -> {
                    SectionCard("设置 3 个密保问题", "忘记密码时答对这三题就能重设，答案建议简短好记。") {
                        SecQuestionFields(
                            picks,
                            answers,
                            onPick = { i, v -> picks = picks.toMutableList().also { it[i] = v } },
                            onAnswer = { i, v ->
                                answers = answers.toMutableList().also { it[i] = v }
                            },
                        )
                        error?.let { ErrorLine(it) }
                        Spacer(Modifier.height(8.dp))
                        VikiPrimaryButton(
                            text = "保存并启用",
                            onClick = {
                                if (answers.any { it.isBlank() }) {
                                    error = "三个答案都要填"
                                } else {
                                    VikiParentPin.setPin(ctx, pending)
                                    VikiParentPin.setSecurity(ctx, picks.map { VikiParentPin.QUESTION_BANK[it] }, answers)
                                    hasPin = true
                                    restart(PinStep.HUB)
                                    ok = "密码和 3 个密保问题都存好了"
                                }
                            },
                        )
                    }
                }

                PinStep.HUB -> {
                    SectionCard("密码已设置", "当前是 ${VikiParentPin.length(ctx)} 位数字密码。") {
                        ok?.let { OkLine(it) }
                        VikiPrimaryButton("修改密码", onClick = { restart(PinStep.CHANGE_OLD) })
                        Spacer(Modifier.height(8.dp))
                        VikiSecondaryButton("找回密码（答密保问题）", onClick = {
                            if (VikiParentPin.hasSecurity(ctx)) {
                                restart(PinStep.RECOVER_QA)
                            } else {
                                error = "这台设备还没设密保问题，只能用原密码修改"
                            }
                        })
                        error?.let { ErrorLine(it) }
                    }
                }

                PinStep.CHANGE_OLD -> {
                    SectionCard("先输原密码", "输对后才能设新密码。") {
                        VikiPinPad(length) { old ->
                            if (VikiParentPin.check(ctx, old)) {
                                restart(PinStep.CHANGE_NEW)
                            } else {
                                error = "原密码不对"
                            }
                        }
                        error?.let { ErrorLine(it) }
                    }
                }

                PinStep.CHANGE_NEW -> {
                    SectionCard("设置新密码", "还是 $length 位数字，下一屏再输一遍核对。") {
                        VikiPinPad(length) { pin ->
                            pending = pin
                            restart(PinStep.CHANGE_NEW_AGAIN)
                        }
                        error?.let { ErrorLine(it) }
                    }
                }

                PinStep.CHANGE_NEW_AGAIN -> {
                    SectionCard("再输一遍新密码", "两遍一致才生效。") {
                        VikiPinPad(length) { again ->
                            if (again != pending) {
                                error = "两遍不一样，重来一次"
                                restart(PinStep.CHANGE_NEW)
                            } else {
                                VikiParentPin.setPin(ctx, again)
                                hasPin = true
                                restart(PinStep.HUB)
                                ok = "新密码已生效"
                            }
                        }
                        error?.let { ErrorLine(it) }
                    }
                }

                PinStep.RECOVER_QA -> {
                    val qs = VikiParentPin.questions(ctx)
                    SectionCard("回答 3 个密保问题", "三题都对才能重设密码；答案不区分大小写。") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            qs.take(3).forEachIndexed { i, q ->
                                Text(q, style = MaterialTheme.vikiType.t135, color = colors.textSecondary)
                                // 2026-12-10 黑盒测试：答案框原来没占位提示，家长不知道能写中文；
                                // 不切英文键盘（题目答案是中文自由文本，强切 ASCII 反而打不出字）。
                                OutlinedTextField(
                                    value = answers.getOrElse(i) { "" },
                                    onValueChange = { v -> answers = answers.toMutableList().also { it[i] = v } },
                                    singleLine = true,
                                    placeholder = { Text("答案，写中文也可以", style = MaterialTheme.vikiType.t135) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        error?.let { ErrorLine(it) }
                        Spacer(Modifier.height(8.dp))
                        VikiPrimaryButton(
                            text = "提交",
                            onClick = {
                                if (VikiParentPin.checkAnswers(ctx, answers)) {
                                    restart(PinStep.RECOVER_NEW)
                                } else {
                                    error = "答案不对，再想想"
                                }
                            },
                        )
                    }
                }

                PinStep.RECOVER_NEW -> {
                    SectionCard("设置新密码", "还是 $length 位数字，下一屏再输一遍核对。") {
                        VikiPinPad(length) { pin ->
                            pending = pin
                            restart(PinStep.RECOVER_NEW_AGAIN)
                        }
                        error?.let { ErrorLine(it) }
                    }
                }

                PinStep.RECOVER_NEW_AGAIN -> {
                    SectionCard("再输一遍新密码", "两遍一致才生效。") {
                        VikiPinPad(length) { again ->
                            if (again != pending) {
                                error = "两遍不一样，重来一次"
                                restart(PinStep.RECOVER_NEW)
                            } else {
                                VikiParentPin.setPin(ctx, again)
                                hasPin = true
                                restart(PinStep.HUB)
                                ok = "新密码已生效"
                            }
                        }
                        error?.let { ErrorLine(it) }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    VikiCard {
        Text(
            title,
            style = MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.ExtraBold),
            color = colors.textPrimary,
        )
        Text(
            subtitle,
            style = MaterialTheme.vikiType.t135,
            color = colors.textSecondary,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
        )
        content()
    }
}

@Composable
private fun ErrorLine(text: String) {
    val colors = MaterialTheme.vikiColors
    Text(
        text,
        style = MaterialTheme.vikiType.t12,
        color = colors.coral,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
}

/** 成功提示：绿色一行（设置好 / 改密成功后回 hub 用） */
@Composable
private fun OkLine(text: String) {
    val colors = MaterialTheme.vikiColors
    Text(
        text,
        style = MaterialTheme.vikiType.t135.copy(fontWeight = FontWeight.Bold),
        color = colors.green,
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
    )
}

/** 三道密保问题：问题用可点行循环换题（点一次换下一道），答案各给一个输入框 */
@Composable
private fun SecQuestionFields(
    picks: List<Int>,
    answers: List<String>,
    onPick: (Int, Int) -> Unit,
    onAnswer: (Int, String) -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        repeat(3) { i ->
            val pick = picks.getOrElse(i) { 0 }
            Column {
                Text(
                    "第 ${i + 1} 题 · 点一下换下一题",
                    style = MaterialTheme.vikiType.t12,
                    color = colors.textTertiary,
                )
                Text(
                    VikiParentPin.QUESTION_BANK[pick % VikiParentPin.QUESTION_BANK.size],
                    style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier =
                        Modifier.clickable {
                            // 换题时跳过其它两行已占用的题，保证三行不会重题
                            val bank = VikiParentPin.QUESTION_BANK.size
                            val taken = picks.filterIndexed { idx, _ -> idx != i }.toSet()
                            var n = (pick + 1) % bank
                            var guard = 0
                            while (n in taken && guard < bank) {
                                n = (n + 1) % bank
                                guard++
                            }
                            onPick(i, n)
                        },
                )
                OutlinedTextField(
                    value = answers.getOrElse(i) { "" },
                    onValueChange = { onAnswer(i, it) },
                    singleLine = true,
                    placeholder = { Text("答案，写中文也可以", style = MaterialTheme.vikiType.t135) },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
            }
        }
        Spacer(Modifier.size(2.dp))
    }
}
