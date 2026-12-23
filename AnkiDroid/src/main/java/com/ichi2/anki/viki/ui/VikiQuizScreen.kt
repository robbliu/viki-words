// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：小测页（选择题 / 拼写听写）。
// 小测独立于日常复习（UI_SPEC §6）：只做练习与反馈，不写调度、不改卡片到期时间。
package com.ichi2.anki.viki.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.report.WordReport
import com.ichi2.anki.viki.PronAttempt
import com.ichi2.anki.viki.PronDayStats
import com.ichi2.anki.viki.PronKind
import com.ichi2.anki.viki.PronSource
import com.ichi2.anki.viki.VikiDay
import com.ichi2.anki.viki.VikiMastery
import com.ichi2.anki.viki.VikiPron
import com.ichi2.anki.viki.VikiStudy
import com.ichi2.anki.viki.VikiWeak
import com.ichi2.anki.viki.Wordbook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.random.Random

/**
 * 小测范围：当前计划 / 全部已学 / 错题本 / 我的词本 / 本页词。
 *
 * 前两个按「已经学过」筛；本页词是用户从词表/课次页面显式点「小测这 N 个词」带进来的
 * 那一批词（**不按学过筛**，预习也能测）；后两个也是用户显式指定的集合。
 */
enum class QuizScope(
    val label: String,
) {
    PLAN("当前计划"),
    ALL("全部已学"),
    WEAK("错题本"),
    WORDBOOK("我的词本"),
    PAGE("本页词"),
}

/**
 * 小测范围：只考**已经学过**的词（卡不再是新卡）。
 * @param scopeCodes null = 全部学过，否则只取这几册
 * @param learnedWords 已经学过的词（大小写不敏感匹配），null = 不限制
 */
private fun quizPool(
    library: VikiLibrary?,
    scopeCodes: Set<String>? = null,
    learnedWords: Set<String>? = null,
): List<VikiWord> {
    if (library == null) return emptyList()
    val imported =
        library.books
            .filter { it.imported && (scopeCodes == null || it.code in scopeCodes) }
            .map { it.code }
            .toSet()
    if (imported.isEmpty()) return emptyList()
    val words = library.words.filter { it.bookCode in imported }
    val filtered = if (learnedWords == null) words else words.filter { it.word.lowercase() in learnedWords }
    // 同一个词可能在两册里各出现一次（fish 一年级上/下册都有），池子按词去重，
    // 免得「共 N 个词」比实际能考的词多，也免得同一轮里抽到同一个词两遍
    return filtered.distinctBy { it.word.lowercase() }
}

/** 从集合里读「已经不是新卡」的单词（type != 0），失败就返回空集，不影响小测。 */
private suspend fun loadLearnedWords(): Set<String> =
    runCatching {
        val set = mutableSetOf<String>()
        withCol {
            db
                .query(
                    "select n.flds from notes n join cards c on c.nid = n.id where c.type != 0",
                ).use { cur ->
                    while (cur.moveToNext()) {
                        val word = (cur.getString(0) ?: "").split('\u001f').firstOrNull().orEmpty()
                        if (word.isNotBlank()) set.add(word.lowercase())
                    }
                }
        }
        set
    }.getOrDefault(emptySet())

internal data class QuizQuestion(
    val word: String,
    val cn: String,
    val pos: String,
    val options: List<String> = emptyList(),
    /** note 里的音节拆分（如 hel-lo），没有就空着 */
    val syllable: String = "",
    /** T5 看图选词：collection.media 里的图片文件名（如 school.jpg），没有就空着 */
    val image: String = "",
    /** T8 乱序拼词：已打乱的字母块 */
    val letters: List<Char> = emptyList(),
    /** T4 例句填空：挖空后的句子（Alice ____ a red pen.） */
    val exampleBlank: String = "",
    /** T4：原句，答完回显整句 */
    val exampleFull: String = "",
    /** T4：例句中文 */
    val exampleCn: String = "",
    /** T12 音节拼词：正确音节块（按顺序拼回整词） */
    val syllableBlocks: List<String> = emptyList(),
    /** T12：混淆用的音节候选 */
    val syllableChoices: List<String> = emptyList(),
    /** 拼写/听写：只含字母的目标串（小写），比对与计数都用它 */
    val spellPlain: String = "",
    /**
     * 拼写/听写：逐位显示的题面掩码。字母位是 `_`，撇号 / 连字符原样露出，
     * 空格留空位、句点这类多余标点直接不显示——用户只输入字母（2026-12-09 用户定）。
     * 例：`I'm fine.` → `_'_ ____`
     */
    val spellMask: String = "",
) {
    /**
     * 题面正文：把 `cn` 开头重复的词性摘掉。
     * `cn` 走的是 meaningZh（「名词 星期一」），题面已单独给词性徽标，
     * 不摘就会出现「徽标 名词 + 正文又写一遍名词」。
     */
    val cnBody: String
        get() {
            // 数据里 pos 可能空着、词性写在 cn 里（「v.加入…」），所以统一按中文词性前缀切
            splitPosBody(cn)?.let { return it.second }
            if (pos.isBlank() || !cn.startsWith(pos)) return cn
            return cn.removePrefix(pos).trimStart(' ', '\u3000', '；', ';', '，', ',', '、').trim()
        }
}

/**
 * 题面中文：词性做成黄徽标（和学习卡背面同一套 VikiPosChip），正文不再重复写「名词」。
 * 词性可能藏在 cn 里（数据里 `pos` 空、`cn` 写成「v.加入…」），也可能一词多词性。
 * 题面是多行大字号，徽标单独一行居中放在正文上方，避免徽标浮在两行中间。
 */
@Composable
private fun QuizCnTitle(
    cn: String,
    horizontalPad: Dp = 40.dp,
    style: TextStyle = MaterialTheme.vikiType.t30.copy(fontWeight = FontWeight.Normal),
) {
    val segs = posSegments(cn)
    val chips = segs.mapNotNull { it.first }
    if (chips.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
        ) {
            chips.forEachIndexed { i, c ->
                if (i > 0) Spacer(Modifier.width(6.dp))
                VikiPosChip(c)
            }
        }
        Spacer(Modifier.height(6.dp))
    }
    Text(
        cnJoinBody(segs),
        style = style,
        color = MaterialTheme.vikiColors.textPrimary,
        modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPad),
        textAlign = TextAlign.Center,
    )
}

/** [QuizCnTitle] 的「四周型环绕」版：词性徽标在上，正文按喇叭环绕排，喇叭浮右上角 */
@Composable
private fun QuizCnTitleAround(
    cn: String,
    onSpeak: () -> Unit,
    style: TextStyle = MaterialTheme.vikiType.t30.copy(fontWeight = FontWeight.Normal),
) {
    val segs = posSegments(cn)
    val chips = segs.mapNotNull { it.first }
    if (chips.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
        ) {
            chips.forEachIndexed { i, c ->
                if (i > 0) Spacer(Modifier.width(6.dp))
                VikiPosChip(c)
            }
        }
        Spacer(Modifier.height(6.dp))
    }
    AroundSpeakerText(
        text = cnJoinBody(segs),
        style = style,
        color = MaterialTheme.vikiColors.textPrimary,
        onSpeak = onSpeak,
    )
}

/** 拼写目标：只留字母、转小写（撇号 / 连字符 / 空格 / 句点都不参与比对） */
internal fun spellPlainOf(word: String): String = word.filter { it.isLetter() }.lowercase()

/**
 * 拼写题面掩码：逐位生成，字母是 `_`，撇号 / 连字符原样亮出来，空格渲染成一段明显空档，
 * 句点、逗号这类多余标点直接不出现在题面（用户只敲字母）。
 * `I'm fine.` → `_'_ ____`。
 */
internal fun spellMaskOf(word: String): String =
    word
        .trim()
        .mapNotNull { c ->
            when {
                c.isLetter() -> '_'
                c == ' ' || c == '\u00A0' -> ' '
                c == '\'' || c == '\u2019' -> '\''
                c == '-' || c == '\u2013' || c == '\u2014' -> '-'
                else -> null
            }
        }.joinToString("")

internal fun buildQuestions(
    pool: List<VikiWord>,
    mode: QuizMode,
    syllables: Map<String, String> = emptyMap(),
    images: Map<String, String> = emptyMap(),
    examples: Map<String, Pair<String, String>> = emptyMap(),
    count: Int = 10,
    /** 选择题选项个数（含正确项，默认 4） */
    options: Int = 4,
    /** 干扰项兜底：小范围（如只考当前计划）词太少时，从全库借几个不像的词凑够选项 */
    fallbackPool: List<VikiWord> = emptyList(),
): List<QuizQuestion> {
    if (pool.isEmpty()) return emptyList()
    // 拼写/听写只出「字母 + 空格 + 撇号 + 连字符」的词：撇号/连字符在题面直接亮出来、不用用户敲
    // （2026-12-09 用户定：全键盘去掉 - 和 ' 两键，答案里的这两个字符预先展示）；
    // 乱序只出「纯字母单词」：字母块塞不下标点。看图只出有图的词。
    val spellable = { w: VikiWord ->
        w.word.any { it.isLetter() } &&
            w.word.all { c -> c.isLetter() || c == ' ' || c == '\'' || c == '\u2019' || c == '-' }
    }
    val source =
        when (mode) {
            QuizMode.SPELL, QuizMode.DICTATION -> pool.filter { w -> spellable(w) }
            QuizMode.UNSCRAMBLE -> pool.filter { w -> w.word.all { it.isLetter() } }
            // 音节拼词只出「真能拆成两个以上音节」的词
            QuizMode.SYLLABLE ->
                pool.filter { w ->
                    splitSyllableChunks(w.word, syllables[w.word].orEmpty()).size >= 2
                }
            QuizMode.IMAGE -> pool.filter { images.containsKey(it.word.lowercase()) }
            // 例句填空只出「例句里真的出现这个词」的词，否则挖不出空
            QuizMode.EXAMPLE -> pool.filter { blankExample(it.word, examples[it.word]?.first.orEmpty()) != null }
            else -> pool
        }
    if (source.isEmpty()) return emptyList()
    val picked = source.shuffled(Random(System.currentTimeMillis())).take(count)
    return picked.map { w ->
        val syllable = syllables[w.word].orEmpty()
        // 题面 / 选项 / 朗读统一走中文词性口径（n. → 名词），别再让「n.」跑进题目和选项
        val meaning = meaningZh(w.pos, w.cn)
        val posZh = posCn(w.pos)
        val plain = spellPlainOf(w.word)
        val mask = spellMaskOf(w.word)
        when (mode) {
            QuizMode.SPELL ->
                QuizQuestion(w.word, meaning, posZh, syllable = syllable, spellPlain = plain, spellMask = mask)
            QuizMode.UNSCRAMBLE ->
                QuizQuestion(
                    w.word,
                    meaning,
                    posZh,
                    syllable = syllable,
                    letters = scrambleLetters(w.word),
                )
            QuizMode.SYLLABLE -> {
                val blocks = splitSyllableChunks(w.word, syllable)
                QuizQuestion(
                    w.word,
                    meaning,
                    posZh,
                    syllable = syllable,
                    syllableBlocks = blocks,
                    syllableChoices = buildSyllableChoices(blocks, syllableBank(syllables)),
                )
            }
            QuizMode.IMAGE ->
                QuizQuestion(
                    w.word,
                    meaning,
                    posZh,
                    (englishDistractors(w, pool, fallbackPool, options - 1) + w.word).distinct().shuffled(),
                    syllable,
                    image = images[w.word.lowercase()].orEmpty(),
                )
            QuizMode.DICTATION ->
                QuizQuestion(w.word, meaning, posZh, syllable = syllable, spellPlain = plain, spellMask = mask)
            QuizMode.CN_EN ->
                QuizQuestion(
                    w.word,
                    meaning,
                    posZh,
                    (englishDistractors(w, pool, fallbackPool, options - 1) + w.word).distinct().shuffled(),
                    syllable,
                )
            QuizMode.PRONUNCIATION -> {
                val pair = examples[w.word.lowercase()]
                val first = parseVikiExamples(pair?.first.orEmpty(), pair?.second.orEmpty()).firstOrNull()
                QuizQuestion(
                    w.word,
                    meaning,
                    posZh,
                    syllable = syllable,
                    exampleFull = first?.first.orEmpty(),
                    exampleCn = first?.second.orEmpty(),
                )
            }
            QuizMode.EXAMPLE -> {
                val (fullRaw, cnEx) = examples[w.word] ?: ("" to "")
                // 只留含目标词的第一句：3 句一起摊出来，句子里明摆着答案词。
                // 中文同理——取同一行的译文，别把三句译文都留下（英文一句 / 中文三句会对不上）。
                val pairs = parseVikiExamples(fullRaw, cnEx)
                val hit = pairs.indexOfFirst { containsWord(it.first, w.word) }
                val full = if (hit >= 0) pairs[hit].first else firstExampleSentence(w.word, fullRaw)
                val cnLine = if (hit >= 0) pairs[hit].second else cnEx
                QuizQuestion(
                    w.word,
                    meaning,
                    posZh,
                    (englishDistractors(w, pool, fallbackPool, options - 1) + w.word).distinct().shuffled(),
                    syllable,
                    exampleBlank = blankExample(w.word, full).orEmpty(),
                    exampleFull = full,
                    exampleCn = cnLine,
                )
            }
            else -> {
                // 干扰项：同册同词性优先 → 同册 → 同词性 → 全池 → 全库
                // 单复数变体（noodle/noodles）与同中文义的词不能互为干扰项，否则看中文/看图都分不出答案。
                val sameBook = pool.filter { !isSameAnswer(w, it) && it.bookCode == w.bookCode }
                val candidates =
                    sameBook.filter { it.pos == w.pos }.ifEmpty {
                        sameBook.ifEmpty {
                            pool
                                .filter { !isSameAnswer(w, it) && it.pos == w.pos }
                                .ifEmpty { pool.filter { !isSameAnswer(w, it) } }
                        }
                    }
                val want = (options - 1).coerceAtLeast(2)
                val distractors =
                    candidates.shuffled().map { meaningZh(it.pos, it.cn) }.distinct().take(want).let { picked ->
                        if (picked.size >= want) {
                            picked
                        } else {
                            // 2026-12-10：全库兜底改成惰性序列，凑够就停；原来把 3600+ 词
                            // 全量 meaningZh 解析一遍，主线程上要好几秒（点开始小测直接 ANR）
                            val extra =
                                fallbackPool
                                    .filter { !isSameAnswer(w, it) }
                                    .shuffled()
                                    .asSequence()
                                    .map { meaningZh(it.pos, it.cn) }
                                    .distinct()
                            (picked.asSequence() + extra).distinct().take(want).toList()
                        }
                    }
                QuizQuestion(
                    w.word,
                    meaning,
                    posZh,
                    (distractors + meaning).distinct().shuffled(),
                    syllable,
                )
            }
        }
    }
}

/** 全库音节块池：从所有 note 的音节字段里拆出干净的音节块，给混淆项用。 */
private fun syllableBank(syllables: Map<String, String>): List<String> =
    syllables.values
        .flatMap { it.split('-') }
        .map { it.trim() }
        .filter { it.isNotEmpty() && it.all { c -> c.isLetter() } }
        .distinct()

/**
 * 候选音节 = 正确块 + 混淆块，打乱。
 *
 * 2026-12-14 用户反馈「混淆度太低」：以前混淆块是从**别的词**的音节池里挑的，只对齐长度，
 * 首字母常常不同——different 拆成 dif-fer-ent，正确首块 `dif` 是场上唯一以 d 开头的块，
 * 孩子不听音也知道该先点它。改成优先用**形近改写**：保持首字母与长度，只动元音
 * （dif → daf/def/dof，differ → deffir 这种把 i、e 互换的），逼孩子真按读音判断。
 * 形近项不够再用全库同长块兜底。
 */
private fun buildSyllableChoices(
    blocks: List<String>,
    bank: List<String>,
): List<String> {
    val correct = blocks.map { it.lowercase() }.toSet()

    fun ok(s: String) = s.isNotEmpty() && s.lowercase() !in correct
    val fromFirst = lookAlikeVariants(blocks.firstOrNull().orEmpty()).filter(::ok)
    val fromOther = blocks.drop(1).flatMap { b -> lookAlikeVariants(b).filter(::ok) }
    val blockLens = blocks.map { it.length }.toSet()
    val bankSame = bank.filter { ok(it) && it.length in blockLens }
    val bankAny = bank.filter(::ok)
    val picks = mutableListOf<String>()

    fun fill(
        list: List<String>,
        limit: Int,
    ) {
        for (s in list.shuffled()) {
            if (picks.size >= limit) return
            if (picks.none { it.equals(s, ignoreCase = true) }) picks += s
        }
    }
    // 首块先来两个形近项：让「首字母是谁」不再是送分信息（用户原话：要出 deffir 这种）
    fill(fromFirst, 2)
    fill(fromOther, 3)
    if (picks.size < 2) fill(bankSame, 2)
    if (picks.size < 3) fill(fromFirst, 3)
    if (picks.size < 3) fill(bankSame, 3)
    if (picks.size < 3) fill(bankAny, 3)
    return (blocks + picks).shuffled()
}

/**
 * 形近改写：长度与首字母不变，只替换 / 互换元音。
 * different → dif 的候选 daf / def / dof；differ → deffir（i、e 互换）。
 * 没有元音的块（str、ght）返回空，交给全库同长块兜底。
 */
private fun lookAlikeVariants(block: String): List<String> {
    val lower = block.lowercase()
    if (lower.isEmpty()) return emptyList()
    val vowels = lower.indices.filter { lower[it] in "aeiou" }
    if (vowels.isEmpty()) return emptyList()
    val out = mutableListOf<String>()
    for (i in vowels) {
        for (v in "aeiou") {
            if (v == lower[i]) continue
            out +=
                StringBuilder(lower)
                    .apply { setCharAt(i, v) }
                    .toString()
        }
    }
    // 两个元音互换位置：differ → deffir、banana → benena 这类「看着像但读不对」的干扰
    if (vowels.size >= 2) {
        for (a in vowels.indices) {
            for (b in a + 1 until vowels.size) {
                val i = vowels[a]
                val j = vowels[b]
                val ca = lower[i]
                val cb = lower[j]
                if (ca == cb) continue
                out +=
                    StringBuilder(lower)
                        .apply {
                            setCharAt(i, cb)
                            setCharAt(j, ca)
                        }.toString()
            }
        }
    }
    // 兜底再卡一道长度：形态必须与正确块等宽，否则选项排版会跳行
    return out.distinct().filter { it != lower && it.length == lower.length }
}

/** 学习会话一次要用的三张表：音节 / 配图 / 例句 */
internal class QuizTables(
    val syllables: Map<String, String>,
    val images: Map<String, String>,
    val examples: Map<String, Pair<String, String>>,
)

internal suspend fun loadQuizTables(): QuizTables = QuizTables(loadSyllables(), loadImages(), loadExamples())

/**
 * 复习词产出题答错后的原地补答：同一道题、同一题型重出，只把提示加一级。
 * 和 [LookBackState] 的区别：不弹看卡、不降题型、不换题——孩子只需要再拼一次。
 */
internal data class InPlaceRetry(
    val item: StudyQuizItem,
    val attempt: Int,
    /** 先看一遍这张卡的背面再重拼（第一次答错给；之后直接重出题） */
    val card: Boolean = true,
)

/**
 * 答错回炉的现场状态：看卡 + 随后那道降档重考题。
 * asked=false 表示还停在看卡；true 表示正在重考。
 */
internal data class LookBackState(
    val word: String,
    val cn: String,
    val pos: String,
    val syllable: String,
    val exampleEn: String,
    val exampleCn: String,
    val retryMode: QuizMode,
    val retryQuestion: QuizQuestion,
    val index: Int,
    val total: Int,
    val asked: Boolean = false,
)

/**
 * 答错回炉：给同一个词换一个「更容易的认知型」题型再出一题。
 * 顺序固定 四选一 → 看中文选英文 → 听音辨义，跳过刚答错的那种；全都出不来就返回 null（直接放过）。
 */
internal fun buildLookBackRetry(
    word: VikiWord,
    tables: QuizTables,
    options: Int,
    avoid: QuizMode,
    fallbackPool: List<VikiWord>,
): Pair<QuizMode, QuizQuestion>? {
    val modes =
        listOf(QuizMode.CHOICE, QuizMode.CN_EN, QuizMode.LISTEN)
            .filter { it != avoid && (word.word.all { c -> c.isLetter() } || it != QuizMode.LISTEN) }
    for (m in modes) {
        val q =
            buildQuestions(
                listOf(word),
                m,
                tables.syllables,
                tables.images,
                tables.examples,
                count = 1,
                options = options,
                fallbackPool = fallbackPool,
            ).firstOrNull()
        if (q != null) return m to q
    }
    return null
}

/**
 * 补答提示，两级递进：
 * - level 1：每个音节只给首字母，其余用下划线（`h__ · l_`），能拼但要自己补；
 * - level 2：音节块全给、空格隔开（`hel · lo`），等于把答案拆开摆在眼前。
 * 没有音节数据时按整词处理（首字母 + 下划线 / 整词）。
 */
internal fun retryHintOf(
    word: String,
    syllable: String,
    level: Int,
): String {
    val chunks =
        syllable
            .split("-", "·")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf(word) }
    val joined = chunks.joinToString("")
    val usable = joined.equals(word, ignoreCase = true) && chunks.size <= word.length
    val parts = if (usable) chunks else listOf(word)
    val text =
        if (level <= 1) {
            parts.joinToString(" · ") { c -> c.take(1) + "_".repeat((c.length - 1).coerceAtLeast(0)) }
        } else {
            parts.joinToString(" · ")
        }
    return "提示：$text"
}

/**
 * 答错后的「看一遍这个词」卡：只讲清楚这个词是什么，不给做题入口之外的花活。
 * 看完必须点「看完了，再考一次」才继续，避免孩子直接跳过。
 */
@Composable
internal fun VikiLookBackCard(
    word: String,
    cn: String,
    pos: String,
    syllable: String,
    exampleEn: String,
    exampleCn: String,
    /** 顶部提示：外层已有进度条（如学习页）时传 null，不再重复显示「第 x / y 题 · 答错回炉」 */
    progressLabel: String?,
    speaker: VikiSpeaker,
    onContinue: () -> Unit,
    onQuit: () -> Unit,
    /** 独立小测里由本卡自己出退出钮；嵌在学习页里时外层已经有，不用再来一个 */
    showQuit: Boolean = true,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    val ctx = LocalContext.current
    LaunchedEffect(word) { speaker.speak(word) }
    // 看完了去重考 / 退出回炉卡：先掐掉还没播完的整词和例句
    DisposableEffect(word) { onDispose { speaker.stop() } }
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(colors.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = dims.screenEdge, vertical = dims.space8),
    ) {
        if (progressLabel != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showQuit) {
                    VikiQuitChip(onClick = onQuit)
                }
                Spacer(Modifier.weight(1f))
                Text(progressLabel, style = MaterialTheme.vikiType.t135, color = colors.textTertiary)
            }
        }
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(dims.space8),
        ) {
            Text("刚才这题答错了，先看一遍再考一次", style = MaterialTheme.vikiType.t135, color = colors.textTertiary)
            VikiWordHead(
                word = word,
                ipa = "",
                chunks = syllableChunks(word, syllable),
                onSpeak = { speaker.speak(word, force = true) },
                onSpeakChunk = { chunk, idx -> speaker.speakSyllable(chunk, word, idx) },
                bigInLookBack = true,
            )
            VikiSenseBlock(pos = pos, cn = cn, compact = true)
            // 例句与词卡背面同口径：ExampleEn / ExampleCn 按行一一对应，一句话一张卡（最多 3 条），
            // 每条右侧喇叭读这一句。原来整段丢进一张卡里 = 三句英文叠一起 + 三句中文叠一起。
            val examples = parseVikiExamples(exampleEn, exampleCn)
            if (examples.isNotEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(dims.space8),
                ) {
                    examples.forEach { example ->
                        VikiExampleCard(
                            en = example.first,
                            cn = example.second,
                            word = word,
                            onSpeak = { speaker.speak(example.first, force = true) },
                            compact = true,
                        )
                    }
                }
            }
            VikiSpeakChip(text = "再听一遍", onClick = { speaker.speak(word, force = true) })
        }
        VikiPrimaryButton(text = "看完了，再考一次", onClick = onContinue, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(dims.space8))
    }
}

/** 学习会话里的一道检测题 */
internal data class StudyQuizItem(
    val word: com.ichi2.anki.viki.StudyWord,
    val mode: QuizMode,
    val question: QuizQuestion,
)

/**
 * 把一组学习词排成检测题：复习词**一个词一道题**；新词**两道题**（1 道纯识别 + 1 道轻量输出）。
 * 题型按难度池随机抽、尽量不连着重复。
 * 规则：
 * - 新词第一次见也参与随机抽，但只从「入门」档的池子里抽；第一题固定是纯识别（看图 / 听音 / 选意思 / 中文找英文）；
 * - 新词第二题固定从轻量输出（乱序拼词 / 音节拼词）里抽，紧跟同词第一题；词组整句没有这种题就只出 1 道；
 * - 词组/整句只出认知类（选择题 / 听音辨义）；
 * - 音效关掉时不抽「听音辨义 / 听写」这两种靠耳朵的题（否则题面一片空白、点喇叭也没声）；
 * - 某题型对某个词出不来（没图、例句里没这个词）就换下一种，全都不行才退回选择题。
 */
internal suspend fun buildStudyQuizPlan(
    words: List<com.ichi2.anki.viki.StudyWord>,
    level: QuizLevel,
    library: VikiLibrary?,
    soundOn: Boolean = true,
    options: Int = 4,
    /** 每个词当前的掌握档（小写词形 → 0/1/2/3），用来决定这一题抽识别还是抽产出 */
    levels: Map<String, Int> = emptyMap(),
): List<StudyQuizItem> {
    if (words.isEmpty()) return emptyList()
    val tables = loadQuizTables()
    val full = library?.words.orEmpty()
    val out = mutableListOf<StudyQuizItem>()
    var last: QuizMode? = null

    /** 从给定池子里抽一道「能出得来」的题（出不来就换下一种）；全都不行返回 null */
    suspend fun pickOne(
        vw: VikiWord,
        pool: List<QuizMode>,
        avoidLast: QuizMode?,
    ): Pair<QuizMode, QuizQuestion>? {
        var picked: Pair<QuizMode, QuizQuestion>? = null
        VikiQuizLevel.pick(pool, avoidLast).forEach { m ->
            if (picked == null) {
                val q =
                    buildQuestions(
                        listOf(vw),
                        m,
                        tables.syllables,
                        tables.images,
                        tables.examples,
                        1,
                        options,
                        full,
                    ).firstOrNull()
                if (q != null) picked = m to q
            }
        }
        return picked
    }

    words.forEach { w ->
        val vw =
            full.firstOrNull { it.word.equals(w.word, ignoreCase = true) }
                ?: VikiWord(w.word, w.cn, w.pos, w.bookCode)
        // 新词第一次见也参与随机抽，只是限定在「入门」档的池子里（词组仍只出认知类）
        val basePool =
            if (w.isNew) {
                VikiQuizLevel.weightedPoolFor(QuizLevel.EASY, w.word)
            } else {
                VikiQuizLevel.weightedPoolFor(level, w.word)
            }
        // II / III 档的词优先抽产出题（拼写 / 听写），否则升级通道会被随机性堵死；
        // 0 / I 档优先抽识别题，别一上来就让人拼一个刚看过的词。
        // 「难度即上限」在这里自洽：难度池里没有产出题型（EASY），产出子池就是空的，自动退回识别池。
        val tier = levels[w.word.lowercase()] ?: 0
        val production = basePool.filter { it.countsForWeakProgress() }
        val light = basePool.filter { it.isLightOutput() }
        // 纯识别 = 既不算「写得出」，也不属于轻量输出（乱序 / 音节另有位置）
        val recognition = basePool.filter { !it.countsForWeakProgress() && !it.isLightOutput() }
        val tierPool =
            when {
                tier >= 2 -> production.ifEmpty { basePool }
                else -> recognition.ifEmpty { basePool }
            }
        val pool =
            if (soundOn) {
                tierPool
            } else {
                tierPool.filter { it != QuizMode.LISTEN && it != QuizMode.DICTATION }.ifEmpty { listOf(QuizMode.CHOICE) }
            }
        val first =
            pickOne(vw, pool, last) ?: (
                QuizMode.CHOICE to
                    (
                        buildQuestions(listOf(vw), QuizMode.CHOICE, tables.syllables, tables.images, tables.examples, 1, options, full)
                            .firstOrNull()
                            ?: QuizQuestion(
                                vw.word,
                                meaningZh(vw.pos, vw.cn),
                                posCn(vw.pos),
                                listOf(meaningZh(vw.pos, vw.cn)),
                            )
                    )
            )
        last = first.first
        out += StudyQuizItem(w, first.first, first.second)

        // —— 新词第二题：轻量输出（点块拼词），紧跟在同词的第一题后面 ——
        // 依据：新词只做 1 道识别题时，一节课下来对拼写零接触，第二天到期等于没见过字形。
        // 这里不给键盘（不用拼写 / 听写），也不计「会写」进度，只把「看一遍」升级成「动手拼一遍」。
        // 词组/整句没有轻量输出题（light 为空），自动跳过；题型出不来时 pickOne 返回 null 也跳过。
        if (w.isNew && light.isNotEmpty()) {
            val second = pickOne(vw, light, last)
            if (second != null) {
                last = second.first
                out += StudyQuizItem(w, second.first, second.second)
            }
        }
    }
    return out
}

/**
 * 看图选词的英文干扰项。
 *
 * 2026-12-14（音节题「混淆度太低」的举一反三）：原来三层筛选都只看「长度差 ≤ 6」，
 * 首字母/前缀完全不参与，`different` 的选项里常出现 `apple / bus / egg` 这种一眼可排除的词；
 * 长词宽松到 ±6 更是等于不设限。改成先按**形近度**排序再按层次取：
 * 形近度 = 长度差（权重 2）+ 同首字母（−3）+ 共同前缀长度（−1/字母），越小越像。
 * 层次：同册同词性 → 同册 → 同词性 → 全池+全库。长度差收紧到 max(2, len/2)（different=8 → ±4），
 * 凑不够才放宽。
 */
private fun stemOf(word: String): String {
    val sufs =
        arrayOf(
            "liness",
            "ness",
            "ment",
            "tion",
            "sion",
            "ance",
            "ence",
            "ity",
            "ive",
            "ous",
            "ent",
            "ant",
            "ing",
            "est",
            "er",
            "ed",
            "ly",
            "al",
            "ic",
            "ful",
            "less",
            "y",
        )
    var t = word.lowercase()
    while (true) {
        var hit = false
        for (suf in sufs) {
            if (t.length - suf.length >= 4 && t.endsWith(suf)) {
                t = t.dropLast(suf.length)
                hit = true
                break
            }
        }
        if (!hit) return t
    }
}

/**
 * 同一词干、只差后缀（different / difference / differently）才算同族；
 * 同源不同义的（difficult vs different）不算——它是好干扰项，要留着。
 */
private fun tooCloseToTarget(
    target: String,
    other: String,
): Boolean {
    val a = stemOf(target)
    val b = stemOf(other)
    return a == b && a.length >= 4
}

private val cnParenthetical = Regex("[（(][^）)]*[）)]")
private val cnSenseSplit = Regex("[\\n；;，,、/]+")
private val cnPosPrefix =
    Regex("^(?:n|v|vt|vi|adj|adv|prep|conj|pron|num|art|int|aux|phr)\\.\\s*", RegexOption.IGNORE_CASE)

/** 把中文释义拆成可单独作答的义项：去掉括号补充说明（如“（常用复数 noodles）”）和词性前缀。 */
private fun meaningSenses(cn: String): Set<String> =
    cn
        .replace(cnParenthetical, " ")
        .split(cnSenseSplit)
        .map {
            it
                .replace(cnPosPrefix, "")
                .trim()
                .trim('.', '。', ' ')
                .lowercase()
        }.filter { it.isNotEmpty() }
        .toSet()

/** 两个词是否共享至少一个中文义项（“面条”与“面条（常用复数 noodles）”算同一答案）。 */
private fun sharesMeaning(
    a: VikiWord,
    b: VikiWord,
): Boolean {
    val x = meaningSenses(a.cn)
    val y = meaningSenses(b.cn)
    return x.isNotEmpty() && y.isNotEmpty() && x.any { it in y }
}

/** 单复数只差 s/es/ies 的词不能互为选项：看图、看中文都分不出 noodle / noodles。 */
private fun isNumberVariant(
    a: String,
    b: String,
): Boolean {
    val x = a.trim().lowercase()
    val y = b.trim().lowercase()
    if (x.isEmpty() || y.isEmpty() || x == y) return false

    fun pluralOf(s: String): List<String> =
        buildList {
            add(s + "s")
            add(s + "es")
            if (s.length > 1 && s.endsWith("y") && s[s.length - 2] !in "aeiou") add(s.dropLast(1) + "ies")
        }
    return y in pluralOf(x) || x in pluralOf(y)
}

/** 同一个词、单复数变体、或共享中文义项，都不能同时出现在一道选择题里。 */
private fun isSameAnswer(
    target: VikiWord,
    other: VikiWord,
): Boolean =
    target.word.equals(other.word, ignoreCase = true) ||
        isNumberVariant(target.word, other.word) ||
        sharesMeaning(target, other)

private fun englishDistractors(
    w: VikiWord,
    pool: List<VikiWord>,
    fallback: List<VikiWord>,
    want: Int = 3,
): List<String> {
    val target = w.word.lowercase()
    val maxGap = maxOf(2, target.length / 2)

    fun isCandidate(other: VikiWord): Boolean =
        !other.word.equals(w.word, ignoreCase = true) &&
            !isNumberVariant(w.word, other.word) &&
            other.word.all { it.isLetter() }

    /** 越小越像：长度差 2 分 / 同首字母 −3 / 共同前缀每字母 −1 */
    fun shapeScore(s: String): Int {
        val t = s.lowercase()
        var score = kotlin.math.abs(t.length - target.length) * 2
        if (t.isNotEmpty() && target.isNotEmpty() && t[0] == target[0]) score -= 3
        var common = 0
        for (i in 0 until minOf(t.length, target.length)) {
            if (t[i] == target[i]) common++ else break
        }
        return score - common
    }

    /** 同层内：先筛长度差，再按形近度取，同分之间随机（每次出题不完全一样）
     *  同词干只差后缀的（different↔difference/differently）加 40 分压到最后，不剔除 */
    fun take(
        list: List<VikiWord>,
        limit: Int,
    ): List<String> =
        list
            .filter { isCandidate(it) && kotlin.math.abs(it.word.length - w.word.length) <= maxGap }
            .shuffled()
            .sortedBy { shapeScore(it.word) + if (tooCloseToTarget(target, it.word)) 40 else 0 }
            .map { it.word }
            .distinct()
            .take(limit)

    val picked =
        mutableListOf<String>().also { acc ->
            listOf(
                pool.filter { it.bookCode == w.bookCode && it.pos == w.pos },
                pool.filter { it.bookCode == w.bookCode },
                pool.filter { it.pos == w.pos },
                pool + fallback,
            ).forEach { layer ->
                if (acc.size < want) {
                    acc += take(layer, want - acc.size).filter { it !in acc }
                }
            }
        }
    if (picked.size >= want) return picked
    // 放宽长度限制兜底
    val relaxed =
        (pool + fallback)
            .filter { isCandidate(it) }
            .shuffled()
            .sortedBy { shapeScore(it.word) + if (tooCloseToTarget(target, it.word)) 40 else 0 }
            .map { it.word }
            .distinct()
            .filter { it !in picked }
    return (picked + relaxed).distinct().take(want)
}

/** 把单词字母打乱成块；保证至少和原顺序不同一次（单个字母的词原样返回） */
private fun scrambleLetters(word: String): List<Char> {
    // 字母块大小写与单词本身一致（用户要求：grandpa 就是小写，China 就带大写 C）
    val base = word.toList()
    if (base.size < 2) return base
    repeat(12) {
        val shuffled = base.shuffled(Random(System.nanoTime()))
        if (shuffled != base) return shuffled
    }
    return base.toMutableList().also {
        val t = it[0]
        it[0] = it[1]
        it[1] = t
    }
}

/**
 * 例句字段里常常是 3 句串在一起（每词 3 条例句，换行/空格分隔）。
 * 例句填空只留「含这个词的第一句」：其余句子原样带着答案词，摊在题面上等于把答案送出去，
 * 题面喇叭一读更是直接念出来（2026-12-10 真机发现）。
 */
private fun firstExampleSentence(
    word: String,
    example: String,
): String {
    if (example.isBlank()) return ""
    val re = Regex("\\b" + Regex.escape(word) + "\\b", RegexOption.IGNORE_CASE)
    val parts = example.split(Regex("[\\r\\n]+")).map { it.trim() }.filter { it.isNotEmpty() }
    val found = parts.firstOrNull { re.containsMatchIn(it) }
    if (found != null) return found
    // 没换行就按句末标点切
    return example
        .split(Regex("(?<=[.!?])\\s+"))
        .map { it.trim() }
        .firstOrNull { it.isNotEmpty() && re.containsMatchIn(it) }
        ?: example.trim()
}

/** 这句英文里有没有这个词（整词、不分大小写） */
private fun containsWord(
    text: String,
    word: String,
): Boolean = Regex("\\b" + Regex.escape(word) + "\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)

/** T4 例句填空：把例句里第一次出现的这个词挖成空；句子没出现该词返回 null（这类词不出题） */
private fun blankExample(
    word: String,
    example: String,
): String? {
    if (example.isBlank()) return null
    val match = Regex("\\b" + Regex.escape(word) + "\\b", RegexOption.IGNORE_CASE).find(example) ?: return null
    return example.replaceRange(match.range, "____")
}

enum class QuizMode(
    val label: String,
    val hint: String,
    /** 选型九宫格里的一行小字（设计稿 v15-quiz 的固定短句，比 [hint] 更短） */
    val hintShort: String = hint,
) {
    CHOICE("选择题", "看单词，选一个正确的意思", "看词选意思"),
    LISTEN("听音辨义", "只听发音，选一个正确的意思", "听音选意思"),
    IMAGE("看图选词", "看图，选出对应的英文单词", "看图选单词"),
    EXAMPLE("例句填空", "读句子，选出合适的英文单词", "补上缺的词"),
    CN_EN("看中文选词", "看中文，选出对应的英文单词", "中文找英文"),
    DICTATION("听写", "只听发音，把单词写出来", "听音写单词"),
    SPELL("拼写", "看中文，把单词拼出来", "按中文拼"),
    UNSCRAMBLE("乱序拼词", "把打乱的字母点成正确的单词", "字母重排"),
    SYLLABLE("音节拼词", "听读音，按顺序点音节拼出单词", "按音节拼"),
    PRONUNCIATION("跟读", "读出单词或例句，按发音打分，不影响复习", "读词或例句"),
}

/** 小测默认勾中的题型：设计稿高亮的就是第一行的三种认知题 */
internal val DEFAULT_QUIZ_MODES: Set<QuizMode> = setOf(QuizMode.CHOICE, QuizMode.LISTEN, QuizMode.IMAGE)

/** 上次勾选的题型存这里：下次进来直接选中用户最后一次选的那几种 */
private const val QUIZ_PREFS = "viki_quiz_prefs"
private const val KEY_QUIZ_MODES = "picked_modes"

/** 读上次勾的题型；没存过 / 存的是空（用户把全选取消了）都退回默认前三种 */
internal fun loadPickedModes(context: Context): Set<QuizMode> {
    val raw =
        context
            .getSharedPreferences(QUIZ_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_QUIZ_MODES, null)
            ?: return DEFAULT_QUIZ_MODES
    val picked = raw.split(',').mapNotNull { n -> QuizMode.entries.firstOrNull { it.name == n } }.toSet()
    return picked.ifEmpty { DEFAULT_QUIZ_MODES }
}

/** 记下这次勾的题型；空选不覆盖，免得下次进来一个都没勾、开始按钮还是灰的 */
internal fun savePickedModes(
    context: Context,
    modes: Set<QuizMode>,
) {
    if (modes.isEmpty()) return
    context
        .getSharedPreferences(QUIZ_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_QUIZ_MODES, modes.joinToString(",") { it.name })
        .apply()
}

/** 题型图标（全部走 VikiIcons 自绘，禁止 emoji / 系统图标） */
internal fun quizModeIcon(mode: QuizMode): ImageVector =
    when (mode) {
        QuizMode.CHOICE -> VikiIcons.copy
        QuizMode.LISTEN -> VikiIcons.speaker
        QuizMode.IMAGE -> VikiIcons.picture
        QuizMode.EXAMPLE -> VikiIcons.pencil
        QuizMode.CN_EN -> VikiIcons.leaf
        QuizMode.DICTATION -> VikiIcons.clock
        QuizMode.SPELL -> VikiIcons.grid
        QuizMode.UNSCRAMBLE -> VikiIcons.shuffle
        QuizMode.SYLLABLE -> VikiIcons.syllable
        QuizMode.PRONUNCIATION -> VikiIcons.speaker
    }

/**
 * 这个题型答对算不算「真的会写了」——只有自己把词产出出来的题型才算，
 * 也就是错题本推进「移出错题本」次数的那几种。学习会话与小测共用这一条口径。
 * 音节拼词按音节点选，本质仍是识别（2026-12-01 起不算输出型）。
 */
internal fun QuizMode.countsForWeakProgress(): Boolean = this == QuizMode.SPELL || this == QuizMode.DICTATION

/**
 * 轻量输出：点块拼词——乱序拼词（UNSCRAMBLE）与音节拼词（SYLLABLE）。
 *
 * 口径（2026-12-08 定）：**要动手拼，但不用键盘**。字母块 / 音节块都是摊开给的，
 * 靠的是「顺序」而不是「字形记忆」，所以不算「会写」（不进错题本毕业计数），
 * 但足以让新词在第一遍学的时候就把词的构成过一遍。
 * 新词学习固定配一道轻量输出题；复习词的题型仍按掌握档抽。
 */
internal fun QuizMode.isLightOutput(): Boolean = this == QuizMode.UNSCRAMBLE || this == QuizMode.SYLLABLE

/**
 * 产出型题的集合（写得出才算掌握）：拼写 / 听写。
 *
 * 乱序拼词（UNSCRAMBLE）与音节拼词（SYLLABLE）**不在此列**，它们属于「轻量输出」
 * （见 [isLightOutput]）：字母块是摊开给的，照着摆一遍不构成「写得出来」，
 * 因此只算识别。代价是错题本毕业会慢一点，这是有意的。
 */
internal fun QuizMode.countsAsProduction(): Boolean = countsForWeakProgress()

/**
 * 从集合里读 note 的图片字段（Word → Image 文件名），没有图的词不进这张表。
 * 失败返回空表：看图选词那档就自动没有题可出，不影响别的题型。
 */
internal suspend fun loadImages(): Map<String, String> =
    runCatching {
        val map = mutableMapOf<String, String>()
        withCol {
            db.query("select flds from notes").use { cur ->
                while (cur.moveToNext()) {
                    val f = (cur.getString(0) ?: "").split('\u001f')
                    // 字段序：Word / IPA / POS / CN / ExampleEn / ExampleCn / Image / ...
                    if (f.size > 6 && f[0].isNotBlank() && f[6].isNotBlank()) {
                        map[f[0].lowercase()] = f[6].trim()
                    }
                }
            }
        }
        map
    }.getOrDefault(emptyMap())

/** 从集合里读 note 的音节字段（Word → Syllable），失败就返回空表，不影响小测。 */
internal suspend fun loadSyllables(): Map<String, String> =
    runCatching {
        val map = mutableMapOf<String, String>()
        withCol {
            db.query("select flds from notes").use { cur ->
                while (cur.moveToNext()) {
                    val f = (cur.getString(0) ?: "").split('\u001f')
                    if (f.size > 9 && f[0].isNotBlank() && f[9].isNotBlank()) map[f[0]] = f[9]
                }
            }
        }
        map
    }.getOrDefault(emptyMap())

/** 从集合里读例句中英（Word → (ExampleEn, ExampleCn)），失败返回空表。 */
internal suspend fun loadExamples(): Map<String, Pair<String, String>> =
    runCatching {
        val map = mutableMapOf<String, Pair<String, String>>()
        withCol {
            db.query("select flds from notes").use { cur ->
                while (cur.moveToNext()) {
                    val f = (cur.getString(0) ?: "").split('\u001f')
                    if (f.size > 5 && f[0].isNotBlank() && f[4].isNotBlank()) {
                        map[f[0]] = f[4].trim() to f[5].trim()
                    }
                }
            }
        }
        map
    }.getOrDefault(emptyMap())

@Composable
fun VikiQuizScreen(
    library: VikiLibrary?,
    planCodes: Set<String> = emptySet(),
    onExit: () -> Unit,
    /** 错题本「拼一拼」：直接带这批词进指定题型，不走选型页 */
    startWords: List<String> = emptyList(),
    startMode: QuizMode? = null,
    /** 我的词本：范围选择器里可以点名哪一本 */
    wordbooks: List<Wordbook> = emptyList(),
    /**
     * 从哪条路径进来的：错题本 / 我的词本带词进来时，顶部范围胶囊默认就选中来源，
     * 不用再从「当前计划」手动切一次（2026-12-09 用户定）。
     */
    startScope: QuizScope? = null,
    /** 随 startScope = WORDBOOK 一起点名哪一本 */
    startBookId: String? = null,
    /** 从某册词表「小测这 N 个词」带进来的课次筛选；默认全部课次 */
    startPlacement: VikiPlacementFilter? = null,
    /** 系统返回键的退出请求计数器：与左上 ✕ 同一条路（弹确认，而不是静默退出） */
    backRequest: Int = 0,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    val ctx = LocalContext.current
    var mode by remember { mutableStateOf<QuizMode?>(null) }

    /**
     * 离开小测页：先把会话结账上报（`exit_reason=back`），再真正退出。
     * 会话已结束（做完看结果页后直接走）时 `end` 是空操作，不会重复发。
     */
    fun exitQuiz() {
        WordReport.end(ctx, "back")
        onExit()
    }

    /**
     * 每道题实际用的题型。小测支持一次勾多种题型混着出，所以题型是**逐题**的，
     * 不再是全局一个（`mode` 只留作"这轮有过题"的标记与兜底）。
     */
    var itemModes by remember { mutableStateOf<List<QuizMode>>(emptyList()) }

    /** 选型页勾中的题型：接着用户上次勾的走，没存过才用默认前三种 */
    var pickedModes by remember { mutableStateOf(loadPickedModes(ctx)) }
    var questions by remember { mutableStateOf<List<QuizQuestion>>(emptyList()) }
    var index by remember { mutableStateOf(0) }
    var correct by remember { mutableStateOf(0) }
    var finished by remember { mutableStateOf(false) }

    // 屏幕常亮：设置页开关生效于正在作答的小测会话（选型页/结算页不占用常亮）
    val keepScreenOn = remember { vikiKeepScreenOn(ctx) }
    val view = LocalView.current
    val wantKeepScreenOn = keepScreenOn && mode != null && !finished
    DisposableEffect(wantKeepScreenOn) {
        val previous = view.keepScreenOn
        view.keepScreenOn = wantKeepScreenOn
        onDispose { view.keepScreenOn = previous }
    }
    // 小测中途退出也要确认（和学一样，别一蹭就走）
    var confirmQuit by remember { mutableStateOf(false) }
    var syllables by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var images by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var examples by remember { mutableStateOf<Map<String, Pair<String, String>>>(emptyMap()) }
    // 小测范围：默认只考「当前计划」里的册；计划为空时退到全部已学。
    // 错题本 / 我的词本两个范围是用户显式点名要练的集合。
    var quizScope by remember {
        mutableStateOf(startScope ?: if (planCodes.isEmpty()) QuizScope.ALL else QuizScope.PLAN)
    }
    // 没选过词本（null）时，点「我的词本」先弹浮层挑一本，而不是默认拿第一本；
    // 从「我的词本」详情的「选题型再练」进来时，直接点名那本
    var scopeBookId by remember { mutableStateOf(startBookId) }
    // 课次级筛选（书 / 单元 / 课）：只在当前范围词池上求交集，不改计划、不写调度；切范围默认清空
    var placement by remember { mutableStateOf(startPlacement) }
    var weakWords by remember { mutableStateOf<Set<String>>(emptySet()) }
    var learnedWords by remember { mutableStateOf<Set<String>?>(null) }

    /** 本轮答错的词，结果页给「再练这几个」用 */
    var wrongWords by remember { mutableStateOf<List<String>>(emptyList()) }
    var pronRecords by remember { mutableStateOf<List<PronAttempt>>(emptyList()) }

    /**
     * 小测分组：先到先测，每组最多 [VikiQuizLevel.quizCount] 题（默认 10）。
     * roundLeft = 还没测到的词名队列；roundNo/roundTotal = 第几组/共几组。
     * 单组路径（错题本拼一拼等）保持 roundTotal = 0，不显示分组提示。
     */
    var roundLeft by remember { mutableStateOf<List<String>>(emptyList()) }
    var roundNo by remember { mutableStateOf(0) }
    var roundTotal by remember { mutableStateOf(0) }

    /** 本轮开始时间，结算页算「用时」用（重开一轮就重置） */
    var sessionStartAt by remember { mutableStateOf(System.currentTimeMillis()) }

    /** 刚毕业的词：拼一拼里跨天拼对第 2 次时轻提示一次 */
    var graduatedWord by remember { mutableStateOf<String?>(null) }

    /** 答错回炉：先看一遍这个词的卡，再换一档考一次（每个词每轮只回炉一次） */
    var lookBack by remember { mutableStateOf<LookBackState?>(null) }
    var retriedWords by remember { mutableStateOf<Set<String>>(emptySet()) }

    /** 后台建题中：挡住重复点击，按钮显成「正在出题…」 */
    var building by remember { mutableStateOf(false) }
    // 系统返回键：还没开考（选型页 / 刚进来）就直接回上一页，别问「还没做完」；开考后才弹确认
    // 注意只看「变化」：进入本页时 backRequest 可能已经是旧值（上一次按返回留下的计数），
    // 拿旧值当事件会把刚打开的选型页瞬间关掉。
    var seenBack by remember { mutableIntStateOf(backRequest) }
    LaunchedEffect(backRequest) {
        if (backRequest != seenBack) {
            seenBack = backRequest
            if (questions.isEmpty() || finished) exitQuiz() else confirmQuit = true
        }
    }
    val scope = rememberCoroutineScope()
    val scopePool =
        remember(library, planCodes, quizScope, scopeBookId, learnedWords, weakWords, wordbooks, startWords) {
            when (quizScope) {
                QuizScope.PLAN -> quizPool(library, planCodes, learnedWords)
                QuizScope.ALL -> quizPool(library, null, learnedWords)
                QuizScope.WEAK -> quizPool(library, null, null).filter { it.word.lowercase() in weakWords }
                QuizScope.WORDBOOK -> {
                    val words =
                        wordbooks
                            .firstOrNull { it.id == scopeBookId }
                            ?.words
                            ?.map { it.word.lowercase() }
                            .orEmpty()
                    quizPool(library, null, null).filter { it.word.lowercase() in words }
                }
                // 本页 N 词：来自词表/课次页的那一批词，不按是否学过滤（预习也能测）
                QuizScope.PAGE -> {
                    val wanted = startWords.map { it.trim().lowercase() }.toSet()
                    quizPool(library, null, null).filter { it.word.trim().lowercase() in wanted }
                }
            }
        }
    // 带词进来（错题本拼一拼 / 词本 / 词表命中）时在范围池内收窄到这批词；不越过范围池。
    // 从「本页词」进来后用户切去别的范围（全部已学/错题本/我的词本），不再拿本页词收窄。
    val basePool =
        remember(scopePool, startWords, startScope, quizScope) {
            when {
                startWords.isEmpty() -> scopePool
                quizScope == QuizScope.PAGE -> scopePool
                startScope == QuizScope.PAGE -> scopePool
                else -> {
                    val wanted = startWords.map { it.trim().lowercase() }.toSet()
                    scopePool.filter { it.word.trim().lowercase() in wanted }
                }
            }
        }
    val pool = remember(basePool, placement, library) { library?.filterByPlacement(basePool, placement) ?: basePool }
    val speaker = rememberVikiSpeaker()
    LaunchedEffect(confirmQuit) {
        if (confirmQuit) speaker.stop()
    }

    LaunchedEffect(Unit) {
        if (syllables.isEmpty()) syllables = loadSyllables()
        if (images.isEmpty()) images = loadImages()
        if (examples.isEmpty()) examples = loadExamples()
        learnedWords = loadLearnedWords()
        weakWords =
            runCatching { withContext(Dispatchers.IO) { VikiWeak.entries(ctx).map { it.word.lowercase() }.toSet() } }
                .getOrDefault(emptySet())
    }

    // 兜底：页面被移除却没走 exitQuiz（例如被上层直接销毁）时也结账，别把这段小测悬着
    DisposableEffect(Unit) {
        onDispose { WordReport.end(ctx, "back") }
    }

    fun start(
        next: QuizMode,
        only: List<String>? = null,
    ) {
        val source =
            if (only.isNullOrEmpty()) {
                pool
            } else {
                // 只练指定词：词库里有条目的才出题，顺序沿用传入顺序
                only.mapNotNull { raw -> library?.words?.firstOrNull { it.word.equals(raw, ignoreCase = true) } }
            }
        val qs =
            buildQuestions(
                source,
                next,
                syllables,
                images,
                examples,
                count = VikiQuizLevel.quizCount(ctx),
                options = VikiQuizLevel.optionCount(ctx),
                fallbackPool = library?.words.orEmpty(),
            )
        wrongWords = emptyList()
        pronRecords = emptyList()
        lookBack = null
        retriedWords = emptySet()
        roundLeft = emptyList()
        roundNo = 0
        roundTotal = 0
        mode = next
        itemModes = List(qs.size) { next }
        questions = qs
        index = 0
        correct = 0
        sessionStartAt = System.currentTimeMillis()
        finished = qs.isEmpty()
        // 2026-12-13：小测也建上报会话（type=quiz），做完/退出时结账给守护端
        if (qs.isNotEmpty()) WordReport.begin(ctx, "quiz")
    }

    /**
     * 多选题型混着出（2026-12-05 起小测的标准入口，见 v15-quiz 设计稿）。
     *
     * 出题顺序先说清楚：这一组词洗一遍，每个词只出一题（不再用 i % n 循环凑满 10 题，
     * 否则 19 个词测一轮只覆盖 10 个、还反复考同一个词）。题型按"每种先各来一道、
     * 剩下的随机"铺开再打乱，勾了几种都会尽量出现。某个题型对这个词出不了题，
     * 就地降级成选择题，不因为一种题型抽不出来就少一道题。
     */
    fun buildMixed(
        picks: Set<QuizMode>,
        only: List<String>? = null,
    ): Pair<List<QuizQuestion>, List<QuizMode>>? {
        val source =
            if (only.isNullOrEmpty()) {
                pool
            } else {
                only.mapNotNull { raw -> library?.words?.firstOrNull { it.word.equals(raw, ignoreCase = true) } }
            }
        if (source.isEmpty() || picks.isEmpty()) return null
        val options = VikiQuizLevel.optionCount(ctx)
        val fallbackPool = library?.words.orEmpty()
        val words = source.shuffled()
        // 每组最多 quizCount 题，词少于 quizCount 时按词数出，不重复抽词
        val count = minOf(VikiQuizLevel.quizCount(ctx), words.size)
        val picksList = picks.toList()
        val plan = ArrayList<QuizMode>(count)
        for (i in 0 until count) plan.add(if (i < picksList.size) picksList[i] else picksList.random())
        plan.shuffle()

        val qs = ArrayList<QuizQuestion>(count)
        val used = ArrayList<QuizMode>(count)
        for (i in 0 until count) {
            val w = words[i]
            var m = plan[i]
            var q =
                buildQuestions(listOf(w), m, syllables, images, examples, 1, options, fallbackPool)
                    .firstOrNull()
            if (q == null && m != QuizMode.CHOICE) {
                m = QuizMode.CHOICE
                q = buildQuestions(listOf(w), m, syllables, images, examples, 1, options, fallbackPool).firstOrNull()
            }
            qs.add(
                q
                    ?: QuizQuestion(
                        w.word,
                        meaningZh(w.pos, w.cn),
                        posCn(w.pos),
                        listOf(meaningZh(w.pos, w.cn)),
                    ),
            )
            used.add(m)
        }
        return qs to used
    }

    /**
     * 开始一组：queue 是这一轮还没测的词（已打乱），取最前面的 ≤quizCount 个出题，
     * 剩下的留在 roundLeft 里，结算页点「下一组」接着测。
     * 2026-12-10：建题整段挪到后台线程，主线程只负责落状态（防冷启动 ANR）。
     */
    fun launchGroup(
        picks: Set<QuizMode>,
        queue: List<String>,
        groupNo: Int,
        totalGroups: Int,
    ) {
        if (building || queue.isEmpty()) return
        building = true
        val thisGroup = queue.take(VikiQuizLevel.quizCount(ctx))
        val left = queue.drop(thisGroup.size)
        scope.launch {
            val built =
                try {
                    withContext(Dispatchers.Default) { buildMixed(picks, thisGroup) }
                } catch (e: Exception) {
                    null
                }
            building = false
            if (built == null) {
                questions = emptyList()
                finished = true
                return@launch
            }
            val (qs, used) = built
            wrongWords = emptyList()
            pronRecords = emptyList()
            lookBack = null
            retriedWords = emptySet()
            mode = picks.firstOrNull() ?: QuizMode.CHOICE
            itemModes = used
            questions = qs
            index = 0
            correct = 0
            sessionStartAt = System.currentTimeMillis()
            finished = qs.isEmpty()
            roundLeft = left
            roundNo = groupNo
            roundTotal = totalGroups
            if (qs.isNotEmpty()) WordReport.begin(ctx, "quiz")
        }
    }

    fun startMixed(
        picks: Set<QuizMode>,
        only: List<String>? = null,
    ) {
        if (building) return
        val queue = (if (only.isNullOrEmpty()) pool.map { it.word } else only).shuffled()
        if (queue.isEmpty() || picks.isEmpty()) return
        val per = VikiQuizLevel.quizCount(ctx)
        val total = (queue.size + per - 1) / per
        launchGroup(picks, queue, groupNo = 1, totalGroups = total)
    }

    // 错题本「拼一拼」上来就开考，不必先选题型；library 还没加载好时等它
    LaunchedEffect(library, startMode, startWords) {
        if (library != null && startMode != null && startWords.isNotEmpty() && mode == null && questions.isEmpty()) {
            start(startMode, startWords)
        }
    }

    /** 只练本轮答错的词：词库里有对应条目才练 */
    fun restartWrong() {
        val words = wrongWords.mapNotNull { raw -> library?.words?.firstOrNull { it.word.equals(raw, ignoreCase = true) } }
        if (words.isEmpty()) return
        val qs =
            buildQuestions(
                words,
                mode ?: QuizMode.CHOICE,
                syllables,
                images,
                examples,
                count = words.size,
                options = VikiQuizLevel.optionCount(ctx),
                fallbackPool = library?.words.orEmpty(),
            )
        questions = qs
        index = 0
        correct = 0
        sessionStartAt = System.currentTimeMillis()
        wrongWords = emptyList()
        pronRecords = emptyList()
        finished = qs.isEmpty()
        if (qs.isNotEmpty()) WordReport.begin(ctx, "quiz")
    }

    /** 进入下一题（回炉、正常答完都走这里，避免两处各写一遍边界判断） */
    fun advance() {
        speaker.stop()
        if (index + 1 >= questions.size) {
            finished = true
            // 做完就结账（exit_reason=normal），结果页停留不计入时长
            WordReport.end(ctx, "normal")
        } else {
            index++
        }
    }

    /**
     * 回到小测选型页换题型（2026-12-14 用户反馈：做到一半想换题型，只能一路退到词书 tab）。
     * 先给这一场结账（`exit_reason=back`），再把出题状态清回「还没出题」，题型勾选保留。
     * 只对「先看到选型页再开始」的入口给这一档；错题本「拼一拼」直接带题型进来的不再往回弹。
     */
    fun backToChooser() {
        speaker.stop()
        WordReport.end(ctx, "back")
        confirmQuit = false
        lookBack = null
        finished = false
        questions = emptyList()
        itemModes = emptyList()
        index = 0
        correct = 0
        wrongWords = emptyList()
        pronRecords = emptyList()
        retriedWords = emptySet()
        building = false
        mode = null
        roundLeft = emptyList()
        roundNo = 0
        roundTotal = 0
    }

    // 空闲守护：60 秒没有触控就弹「还在学习吗？」；小测不计时长，弹层只是一句提醒 + 出口
    val idleTracker = rememberVikiIdleTracker()
    var idleDialog by remember { mutableStateOf(false) }
    VikiIdleWatch(
        tracker = idleTracker,
        enabled = !idleDialog && !confirmQuit && mode != null && !finished,
        onIdle = {
            WordReport.pause(ctx)
            idleDialog = true
        },
    )

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(colors.background)
                .then(idleTracker.modifier)
                // 小测没有 Scaffold，必须自己让开状态栏与手势条，否则进度条会跑到状态栏后面
                .statusBarsPadding()
                .navigationBarsPadding(),
    ) {
        // 内容区自己让出左右边距，浮层（空闲提示）才能铺满整屏
        Box(Modifier.fillMaxSize().padding(horizontal = dims.screenEdge)) {
            val lb = lookBack
            when {
                mode == null ->
                    QuizChooser(
                        library = library,
                        basePool = basePool,
                        placement = placement,
                        onPlacement = { placement = it },
                        poolSize = pool.size,
                        hasPlan = planCodes.isNotEmpty() && startWords.isEmpty(),
                        pageWordsLabel = if (startScope == QuizScope.PAGE && startWords.isNotEmpty()) "本页 ${startWords.size} 词" else null,
                        scope = quizScope,
                        onScope = {
                            quizScope = it
                            // 换范围默认清空课次筛选，避免带着上一个范围的课次出现“0 词”假空态
                            placement = null
                        },
                        // 2026-12-14 真机：词书已经导入 21 本，只是这个范围还没学过词，
                        // 却提示「词书还没导入」，孩子以为要重新导入。按有无词书分开说。
                        noBooks = library == null || library.books.isEmpty(),
                        wordbooks = wordbooks,
                        scopeBookId = scopeBookId,
                        onScopeBook = { scopeBookId = it },
                        weakCount = weakWords.size,
                        selected = pickedModes,
                        onToggle = { m ->
                            pickedModes = if (m in pickedModes) pickedModes - m else pickedModes + m
                            // 每次勾选就记下来：下次打开 App 进来，还是这套
                            savePickedModes(ctx, pickedModes)
                        },
                        onStart = { startMixed(pickedModes) },
                        starting = building,
                        onBack = ::exitQuiz,
                    )
                lb != null && !lb.asked ->
                    VikiLookBackCard(
                        word = lb.word,
                        cn = lb.cn,
                        pos = lb.pos,
                        syllable = lb.syllable,
                        exampleEn = lb.exampleEn,
                        exampleCn = lb.exampleCn,
                        progressLabel = "第 ${lb.index + 1} / ${lb.total} 题 · 答错回炉",
                        speaker = speaker,
                        onContinue = { lookBack = lb.copy(asked = true) },
                        onQuit = {
                            speaker.stop()
                            confirmQuit = true
                        },
                    )
                lb != null ->
                    // 回炉重考：换了一档更容易的题，答对答错都收工，回到原来的进度
                    QuizRunner(
                        question = lb.retryQuestion,
                        mode = lb.retryMode,
                        index = lb.index,
                        total = lb.total,
                        speaker = speaker,
                        onAnswer = {
                            lookBack = null
                            advance()
                        },
                        onQuit = {
                            speaker.stop()
                            confirmQuit = true
                        },
                        lookBackOnWrong = false,
                        attemptKey = lb,
                    )
                finished ->
                    QuizResult(
                        ctx = ctx,
                        questions = questions,
                        correct = correct,
                        wrongWords = wrongWords,
                        itemModes = itemModes,
                        pronRecords = pronRecords,
                        usedSec = ((System.currentTimeMillis() - sessionStartAt) / 1000).toInt(),
                        groupNo = roundNo,
                        groupTotal = roundTotal,
                        nextGroupLeft = roundLeft.size,
                        onNextGroup = {
                            val picks =
                                if (pickedModes.isNotEmpty()) {
                                    pickedModes
                                } else {
                                    setOfNotNull(mode)
                                }
                            launchGroup(picks, roundLeft, roundNo + 1, roundTotal)
                        },
                        onRetry = {
                            if (pickedModes.isEmpty()) mode?.let { start(it) } else startMixed(pickedModes)
                        },
                        onRetryWrong = ::restartWrong,
                        onExit = ::exitQuiz,
                    )
                else -> {
                    // 逐题题型：混着出时每题可能不同
                    val qm = itemModes.getOrNull(index) ?: mode ?: QuizMode.CHOICE
                    if (qm == QuizMode.PRONUNCIATION) {
                        val q = questions[index]
                        var task by remember(index, q.word, learnedWords) { mutableStateOf<PronTask?>(null) }
                        LaunchedEffect(index, q.word, learnedWords) {
                            task =
                                withContext(Dispatchers.IO) {
                                    buildQuizPronTask(
                                        ctx,
                                        q,
                                        learnedWords?.contains(q.word.lowercase()) == true,
                                        examples,
                                        images,
                                        index,
                                        questions.size,
                                    )
                                }
                        }
                        // 上一题停留时提前预合成下一道跟读题的整句，切题后示范直接出声
                        LaunchedEffect(index, q.word, learnedWords, examples, images) {
                            val nextIdx = index + 1
                            val nextMode = itemModes.getOrNull(nextIdx) ?: mode
                            if (nextIdx < questions.size && nextMode == QuizMode.PRONUNCIATION) {
                                // 让当前题先发起合成/播放，再把下一句排进 Kokoro 单线程队列
                                kotlinx.coroutines.delay(1200)
                                val nq = questions[nextIdx]
                                val nextTask =
                                    withContext(Dispatchers.IO) {
                                        buildQuizPronTask(
                                            ctx,
                                            nq,
                                            learnedWords?.contains(nq.word.lowercase()) == true,
                                            examples,
                                            images,
                                            nextIdx,
                                            questions.size,
                                        )
                                    }
                                if (nextTask.kind == PronKind.SENTENCE) speaker.prefetchSentence(nextTask.targetText)
                            }
                        }
                        val tk = task
                        if (tk == null) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("正在准备跟读…", style = MaterialTheme.vikiType.t135, color = colors.textTertiary)
                            }
                        } else {
                            VikiPronScreen(
                                task = tk,
                                source = PronSource.QUIZ,
                                showTopBar = true,
                                progressIndex = index + 1,
                                progressTotal = questions.size,
                                onExit = {
                                    speaker.stop()
                                    confirmQuit = true
                                },
                                onFinished = { attempt ->
                                    pronRecords = pronRecords.filter { it.taskKey != attempt.taskKey } + attempt
                                    advance()
                                },
                            )
                        }
                    } else {
                        QuizRunner(
                            question = questions[index],
                            mode = qm,
                            index = index,
                            total = questions.size,
                            groupText = if (roundTotal > 1) "第$roundNo/$roundTotal 组" else null,
                            speaker = speaker,
                            onAnswer = { ok ->
                                val word = questions[index].word
                                // 推进「跨天写对几次算掌握」的只有真·产出型：拼写 / 听写，见 countsForWeakProgress()
                                val produced = qm.countsForWeakProgress()
                                if (ok) {
                                    correct++
                                } else {
                                    wrongWords = (wrongWords + word).distinct()
                                }
                                // 上报：这一题计入 answer_count / 有效时长 / 首答账本。
                                // 小测只考已学过的词，isNew 恒 false（新卡的完成量小测不计）
                                WordReport.onAnswer(ctx, isNew = false, isCorrect = ok, wordKey = word)
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        if (ok) {
                                            if (produced) {
                                                // 产出（拼写 / 听写）+1.0 分
                                                VikiMastery.markWriteScore(ctx, word, 2)
                                                if (VikiWeak.markOutputRight(ctx, word)) graduatedWord = word
                                            } else {
                                                // 识别类答对：跨天计 1 次（升到「认得出」）＋ 错题本侧的「认出✓」标记
                                                VikiMastery.markRecognizeRight(ctx, word)
                                                VikiWeak.markRecognized(ctx, word)
                                                // 轻量输出（乱序 / 音节）另算半级写作分
                                                if (qm.isLightOutput()) VikiMastery.markWriteScore(ctx, word, 1)
                                            }
                                        }
                                        // 2026-12-18：产出题写真实调度，识别选择题不写调度、不计目标；
                                        // 只有「写进调度且作答前属于今日到期盘」的复习词才计今日已复习。
                                        val outcome = VikiStudy.settleByWord(ctx, word, ok, produced = produced)
                                        if (outcome.countAsReview) {
                                            val book = library?.words?.firstOrNull { it.word.equals(word, ignoreCase = true) }?.bookCode
                                            WordReport.onWordSettled(
                                                ctx,
                                                isNew = false,
                                                ok = ok,
                                                wordKey = word,
                                                book = book,
                                                unit = book?.let { code -> library.unitOfWord(code, word) },
                                            )
                                        }
                                    }
                                }
                                // 答错先回炉：看一遍这个词，再换一档考一次（每个词每轮只回炉一次）
                                val vw = library?.words?.firstOrNull { it.word.equals(word, ignoreCase = true) }
                                val untouched = word.lowercase() !in retriedWords
                                val retry =
                                    if (!ok && vw != null && untouched) {
                                        val v = vw
                                        buildLookBackRetry(
                                            v,
                                            QuizTables(syllables, images, examples),
                                            VikiQuizLevel.optionCount(ctx),
                                            qm,
                                            library.words,
                                        )
                                    } else {
                                        null
                                    }
                                if (retry != null && vw != null) {
                                    val v = vw
                                    retriedWords = retriedWords + word.lowercase()
                                    lookBack =
                                        LookBackState(
                                            word = v.word,
                                            cn = v.cn,
                                            pos = v.pos,
                                            syllable = syllables[v.word.lowercase()].orEmpty(),
                                            exampleEn = examples[v.word.lowercase()]?.first.orEmpty(),
                                            exampleCn = examples[v.word.lowercase()]?.second.orEmpty(),
                                            retryMode = retry.first,
                                            retryQuestion = retry.second,
                                            index = index,
                                            total = questions.size,
                                        )
                                } else {
                                    advance()
                                }
                            },
                            onQuit = {
                                speaker.stop()
                                confirmQuit = true
                            },
                        )
                    }
                }
            }
            // 退出确认：与学习页同一套弹层（VikiQuitConfirmDialog），不再用系统 AlertDialog
            if (confirmQuit) {
                VikiQuitConfirmDialog(
                    title = "还没做完，要走吗？",
                    body = if (index > 0) "已经做了 $index 题，走了这次成绩就不算。" else "走了这次就不算了。",
                    stayLabel = "继续",
                    extraLabel = if (startMode == null) "换题型" else null,
                    onExtra = { backToChooser() },
                    onStay = { confirmQuit = false },
                    onQuit = {
                        confirmQuit = false
                        exitQuiz()
                    },
                )
            }

            // 毕业提示（§3.2 第 5 条）：拼一拼里跨天拼对第 2 次时轻提示
            graduatedWord?.let { word ->
                LaunchedEffect(word) {
                    kotlinx.coroutines.delay(2200)
                    graduatedWord = null
                }
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = dims.space24)
                            .clip(RoundedCornerShape(dims.tagCorner))
                            .background(colors.accentGreen)
                            .padding(horizontal = dims.space16, vertical = dims.space8),
                ) {
                    Text("「$word」学会啦", style = MaterialTheme.vikiType.t16, color = Color.White)
                }
            }
        }

        // 空闲浮层：接着做或退出（小测不计时长，pause/resume 对没有会话的情况是空操作）
        // 2026-12-14：改成页内浮层，并把空闲计时推到当下，避免关掉又立刻弹回来
        if (idleDialog) {
            VikiIdleOverlay(
                onContinue = {
                    idleTracker.bump()
                    idleDialog = false
                    WordReport.resume()
                },
                onQuit = {
                    idleDialog = false
                    exitQuiz()
                },
                verb = "做",
            )
        }
    }
}

@Composable
private fun QuizChooser(
    library: VikiLibrary?,
    /** 当前范围（已叠加带进来的词表）的词池，用来算课次级选项与交集词数 */
    basePool: List<VikiWord>,
    placement: VikiPlacementFilter?,
    onPlacement: (VikiPlacementFilter?) -> Unit,
    poolSize: Int,
    hasPlan: Boolean,
    /** 从词表/课次页带词进来时，首段胶囊显示「本页 N 词」并选中 PAGE 范围 */
    pageWordsLabel: String? = null,
    /** 一本词书都没有：只有这种情形才说「词书还没导入」 */
    noBooks: Boolean = false,
    scope: QuizScope,
    onScope: (QuizScope) -> Unit,
    wordbooks: List<Wordbook>,
    scopeBookId: String?,
    onScopeBook: (String) -> Unit,
    weakCount: Int,
    /** 勾中的题型（可多选）：点一下切换，不再是"点一下立刻开考" */
    selected: Set<QuizMode>,
    onToggle: (QuizMode) -> Unit,
    onStart: () -> Unit,
    /** 后台建题中（按钮变成「正在出题…」并且不可点） */
    starting: Boolean = false,
    onBack: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    val ctx = LocalContext.current
    // 「我的词本」换本浮层（点 ▾ 或还没选过词本时点文本）
    var pickerOpen by remember { mutableStateOf(false) }
    // 课次筛选抽屉（书 → 单元 → 课）
    var placementPickerOpen by remember { mutableStateOf(false) }
    // 横屏只有 ~490dp 高：页头 + 范围 + 规模卡就吃满了整屏，3×3 九宫格会被推到滚动区外
    // （2026-12-10 横屏实测：题面全看不见）。故横屏改成左右双栏——左「页头/范围/规模」，
    // 右「选题型九宫格」，两栏各自可滚；竖屏仍是原来的单列滚动。
    val landscape =
        LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    // 九宫格列数：竖屏 3×3「一屏看全」；横屏右栏较窄，还是 3 列（靠双栏腾出高度）
    val cols = 3
    val perGroup = VikiQuizLevel.quizCount(ctx)
    val groupCount = if (poolSize > 0) (poolSize + perGroup - 1) / perGroup else 0
    Column(modifier = Modifier.fillMaxSize()) {
        @Composable
        fun ChooserInfo() {
            Spacer(Modifier.height(if (landscape) 2.dp else dims.space8))
            // 页头：返回固定在左上角（全 App 二级页统一）
            // 2026-12-07 统一：副标并回页头（B2 13.5 + text-2），原来单独一行 caption/text-3、且顶部空 24dp
            VikiPageHeader(
                title = "小测",
                onBack = onBack,
                subtitle = "只练习，不计入学习时长；答对答错会写进复习计划",
            )
            // 范围四选一：v15 / ref-01 都是「一条白胶囊容器 + 内部四段」，只有选中那段铺橙色块，
            // 段与段之间不画描边。容器总高保持 56dp（触控口径），内段视觉块 48dp。
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(colors.surface)
                        .border(BorderStroke(1.dp, colors.outline), RoundedCornerShape(28.dp))
                        .padding(4.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxSize()) {
                    // 来自词表/课次页时，第一段换成「本页 N 词」（不按是否学过筛，预习也能测），
                    // 保留四段布局；其余场景仍是「当前计划」。
                    if (pageWordsLabel != null) {
                        ScopeChip(
                            pageWordsLabel,
                            selected = scope == QuizScope.PAGE,
                            modifier = Modifier.weight(1f),
                        ) { onScope(QuizScope.PAGE) }
                    } else {
                        ScopeChip(
                            "当前计划",
                            selected = scope == QuizScope.PLAN,
                            modifier = Modifier.weight(1f),
                        ) { onScope(QuizScope.PLAN) }
                    }
                    ScopeChip("全部已学", selected = scope == QuizScope.ALL, modifier = Modifier.weight(1f)) {
                        onScope(QuizScope.ALL)
                    }
                    ScopeChip("错题本 $weakCount", selected = scope == QuizScope.WEAK, modifier = Modifier.weight(1f)) {
                        onScope(QuizScope.WEAK)
                    }
                    // 「我的词本」：文本区点一下就用当前这本，右边 ▾ 单独一块才弹换本浮层。
                    // 文字和箭头拆成两个点击区（和选项/小喇叭同一套做法），免得想换本却把范围切走。
                    val currentBook = wordbooks.firstOrNull { it.id == scopeBookId }
                    WordbookScopeChip(
                        label = currentBook?.name ?: "我的词本",
                        selected = scope == QuizScope.WORDBOOK,
                        onSelectText = {
                            if (currentBook == null) pickerOpen = true else onScope(QuizScope.WORDBOOK)
                        },
                        onOpenPicker = { pickerOpen = true },
                        // 比前三段略宽一点：给右侧 ▾ 留出真正的 44dp 布局宽，触控盒不再溢出胶囊
                        modifier = Modifier.weight(1.2f),
                    )
                }
            }
            // 课次级筛选（轻量单行）：默认全部课次；选中后暖橙高亮并带独立 ✕ 一键清除
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                val placementText = placement?.let { library?.placementLabel(it) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(if (placement != null) colors.highlight else colors.surface)
                            .border(
                                1.dp,
                                if (placement != null) colors.primary else colors.outline,
                                RoundedCornerShape(24.dp),
                            ).clickable { placementPickerOpen = true }
                            .padding(start = 14.dp, end = 8.dp),
                ) {
                    Text(
                        if (placementText == null) "课次：全部课次" else "课次：$placementText",
                        style =
                            MaterialTheme.vikiType.t135.copy(
                                fontWeight =
                                    if (placement !=
                                        null
                                    ) {
                                        FontWeight.Bold
                                    } else {
                                        FontWeight.Normal
                                    },
                            ),
                        color = if (placement != null) colors.primaryDark else colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            VikiIcons.chevron,
                            contentDescription = "选择课次",
                            tint = if (placement != null) colors.primaryDark else colors.textTertiary,
                            modifier = Modifier.rotate(90f).size(18.dp),
                        )
                    }
                }
                if (placement != null) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(colors.surface)
                                .border(1.dp, colors.outline, CircleShape)
                                .clickable { onPlacement(null) },
                    ) {
                        Icon(VikiIcons.close, contentDescription = "清除课次筛选", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            }
            if (placementPickerOpen && library != null) {
                QuizLessonPickerSheet(
                    library = library,
                    basePool = basePool,
                    selected = placement,
                    onPick = { onPlacement(it) },
                    onDismiss = { placementPickerOpen = false },
                )
            }
            // 第一次点（或还没选过词本时）：直接弹浮层挑一本，挑完顺手把范围切到「我的词本」
            if (pickerOpen) {
                VikiWordbookPickerSheet(
                    books = wordbooks,
                    selectedId = scopeBookId,
                    onPick = { id ->
                        pickerOpen = false
                        onScopeBook(id)
                        onScope(QuizScope.WORDBOOK)
                    },
                    onDismiss = { pickerOpen = false },
                )
            }
            // 规模信息（设计稿是一张浅橙卡：大字报"共 N 个词"，后面跟"可以练，一次 10 题"）
            VikiCard(
                tone = VikiTone.Orange,
                contentPaddingH = 17.dp,
                contentPaddingV = if (landscape) 9.dp else 14.dp,
            ) {
                if (poolSize > 0) {
                    Row {
                        Text(
                            "共 $poolSize 个词",
                            style = MaterialTheme.vikiType.t20,
                            color = colors.textPrimary,
                            modifier = Modifier.alignByBaseline(),
                        )
                        Text(
                            " 可以练，每组最多 $perGroup 题",
                            style = MaterialTheme.vikiType.t135,
                            color = colors.textSecondary,
                            modifier = Modifier.alignByBaseline(),
                        )
                    }
                    // 横屏左栏高度紧，这行小字省掉（页头副标已交代「答对答错会写进复习计划」）
                    if (!landscape) {
                        Text(
                            if (groupCount > 1) {
                                "共 $groupCount 组：每组做完点「下一组」，接着测剩下的词"
                            } else {
                                "抽到哪题算哪题，答对不涨星、答错会进错题本"
                            },
                            style = MaterialTheme.vikiType.t12,
                            color = colors.textTertiary,
                            modifier = Modifier.padding(top = 3.dp),
                        )
                    }
                } else {
                    Text(
                        // 空的原因不同，提示也不能共用一句：词本空 ≠ 词书没导入 ≠ 课次筛出 0 词
                        when {
                            basePool.isEmpty() && scope == QuizScope.WORDBOOK ->
                                when {
                                    wordbooks.isEmpty() -> "还没有词本，先去「词书 → 我的词本」建一本"
                                    scopeBookId == null -> "先点「我的词本」右边的 ▾ 选一本"
                                    else -> "这本词本还是空的：学习卡右上角点 ☆ 收词，或者进词本点「粘贴导入」"
                                }
                            basePool.isEmpty() && scope == QuizScope.WEAK -> "错题本是空的：小测里答错的词会自动攒进来"
                            noBooks -> "词书还没导入，先去词书页看看"
                            basePool.isEmpty() -> "这个范围还没学过词：先去学几个，或者换个范围再试"
                            placement != null ->
                                "当前范围里没有「${library?.placementLabel(placement).orEmpty()}」的可练词：换个范围或清除课次"
                            else -> "这个范围还没学过词：先去学几个，或者换个范围再试"
                        },
                        style = MaterialTheme.vikiType.t135,
                        color = colors.textSecondary,
                    )
                }
            }
        }

        @Composable
        fun ChooserGrid() {
            // 选题型：可多选，右上角报"已选 N 种"
            // 横屏右栏高度吃紧，这行标题省掉（底部动作条上方本来就写着「已选 N 种」）
            if (!landscape) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "选题型",
                        style = MaterialTheme.vikiType.t20,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f).alignByBaseline(),
                    )
                    Text(
                        "已选 ${selected.size} 种",
                        style = MaterialTheme.vikiType.t135,
                        color = colors.textTertiary,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
            }
            // 三列九宫格：竖屏 3×3 一屏看全（设计稿）；横屏右栏垂直空间只有 ~260dp，
            // 卡片压紧（图标 22 / 上下内边距 8 / 不吃 hint 行），保证 3×3 也一屏看全
            QuizMode.entries.chunked(cols).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                    row.forEach { m ->
                        val on = m in selected
                        VikiCard(
                            modifier = Modifier.weight(1f),
                            selected = on,
                            fillOverride = if (on) colors.highlight else colors.surface,
                            contentPaddingH = 6.dp,
                            contentPaddingV = if (landscape) 8.dp else 12.dp,
                            onClick = { onToggle(m) },
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    quizModeIcon(m),
                                    contentDescription = null,
                                    tint = if (on) colors.primaryDark else colors.textSecondary,
                                    modifier = Modifier.size(if (landscape) 22.dp else 26.dp),
                                )
                                Spacer(Modifier.height(if (landscape) 4.dp else 7.dp))
                                Text(
                                    m.label,
                                    style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.ExtraBold),
                                    color = if (on) colors.primaryDark else colors.textPrimary,
                                    maxLines = 1,
                                )
                                if (!landscape) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        m.hintShort,
                                        style = MaterialTheme.vikiType.t12,
                                        color = colors.textTertiary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                    // 行不满 cols 列时补空位，保持卡片等宽（竖屏 9 种正好 3×3，横屏 5+4）
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }

            Spacer(Modifier.height(dims.space16))
        }
        if (landscape) {
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(dims.cardGap),
            ) {
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(dims.cardGap),
                ) {
                    ChooserInfo()
                }
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(dims.cardGap),
                ) {
                    ChooserGrid()
                }
            }
        } else {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(dims.cardGap),
            ) {
                ChooserInfo()
                ChooserGrid()
            }
        }
        // 动作条贴底（2026-12-09 批 3，P1-5）：有底部动作条的页一律贴底，不跟着内容浮在半屏
        val totalQ = if (poolSize > 0) poolSize else VikiQuizLevel.quizCount(ctx)
        Text(
            if (selected.isEmpty()) {
                "至少选一种题型"
            } else if (groupCount > 1) {
                "已选 ${selected.size} 种 · 共 $totalQ 题 · 分 $groupCount 组（每组 $perGroup 题）· 约 ${etaMinutesForQuiz(totalQ).coerceAtLeast(1)} 分钟"
            } else {
                "已选 ${selected.size} 种 · $totalQ 题 · 约 ${etaMinutesForQuiz(totalQ).coerceAtLeast(1)} 分钟"
            },
            style = MaterialTheme.vikiType.t135,
            color = if (selected.isEmpty()) colors.coral else colors.textTertiary,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp),
            textAlign = TextAlign.Center,
        )
        Box(Modifier.fillMaxWidth()) {
            VikiPrimaryButton(
                text = if (starting) "正在出题…" else "开始小测",
                onClick = onStart,
                enabled = poolSize > 0 && selected.isNotEmpty() && !starting,
            )
        }
        Spacer(Modifier.height(dims.space8))
    }
}

/**
 * 小测课次抽屉：按「当前范围词池」里实际出现的书 → 单元 → 课次逐级选，所有数量都是
 * 当前范围词池与该选项的交集词数。只筛小测池，不改学习计划、词书勾选或调度。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuizLessonPickerSheet(
    library: VikiLibrary,
    basePool: List<VikiWord>,
    selected: VikiPlacementFilter?,
    onPick: (VikiPlacementFilter?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val bookCodes =
        remember(library, basePool) {
            basePool
                .map { it.bookCode }
                .distinct()
                .filter { code ->
                    val book = library.bookOf(code) ?: return@filter false
                    (book.units.isNotEmpty() || book.hasLessons) &&
                        library.countInPlacement(basePool, VikiPlacementFilter(code)) > 0
                }
        }
    var bookCode by remember(selected, bookCodes) {
        mutableStateOf(selected?.bookCode?.takeIf { it in bookCodes } ?: bookCodes.firstOrNull())
    }
    var unit by remember(selected, bookCode) {
        mutableStateOf(selected?.takeIf { it.bookCode == bookCode }?.unit)
    }
    var lesson by remember(selected, bookCode, unit) {
        mutableStateOf(selected?.takeIf { it.bookCode == bookCode && it.unit == unit }?.lesson)
    }
    val book = bookCode?.let { library.bookOf(it) }
    val bookTotal = bookCode?.let { library.countInPlacement(basePool, VikiPlacementFilter(it)) } ?: 0
    val unitCounts =
        remember(library, basePool, bookCode) {
            bookCode
                ?.let { code ->
                    library
                        .unitCountsOfBook(code)
                        .map { (u, _) ->
                            u to library.countInPlacement(basePool, VikiPlacementFilter(code, u))
                        }.filter { it.second > 0 }
                }.orEmpty()
        }
    val unitBase = remember(bookCode, library) { bookCode?.let { library.unitBaseOfBook(it) } ?: 1 }
    val lessonCounts =
        remember(library, basePool, bookCode, unit, book) {
            val code = bookCode
            val u = unit
            if (code == null || u == null || book?.hasLessons != true) {
                emptyList()
            } else {
                library
                    .lessonCountsOfBook(code, u)
                    .map { (l, _) ->
                        l to library.countInPlacement(basePool, VikiPlacementFilter(code, u, l))
                    }.filter { it.second > 0 }
            }
        }
    val unitTotal = unit?.let { u -> unitCounts.firstOrNull { it.first == u }?.second ?: 0 } ?: 0
    val pickNow = {
        val code = bookCode
        val filter = code?.let { VikiPlacementFilter(it, unit, if (unit == null) null else lesson) }
        onPick(filter)
    }

    VikiBottomSheet(onDismissRequest = onDismiss, showHandle = false, showOutline = false) {
        Column(modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        "按课次筛选",
                        style = MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.ExtraBold),
                        color = colors.textPrimary,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "只筛当前范围的小测词 · 不影响学习计划",
                        style = MaterialTheme.vikiType.t135,
                        color = colors.textTertiary,
                    )
                }
                Box(
                    modifier = Modifier.size(56.dp).clip(CircleShape).clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(colors.surface)
                                .border(BorderStroke(1.dp, colors.outline), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(VikiIcons.close, contentDescription = "关闭", tint = colors.textPrimary, modifier = Modifier.size(20.dp))
                    }
                }
            }
            Spacer(Modifier.height(14.dp))

            if (bookCodes.isEmpty() || book == null) {
                Text(
                    "当前范围的词还没有分单元或课次，暂时不能按课次筛",
                    style = MaterialTheme.vikiType.t16,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                if (bookCodes.size > 1) {
                    Text("词书", style = MaterialTheme.vikiType.t135, color = colors.textTertiary)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        bookCodes.forEach { code ->
                            val title = library.bookTitle(code)
                            val n = library.countInPlacement(basePool, VikiPlacementFilter(code))
                            QuizFilterChip(
                                label = "$title · $n",
                                selected = bookCode == code,
                                onClick = {
                                    bookCode = code
                                    unit = null
                                    lesson = null
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                } else {
                    Text(
                        "《${book.title}》 · 当前范围共 $bookTotal 个词",
                        style = MaterialTheme.vikiType.t135,
                        color = colors.textSecondary,
                    )
                    Spacer(Modifier.height(10.dp))
                }

                if (unitCounts.isNotEmpty()) {
                    Text("单元", style = MaterialTheme.vikiType.t135, color = colors.textTertiary)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        QuizFilterChip(
                            label = "整本 · $bookTotal",
                            selected = unit == null,
                            onClick = {
                                unit = null
                                lesson = null
                            },
                        )
                        unitCounts.forEach { (u, n) ->
                            QuizFilterChip(
                                label = "${unitLabel(u, unitBase)} · $n",
                                selected = unit == u,
                                onClick = {
                                    unit = u
                                    lesson = null
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                } else {
                    Text("这本书在当前范围里没有可再细分的单元", style = MaterialTheme.vikiType.t12, color = colors.textTertiary)
                    Spacer(Modifier.height(14.dp))
                }

                if (unit != null && lessonCounts.isNotEmpty()) {
                    Text("课次（${unitLabel(unit!!, unitBase)}）", style = MaterialTheme.vikiType.t135, color = colors.textTertiary)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        QuizFilterChip(
                            label = "整个单元 · $unitTotal",
                            selected = lesson == null,
                            onClick = { lesson = null },
                        )
                        lessonCounts.forEach { (l, n) ->
                            QuizFilterChip(
                                label = "${lessonLabel(l)} · $n",
                                selected = lesson == l,
                                onClick = { lesson = l },
                            )
                        }
                    }
                } else if (unit != null) {
                    Text("选中的单元没有课次级数据，按整个单元小测", style = MaterialTheme.vikiType.t12, color = colors.textTertiary)
                }
            }

            Spacer(Modifier.height(8.dp))
            VikiPracticeActionBar(
                primaryText = "确定",
                onPrimary = {
                    pickNow()
                    onDismiss()
                },
                secondaryText = "清除筛选",
                onSecondary = {
                    onPick(null)
                    onDismiss()
                },
                enabled = bookCode != null,
            )
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun QuizFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(if (selected) colors.highlight else colors.surface)
                .border(
                    1.dp,
                    if (selected) colors.primary else colors.outline,
                    RoundedCornerShape(24.dp),
                ).clickable { onClick() }
                .padding(horizontal = 14.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.vikiType.t16.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal),
            color = if (selected) colors.primaryDark else colors.textPrimary,
            maxLines = 1,
        )
    }
}

@Composable
private fun ScopeChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .fillMaxHeight()
                .clip(RoundedCornerShape(24.dp))
                .background(if (selected) colors.primary else Color.Transparent)
                .clickable { onClick() },
    ) {
        Text(
            label,
            style = MaterialTheme.vikiType.t135,
            color = if (selected) Color.White else colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 3.dp),
        )
    }
}

/**
 * 「我的词本」范围芯片：左边文字（点一下 = 用当前这本），右边 ▾（点一下 = 弹浮层换本）。
 * 两块是独立点击区，跟「选项 / 小喇叭」同一个做法，避免换本时误把范围切走。
 */
@Composable
private fun WordbookScopeChip(
    label: String,
    selected: Boolean,
    onSelectText: () -> Unit,
    onOpenPicker: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.vikiColors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxHeight()
                .clip(RoundedCornerShape(24.dp))
                .background(if (selected) colors.primary else Color.Transparent),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable { onSelectText() },
        ) {
            Text(
                label,
                style = MaterialTheme.vikiType.t135,
                color = if (selected) Color.White else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .width(44.dp)
                    .fillMaxHeight()
                    .clickable { onOpenPicker() },
        ) {
            // 与词书 tab「我的词本」卡右侧同一套样式：VikiIcons.chevron 旋转 90° 当 ▾，16dp、主色 55% 透明
            Icon(
                VikiIcons.chevron,
                contentDescription = "换一本",
                tint = if (selected) Color.White.copy(alpha = 0.85f) else colors.primary.copy(alpha = 0.55f),
                modifier = Modifier.rotate(90f).size(16.dp),
            )
        }
    }
}

@Composable
internal fun QuizRunner(
    question: QuizQuestion,
    mode: QuizMode,
    index: Int,
    total: Int,
    /** 多组小测时右上角显示「第 1/2 组」；单组传 null */
    groupText: String? = null,
    speaker: VikiSpeaker,
    onAnswer: (Boolean) -> Unit,
    onQuit: () -> Unit,
    /** 学习会话自己画了进度条，这里关掉避免两行 */
    showProgress: Boolean = true,
    /** 回炉重考那一次没有再「看一遍」可走：答错就是收工，按钮文案退回「下一题」 */
    lookBackOnWrong: Boolean = true,
    /** 补答提示（第 1 次给音节骨架、第 2 次给完整音节块），空字符串就是不提示 */
    hint: String = "",
    /**
     * 同一道题重出时用来重置作答状态（原地补答 / 回炉重考会复用同一个 question 对象，
     * 只按 question 做 key 会让 submitted 一直挂着，按钮点不动）。换一次重答就换一个 key。
     */
    attemptKey: Any = question,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    // 手机横屏（914 x 411dp）：「题面 + 4 个选项」按竖屏尺寸排下来，一屏只看得见 1 个选项，
    // 其余全靠滚动（2026-12-12 手机横屏实测）。矮屏横屏把选项行和题面各压一档，四选项一屏看全。
    val shortLand =
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE &&
            LocalConfiguration.current.screenHeightDp < 520
    val beepCtx = LocalContext.current
    var chosen by remember(attemptKey) { mutableStateOf(-1) }
    var revealed by remember(attemptKey) { mutableStateOf(false) }
    val shake = remember(attemptKey) { Animatable(0f) }
    var spelled by remember(attemptKey) { mutableStateOf("") }
    // 切题输入锁：上一题底部的倒计时/下一题按钮和新题键盘在同一位置，
    // 连点/收手慢的半拍会落到新题首键（2026-12-17 pizza→pork 首格残留 b）。
    // 每题出现后 300ms 内不接收键盘输入，避免跨题误触。
    var inputReady by remember(attemptKey) { mutableStateOf(false) }
    LaunchedEffect(attemptKey) {
        inputReady = false
        delay(300)
        inputReady = true
    }
    // 填写类：填满后再等 300ms 才落判，给手滑留一个回神窗口
    var judged by remember(attemptKey) { mutableStateOf(false) }
    // 乱序拼词：已点选的字母块下标（按点选顺序）；音节拼词复用同一个
    var picked by remember(attemptKey) { mutableStateOf<List<Int>>(emptyList()) }
    // 看图选词：图片解码结果
    var bitmap by remember(attemptKey) { mutableStateOf<ImageBitmap?>(null) }
    // 答对后的 3 秒倒计时：held = 用户点了屏幕别处停住
    var held by remember(attemptKey) { mutableStateOf(false) }
    var remaining by remember(attemptKey) { mutableLongStateOf(NEXT_COUNTDOWN_MS) }
    // 一题只交一次：倒计时到点与点按钮可能撞在同一帧
    var submitted by remember(attemptKey) { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    // 答对/答错给一声短音效（音效开关关掉就不响）
    val answer: (Boolean) -> Unit = { ok ->
        VikiBeep.play(beepCtx, ok)
        VikiStars.bump(beepCtx, ok)
        onAnswer(ok)
    }
    val finish: (Boolean) -> Unit = { ok ->
        if (!submitted) {
            submitted = true
            answer(ok)
        }
    }

    // 2026-12-10 用户定：首字母只在题面文字里提示，输入格里不预填 —— 让孩子从第一个字母
    // 开始亲手敲，整词字母都过一遍手，不靠「首字母已给」捡便宜（听写本来也不给提示）。
    // 2026-12-09 用户定：键盘只留字母，- / ' 这类标点由题面预置展示，用户只敲字母、不分大小写。
    // spellPlain = 只含字母的小写目标串（判对用）；spellMask = 题面逐位掩码（字母位 '_'，空格与标点原样）。
    val spellTarget = question.spellPlain.ifBlank { spellPlainOf(question.word) }
    // 题面大小写：判对不分大小写，但格子里要按原词的写法显示（输入小写、答案是大写就自动抬高）
    val spellUpper = question.word.filter { it.isLetter() }.map { it.isUpperCase() }
    val spellMask = question.spellMask.ifBlank { spellMaskOf(question.word) }
    val spellTypedTarget = spellTarget

    val typing =
        mode == QuizMode.SPELL ||
            mode == QuizMode.DICTATION ||
            mode == QuizMode.UNSCRAMBLE ||
            mode == QuizMode.SYLLABLE
    val syllableTarget = question.syllableBlocks.joinToString("")
    val scrambleBuilt = picked.map { question.letters.getOrElse(it) { ' ' } }.joinToString("")
    val syllableBuilt = picked.joinToString("") { question.syllableChoices.getOrElse(it) { "" } }
    val filled =
        when (mode) {
            QuizMode.SPELL, QuizMode.DICTATION -> spelled.length >= spellTypedTarget.length
            QuizMode.UNSCRAMBLE -> picked.size >= question.word.length
            QuizMode.SYLLABLE -> picked.size >= question.syllableBlocks.size
            else -> false
        }
    val filledHint =
        when (mode) {
            QuizMode.SPELL, QuizMode.DICTATION ->
                "写满 ${spellTypedTarget.length} 个字母自动判 · ${spelled.length}/${spellTypedTarget.length}"
            QuizMode.UNSCRAMBLE ->
                "点满 ${question.word.length} 格自动判 · ${picked.size}/${question.word.length}"
            QuizMode.SYLLABLE ->
                "点满 ${question.syllableBlocks.size} 个音节自动判 · ${picked.size}/${question.syllableBlocks.size}"
            else -> ""
        }
    LaunchedEffect(attemptKey, filled) {
        if (filled && !judged) {
            delay(300)
            judged = true
        }
    }

    val isEnglishOptions =
        mode == QuizMode.IMAGE || mode == QuizMode.EXAMPLE || mode == QuizMode.CN_EN
    val rightAnswer = if (isEnglishOptions) question.word else question.cn
    val answered = if (typing) judged else revealed
    val right =
        when (mode) {
            QuizMode.SPELL, QuizMode.DICTATION ->
                judged && spelled.trim().equals(spellTarget, ignoreCase = true)
            QuizMode.UNSCRAMBLE -> judged && scrambleBuilt.equals(question.word, ignoreCase = true)
            QuizMode.SYLLABLE -> judged && syllableBuilt.equals(syllableTarget, ignoreCase = true)
            else -> revealed && chosen >= 0 && question.options.getOrNull(chosen) == rightAnswer
        }

    // 答对后先复读一遍，读完再起 3 秒倒计时；点屏幕别处就停住，停住后手动点
    LaunchedEffect(attemptKey, answered, right, held) {
        if (!answered || !right || held) return@LaunchedEffect
        // 复读内容：单词题复读单词，例句题复读整句（题面已经把答案念出来的题型不再重复）
        val replay =
            when (mode) {
                QuizMode.EXAMPLE -> question.exampleFull.ifBlank { question.word }
                QuizMode.IMAGE -> question.word
                else -> question.word
            }
        // 音效关掉时不出声，也不白等这一段（否则倒计时会莫名慢半拍）
        if (speaker.autoSoundOn() && replay.isNotBlank()) {
            speaker.speak(replay, baseRate = 0.95f)
            // 播放没有回调可等：按字数估一个时长，读完才起表，避免倒计时把复读切掉
            delay(estimateSpeechMs(replay))
            if (held) return@LaunchedEffect
        }
        val start = SystemClock.elapsedRealtime()
        while (true) {
            val left = NEXT_COUNTDOWN_MS - (SystemClock.elapsedRealtime() - start)
            remaining = left.coerceAtLeast(0L)
            if (left <= 0L) {
                finish(true)
                break
            }
            delay(60)
        }
    }

    // 喇叭读什么 = 题面写的是什么；看图/例句题面会把答案念出来，所以不给喇叭
    val speakText: String? =
        when (mode) {
            QuizMode.CHOICE, QuizMode.LISTEN, QuizMode.DICTATION, QuizMode.PRONUNCIATION -> question.word
            QuizMode.CN_EN, QuizMode.SPELL, QuizMode.UNSCRAMBLE, QuizMode.SYLLABLE -> question.cn
            QuizMode.IMAGE, QuizMode.EXAMPLE, QuizMode.PRONUNCIATION -> null
        }
    // 进题自动读：只读题面。拼写/乱序读中文释义（读英文等于把答案念出来），音节拼词读单词
    val autoText: String? =
        if (mode == QuizMode.SYLLABLE) question.word else speakText
    LaunchedEffect(attemptKey) {
        // 进入下一题先掐掉上一题残留的朗读（自动音效关着时也能停）
        speaker.stop()
        autoText?.takeIf { it.isNotBlank() }?.let { speaker.speak(it) }
    }
    // 本题离开组合（下一题 / 回炉卡 / 跟读页 / 结算页 / 退出）时，立刻停掉本题还没播完的语音。
    // 新题自己的 LaunchedEffect 会重新开口；不同页面各自的 VikiSpeaker 也会在 [VikiSpeaker] 里全局礼让。
    DisposableEffect(attemptKey) {
        onDispose { speaker.stop() }
    }

    // 看图选词：只解一次图，失败保持空图不崩溃
    LaunchedEffect(attemptKey, mode) {
        if (mode == QuizMode.IMAGE && question.image.isNotBlank()) {
            bitmap =
                runCatching {
                    val dir = CollectionManager.withCol { media.dir }
                    val file = File(dir, question.image)
                    withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }
                }.getOrNull()
        }
    }

    // 顶栏与底部操作区钉住，只有中间的题面/作答区滚动：按钮位置不随题目长短乱跳
    // 倒计时期间点屏幕任意处 = 停住；只旁听不拦截，喇叭照样能点（点喇叭顺带停住）
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .pointerInput(answered, right, held) {
                    if (!answered || !right || held) return@pointerInput
                    awaitPointerEventScope {
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            if (ev.changes.any { it.pressed }) {
                                held = true
                                break
                            }
                        }
                    }
                },
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(dims.cardGap)) {
            if (showProgress) {
                Spacer(Modifier.height(dims.space12))
                // 顶栏：左侧轻量退出 + 中间进度胶囊 + 右侧 7/10（退出不做成大按钮）
                Row(verticalAlignment = Alignment.CenterVertically) {
                    VikiQuitChip(onClick = onQuit, modifier = Modifier.size(50.dp))
                    Spacer(Modifier.width(dims.space8))
                    VikiPillProgress(
                        progress = (index.toFloat() + 1f) / total,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(dims.space12))
                    Text(
                        if (groupText != null) "$groupText · ${index + 1}/$total" else "${index + 1}/$total",
                        style = MaterialTheme.vikiType.t135,
                        color = colors.textSecondary,
                    )
                }
            }

            // 中间区：只有这里随内容滚动
            // 答完会弹下面的反馈条，中间区被挤矮；4 个选项本来就快顶满，横屏第 4 个会被压掉半截。
            // 答完自动把选项区滚到底，保证四个选项都看得见（内容本来就不高，滚一下正好到底）
            val paneScroll = rememberScrollState()
            LaunchedEffect(revealed, paneScroll.maxValue) {
                if (revealed && paneScroll.maxValue > 0) paneScroll.scrollTo(paneScroll.maxValue)
            }
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(paneScroll),
                verticalArrangement = Arrangement.spacedBy(if (shortLand) 8.dp else dims.cardGap),
            ) {
                if (hint.isNotBlank()) {
                    Text(
                        hint,
                        style = MaterialTheme.vikiType.t135,
                        color = colors.primaryDark,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(colors.primarySoft, RoundedCornerShape(dims.cardCorner))
                                .padding(horizontal = dims.space12, vertical = dims.space8),
                        textAlign = TextAlign.Center,
                    )
                }
                VikiCard(contentPaddingV = if (shortLand) 10.dp else MaterialTheme.vikiDimens.cardPadding) {
                    when (mode) {
                        QuizMode.PRONUNCIATION -> QuizPane { Box(Modifier.fillMaxSize()) }
                        QuizMode.CHOICE -> {
                            QuizPane {
                                AroundSpeakerText(
                                    text = question.word,
                                    style =
                                        if (shortLand) {
                                            MaterialTheme.vikiType.t30
                                        } else {
                                            MaterialTheme.vikiType.t40
                                        },
                                    color = colors.textPrimary,
                                    onSpeak = { speaker.speak(question.word, force = true) },
                                )
                                // 这里不显示词性：英→中选择题的四个选项都是中文释义，题面一给「名词/动词」
                                // 就等于先替孩子排掉一半选项（名词只可能在名词义项里挑），成了送分题（2026-12-10）
                                Text(
                                    "选出正确的中文意思",
                                    style = MaterialTheme.vikiType.t135,
                                    color = colors.textSecondary,
                                    modifier = Modifier.fillMaxWidth().padding(top = dims.space8),
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                        QuizMode.LISTEN -> {
                            // 纯听题：喇叭就是题面，保留居中大钮，不缩到角落
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                VikiSpeakButton(
                                    onClick = { speaker.speak(question.word, force = true) },
                                    diameter = if (shortLand) 72.dp else 96.dp,
                                )
                            }
                            Text(
                                if (revealed) question.word else "点喇叭再听一遍",
                                style =
                                    if (revealed) {
                                        MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.Normal)
                                    } else {
                                        MaterialTheme.vikiType.t135
                                    },
                                color = if (revealed) colors.primary else colors.textSecondary,
                                modifier = Modifier.fillMaxWidth().padding(top = dims.space8),
                                textAlign = TextAlign.Center,
                            )
                        }
                        QuizMode.IMAGE -> {
                            QuizPane {
                                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    val bmp = bitmap
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp,
                                            contentDescription = null,
                                            contentScale = ContentScale.Fit,
                                            modifier =
                                                Modifier
                                                    .heightIn(max = if (shortLand) 150.dp else 240.dp)
                                                    .clip(RoundedCornerShape(dims.innerCorner)),
                                        )
                                    } else {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier =
                                                Modifier
                                                    .size(200.dp)
                                                    .clip(RoundedCornerShape(dims.innerCorner))
                                                    .background(colors.primarySoft),
                                        ) {
                                            Text("图片加载中…", style = MaterialTheme.vikiType.t135, color = colors.textTertiary)
                                        }
                                    }
                                }
                                Text(
                                    "看图，选出对应的英文单词",
                                    style = MaterialTheme.vikiType.t135,
                                    color = colors.textSecondary,
                                    modifier = Modifier.fillMaxWidth().padding(top = dims.space8),
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                        QuizMode.CN_EN -> {
                            QuizPane {
                                QuizCnTitleAround(question.cn, onSpeak = { speaker.speak(question.cn, force = true) })
                                Text(
                                    "选出对应的英文单词",
                                    style = MaterialTheme.vikiType.t135,
                                    color = colors.textSecondary,
                                    modifier = Modifier.fillMaxWidth().padding(top = dims.space8),
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                        QuizMode.DICTATION -> {
                            // 纯听题：96dp 居中，题面没有文字
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                VikiSpeakButton(
                                    onClick = { speaker.speak(question.word, force = true) },
                                    diameter = 96.dp,
                                )
                            }
                            Text(
                                if (revealed) question.word else "点喇叭，把听到的单词写出来",
                                style =
                                    if (revealed) {
                                        MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.Normal)
                                    } else {
                                        MaterialTheme.vikiType.t135
                                    },
                                color = if (revealed) colors.primary else colors.textSecondary,
                                modifier = Modifier.fillMaxWidth().padding(top = dims.space8),
                                textAlign = TextAlign.Center,
                            )
                        }
                        QuizMode.SPELL -> {
                            if (shortLand) {
                                // 横屏矮屏只剩 ~97dp：释义压成一行，首字母/音节提示交给键盘上方的进度条，
                                // 把高度全让给字母格（2026-12-12）
                                Text(
                                    question.cn,
                                    style = MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.Normal),
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth(),
                                    textAlign = TextAlign.Center,
                                )
                            } else {
                                QuizPane {
                                    QuizCnTitleAround(question.cn, onSpeak = { speaker.speak(question.cn, force = true) })
                                    Text(
                                        // 只报字母位（标点已印在题面上，不算「要敲的字数」）
                                        "首字母 ${spellTarget.first()} · ${spellTarget.length} 个字母" +
                                            syllableChunks(spellTarget, question.syllable)
                                                .takeIf { it.size > 1 }
                                                ?.let { " · ${it.size} 个音节" }
                                                .orEmpty(),
                                        style = MaterialTheme.vikiType.t135,
                                        color = colors.textSecondary,
                                        modifier = Modifier.fillMaxWidth().padding(top = dims.space8),
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                        QuizMode.EXAMPLE -> {
                            // 例句填空：2026-12-10 用户定，题面也给喇叭——
                            // 答前只读挖空句（空位换成停顿，不念答案），答完改成读整句；
                            // 喇叭不再是「右侧留一条空白」，而是按 WPS「四周型环绕」绕开
                            AroundSpeakerText(
                                text = if (revealed) question.exampleFull.ifBlank { question.word } else question.exampleBlank,
                                style = MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.Normal),
                                color = colors.textPrimary,
                                onSpeak = {
                                    if (revealed) {
                                        speaker.speak(question.exampleFull.ifBlank { question.word }, force = true)
                                    } else {
                                        speaker.speak(question.exampleBlank.replace("____", "..."), force = true)
                                    }
                                },
                            )
                            if (revealed) {
                                Text(
                                    question.exampleCn,
                                    style = MaterialTheme.vikiType.t135,
                                    color = colors.textTertiary,
                                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                        QuizMode.SYLLABLE -> {
                            QuizPane {
                                QuizCnTitleAround(
                                    question.cn,
                                    onSpeak = { speaker.speak(question.cn, force = true) },
                                    style = MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.Normal),
                                )
                                Text(
                                    "听读音，按顺序点音节",
                                    style = MaterialTheme.vikiType.t135,
                                    color = colors.textSecondary,
                                    modifier = Modifier.fillMaxWidth().padding(top = dims.space8),
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                        QuizMode.UNSCRAMBLE -> {
                            QuizPane {
                                QuizCnTitleAround(question.cn, onSpeak = { speaker.speak(question.cn, force = true) })
                                Text(
                                    "把打乱的字母点成正确的单词",
                                    style = MaterialTheme.vikiType.t135,
                                    color = colors.textSecondary,
                                    modifier = Modifier.fillMaxWidth().padding(top = dims.space8),
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }

                when (mode) {
                    QuizMode.SPELL, QuizMode.DICTATION -> {
                        SpellBoxes(
                            target = spellTarget,
                            mask = spellMask,
                            upperAt = spellUpper,
                            syllable = question.syllable,
                            value = spelled,
                            enabled = !judged,
                            speaker = speaker,
                            compact = shortLand,
                        )
                        // 键盘不在这里：2026-12-10 用户定，键盘固定吸底、不随音节块上下移动，
                        // 见下方底部固定操作区里的 VikiKeyboard
                    }
                    QuizMode.UNSCRAMBLE -> {
                        val letters = question.letters
                        val slots = question.word.length
                        // 答案格：点已填的格子可以退回到那一格
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            repeat(slots) { i ->
                                val letter = picked.getOrNull(i)?.let { letters[it].toString() } ?: ""
                                val isCurrent = !judged && i == picked.size
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier =
                                        Modifier
                                            .weight(1f)
                                            .heightIn(min = 52.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(colors.surface)
                                            .border(
                                                width = if (isCurrent) 2.dp else 1.dp,
                                                color = if (isCurrent) colors.primary else colors.outline,
                                                shape = RoundedCornerShape(12.dp),
                                            ).clickable(enabled = !judged && picked.size > i) {
                                                picked = picked.take(i)
                                            },
                                ) {
                                    Text(
                                        letter,
                                        style =
                                            MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.Bold),
                                        color = colors.textPrimary,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(dims.space12))
                        // 字母块：一行 7 个，点一个进一格
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            letters.indices.chunked(7).forEach { rowIdx ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    // 不满 7 个的那一行整体居中（左右各补等宽空位）
                                    val pad = (7 - rowIdx.size) / 2f
                                    if (pad > 0f) Spacer(Modifier.weight(pad))
                                    rowIdx.forEach { idx ->
                                        val used = picked.contains(idx)
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier =
                                                Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 52.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(if (used) colors.background else colors.primarySoft)
                                                    .border(1.dp, colors.outline, RoundedCornerShape(12.dp))
                                                    .clickable(enabled = !judged && !used) { picked = picked + idx },
                                        ) {
                                            Text(
                                                letters[idx].toString(),
                                                style =
                                                    MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.Bold),
                                                color = if (used) colors.textTertiary else colors.textPrimary,
                                            )
                                        }
                                    }
                                    if (pad > 0f) Spacer(Modifier.weight(pad))
                                }
                            }
                        }
                    }
                    QuizMode.SYLLABLE -> {
                        val blocks = question.syllableBlocks
                        val choices = question.syllableChoices
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            // 音节题要听单词才知道怎么拼：这一行是唯一的英文入口
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                VikiSpeakButton(
                                    onClick = { speaker.speak(question.word, force = true) },
                                    diameter = 44.dp,
                                )
                                Spacer(Modifier.width(dims.space8))
                                Text("听单词", style = MaterialTheme.vikiType.t135, color = colors.primary)
                            }
                            // 答案槽：一个音节一格，按顺序填
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                repeat(blocks.size) { i ->
                                    val filledBlock = picked.getOrNull(i)?.let { choices.getOrElse(it) { "" } }.orEmpty()
                                    val isCurrent = !judged && i == picked.size
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier =
                                            Modifier
                                                .weight(1f)
                                                .heightIn(min = 52.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(colors.surface)
                                                .border(
                                                    width = if (isCurrent) 2.dp else 1.dp,
                                                    color = if (isCurrent) colors.primary else colors.outline,
                                                    shape = RoundedCornerShape(12.dp),
                                                ).clickable(enabled = !judged && picked.size > i) { picked = picked.take(i) },
                                    ) {
                                        Text(
                                            filledBlock,
                                            style =
                                                MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.Bold),
                                            color = colors.textPrimary,
                                        )
                                    }
                                }
                            }
                            // 候选音节：正确块 + 混淆块，一行 4 个
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                choices.indices.chunked(4).forEach { rowIdx ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                        // 不满 4 个的那一行整体居中（左右各补等宽空位）
                                        val pad = (4 - rowIdx.size) / 2f
                                        if (pad > 0f) Spacer(Modifier.weight(pad))
                                        rowIdx.forEach { idx ->
                                            val used = picked.contains(idx)
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier =
                                                    Modifier
                                                        .weight(1f)
                                                        .heightIn(min = 52.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(if (used) colors.background else colors.primarySoft)
                                                        .border(1.dp, colors.outline, RoundedCornerShape(12.dp))
                                                        .clickable(enabled = !judged && !used) { picked = picked + idx },
                                            ) {
                                                Text(
                                                    choices[idx],
                                                    style =
                                                        MaterialTheme.vikiType.t20.copy(fontWeight = FontWeight.Bold),
                                                    color = if (used) colors.textTertiary else colors.textPrimary,
                                                )
                                            }
                                        }
                                        if (pad > 0f) Spacer(Modifier.weight(pad))
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        // 选择题 / 听音辨义选的是中文意思；看图 / 例句 / 看中文选的是英文单词
                        // 手机横屏只有 411dp 高，4 个选项竖排一屏只露得出 1 个；
                        // 「宽但矮」时改成 2×2 排布，4 个选项一次全看见（2026-12-12 手机横屏实测）
                        val optionItem: @Composable (Int, Modifier) -> Unit = { i, outerMod ->
                            val option = question.options[i]
                            val isRight = option == rightAnswer
                            val isChosen = revealed && i == chosen
                            val marked = revealed && (isRight || isChosen)
                            val bg =
                                when {
                                    !revealed -> colors.surface
                                    isRight -> colors.ratingGood
                                    isChosen -> colors.ratingAgain
                                    else -> colors.surface
                                }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier =
                                    outerMod
                                        .fillMaxWidth()
                                        .offset(x = shake.value.dp)
                                        .heightIn(min = if (shortLand) 52.dp else 60.dp)
                                        .clip(RoundedCornerShape(dims.innerCorner))
                                        .background(bg)
                                        .border(1.dp, colors.outline, RoundedCornerShape(dims.innerCorner))
                                        .clickable(enabled = !revealed) {
                                            chosen = i
                                            revealed = true
                                            if (!isRight) {
                                                // 答错：柔红 + 抖动 120ms，不出现「错」字
                                                coroutineScope.launch {
                                                    shake.animateTo(8f, tween(60))
                                                    shake.animateTo(-8f, tween(60))
                                                    shake.animateTo(0f, tween(60))
                                                }
                                            }
                                        }.padding(
                                            start = if (shortLand) 10.dp else dims.space16,
                                            end = if (shortLand) 6.dp else 12.dp,
                                            top = if (shortLand) 4.dp else 10.dp,
                                            bottom = if (shortLand) 4.dp else 10.dp,
                                        ),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier =
                                        Modifier
                                            .size(if (shortLand) 26.dp else 32.dp)
                                            .clip(CircleShape)
                                            .background(colors.primarySoft),
                                ) {
                                    Text("${i + 1}", style = MaterialTheme.vikiType.t135, color = colors.primaryDark)
                                }
                                Spacer(Modifier.width(if (shortLand) 6.dp else dims.space12))
                                // 中文选项沿用卡片那套黄徽标（「名词 银行」= 徽标 + 正文）。
                                // 释义一长，徽标、喇叭、勾叉一起挤在同一行，正文只剩七八个字宽，
                                // 就会断在词中间（「（一次）经历，感 / 受，体验」）。所以中文选项把徽标、
                                // 喇叭、勾叉收进上一行，释义独占整行宽度（20sp）：12 字以内能一行放下，
                                // 更长的按 13 字/行整除（2026-12-10）
                                val optBody = if (isEnglishOptions) option else cnJoinBody(posSegments(option))
                                Column(modifier = Modifier.weight(1f)) {
                                    if (isEnglishOptions) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                option,
                                                style =
                                                    if (shortLand) {
                                                        // 一排 4 列每格只有 ~218dp，长词按字数降字号，
                                                        // 不然 grandparent 会被拆成 grandparen/t（2026-12-12）
                                                        when {
                                                            option.length <= 7 -> MaterialTheme.vikiType.t20
                                                            option.length <= 9 -> MaterialTheme.vikiType.t18
                                                            option.length <= 12 -> MaterialTheme.vikiType.t16
                                                            else -> MaterialTheme.vikiType.t135
                                                        }
                                                    } else {
                                                        MaterialTheme.vikiType.t24
                                                    },
                                                color = colors.textPrimary,
                                                maxLines = 3,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            // 不写提示语，直接把对错打在选项右侧（勾/叉）
                                            if (marked) {
                                                Text(
                                                    if (isRight) "✓" else "✗",
                                                    style = MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.Normal),
                                                    color = if (isRight) colors.accentGreen else colors.errorSoft,
                                                )
                                                Spacer(Modifier.width(6.dp))
                                            }
                                            // 2026-12-10 用户定：看图 / 看中文 / 例句这三类英文选项也要喇叭，
                                            // 点了读这个选项自己的单词（只读读音，不透露哪个才是答案）
                                            VikiSpeakButton(
                                                onClick = { speaker.speak(option, force = true) },
                                                diameter = if (shortLand) 32.dp else 40.dp,
                                            )
                                        }
                                    } else {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            // 2026-12-22 用户定：同一条释义里的多个词性应统一成同款黄徽标，
                                            // 不能第一个黄底、第二个灰字（「形容词 名词」样式不一致像坏了）。
                                            val chips = posSegments(option).mapNotNull { it.first }
                                            chips.forEachIndexed { ci, chip ->
                                                if (ci > 0) Spacer(Modifier.width(6.dp))
                                                VikiPosChip(chip)
                                            }
                                            Spacer(Modifier.weight(1f))
                                            if (marked) {
                                                Text(
                                                    if (isRight) "✓" else "✗",
                                                    style = MaterialTheme.vikiType.t20.copy(fontWeight = FontWeight.Normal),
                                                    color = if (isRight) colors.accentGreen else colors.errorSoft,
                                                )
                                                Spacer(Modifier.width(6.dp))
                                            }
                                            // 中文选项配 40dp 内嵌喇叭：一年级不认字也能听；英文选项不读，念出来等于送读音
                                            VikiSpeakButton(
                                                onClick = { speaker.speak(option, force = true) },
                                                diameter = 40.dp,
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            optBody,
                                            style =
                                                if (shortLand) {
                                                    MaterialTheme.vikiType.t18.copy(
                                                        fontWeight = FontWeight.Normal,
                                                        lineHeight = 24.sp,
                                                    )
                                                } else {
                                                    MaterialTheme.vikiType.t20.copy(
                                                        fontWeight = FontWeight.Normal,
                                                        lineHeight = 28.sp,
                                                    )
                                                },
                                            color = colors.textPrimary,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        if (shortLand) {
                            // 横屏矮屏只剩 ~128dp 给选项区：竖排只能露 1 个、2×2 露不到两排，
                            // 直接一排 4 列，四个选项一次全看见（2026-12-12 手机横屏实测）
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                question.options.indices.chunked(4).forEach { pair ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        pair.forEach { i -> Box(Modifier.weight(1f)) { optionItem(i, Modifier) } }
                                        repeat(4 - pair.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        } else {
                            question.options.indices.forEach { i -> optionItem(i, Modifier) }
                        }
                    }
                }
                Spacer(Modifier.height(dims.space8))
            }

            // 底部固定操作区：答对 = 3 秒倒计时按钮；答错 = 一颗「看一遍，再考一次」；
            // 填写类没填满 = 「填满自动判」提示条（高度与按钮一致，按钮出现时键帽不跳）
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(dims.space8),
            ) {
                // 2026-12-10 用户定：进度提示条挪到键盘上方——「写满 N 个字母自动判 · x/N」
                // 是输入进度，贴在键盘下面像页脚，反而离眼睛远；放上面也与按钮出现时的位置一致
                if (typing && !answered) {
                    VikiAutoJudgeHint(filledHint, compact = shortLand)
                }
                // 自绘键盘钉在底部：题面、答案格、音节喇叭无论多高，键盘位置都不动
                // （2026-12-10 用户定：音节块会把键盘顶下去，手指要重新找位置）
                if (!judged && (mode == QuizMode.SPELL || mode == QuizMode.DICTATION)) {
                    VikiKeyboard(
                        enabled = inputReady,
                        onKey = { key ->
                            if (inputReady) {
                                val next = spelled + key
                                if (next.length <= spellTypedTarget.length) spelled = next
                            }
                        },
                        onBackspace = { if (inputReady) spelled = spelled.dropLast(1) },
                        speaker = speaker,
                        compact = shortLand,
                    )
                }
                if (answered) {
                    VikiAnswerFeedback(
                        ok = right,
                        main =
                            if (right) {
                                when (mode) {
                                    QuizMode.SPELL, QuizMode.DICTATION -> "写对啦"
                                    QuizMode.UNSCRAMBLE, QuizMode.SYLLABLE -> "拼对啦"
                                    else -> "答对啦"
                                }
                            } else {
                                "还差一点"
                            },
                        sub =
                            if (right) {
                                if (isEnglishOptions) "${question.word} · ${question.cn}" else ""
                            } else {
                                when (mode) {
                                    QuizMode.SPELL, QuizMode.DICTATION ->
                                        "正确答案：${question.word}" +
                                            if (question.syllable.contains('-')) {
                                                "　分音节：${question.syllable.replace("-", " · ")}"
                                            } else {
                                                ""
                                            }
                                    QuizMode.UNSCRAMBLE -> "正确答案：${question.word}"
                                    QuizMode.SYLLABLE -> "正确答案：${question.syllableBlocks.joinToString("-")}"
                                    else -> "正确答案：$rightAnswer"
                                }
                            },
                    )
                    if (right) {
                        Text(
                            // 2026-12-10：说清「停住的是什么」，别让孩子猜「停住」是什么意思
                            if (held) "已停住 · 想好了点「下一题」" else "想多看一眼？点一下屏幕，倒计时就停住",
                            style = MaterialTheme.vikiType.t135,
                            color = colors.textTertiary,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                        )
                        VikiCountdownButton(
                            remainingMs = remaining,
                            held = held,
                            onClick = { finish(true) },
                        )
                    } else {
                        VikiPrimaryButton(
                            text = if (lookBackOnWrong) "看一遍，再考一次" else "下一题",
                            onClick = { finish(false) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 题面文字 + 右上角浮动的喇叭，文字按「四周型环绕」绕开它（2026-12-10 用户点名要 WPS 的四周型环绕，
 * 当天再扩到全部带喇叭的题型）。
 *
 * 不是「右侧留一条空白把整段压窄」，而是只让**喇叭旁边的那几行**变短：
 * 1) 先按整幅宽度把文字排一遍，算出「居中排版时喇叭纵向区间内每行的右端」；
 * 2) 如果没有任何一行伸进喇叭区（短标题都属于这类），整段照常整幅居中、喇叭只是浮在右上角留白里；
 * 3) 有行会撞上，就改用窄列宽（= 整幅 − 喇叭宽度 − 边距）重排，数出完全落在喇叭区间内的行数 k，
 *    前 k 行只在右侧让位、左边缘与下方通栏行对齐；第 k 行之后回到整幅宽度。
 * 注意：测量用的宽度必须与渲染宽度严格相等（这里统一 reserve = 40 + 8 + 2），
 * 否则测量多让出几 dp，头段重排时会多折出一行，出现「一个 to 单独占一行」。
 */
@Composable
private fun AroundSpeakerText(
    text: String,
    style: TextStyle,
    color: Color,
    onSpeak: () -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // 2026-12-19 回归修复：VikiSpeakButton(diameter = 40.dp) 的视觉圆钮被下限抬到 48dp，
    // 这里必须按实际占位 48dp 算环绕留白与纵向碰撞区，否则单行短语（play basketball）会被喇叭压住。
    val icon = 48.dp
    val gapX = 8.dp
    val gapY = 2.dp
    // 环绕留白：文字右边离喇叭 10dp（gapX 再留 2dp 给测量/渲染的取整误差，两处必须同宽）
    val reserve = icon + gapX + 2.dp
    // 2026-12-11 触控盒收口：喇叭的 Material 最小触控（48dp）会顶出题面卡右边界，
    // 这里把整块可点区域**裁到卡内**——视觉一动不动，只是卡外不再响应点击。
    Box(Modifier.fillMaxWidth().clipToBounds()) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val fullPx = constraints.maxWidth
            val narrow = (maxWidth - reserve).coerceAtLeast(96.dp)
            val narrowPx = with(density) { narrow.roundToPx() }
            val laidFull =
                remember(text, fullPx, style) {
                    measurer.measure(
                        AnnotatedString(text),
                        style = style,
                        constraints = Constraints(maxWidth = fullPx),
                    )
                }
            // 居中排版时，喇叭区间内的行会不会顶到喇叭？不会就没必要缩窄（短标题、单行单词都属于这种）
            // 2026-12-19 回归修复：碰撞判定按喇叭真实矩形（x 右侧 48dp、y 顶部 48dp）算。
            // 旧写法用「行底 > 42dp 就当在喇叭下面」：大字号/系统放大字体时首行行底本来就 > 42dp，
            // 于是整题被判成「不相撞」，单行短语（play basketball）直接被喇叭压住。
            val speakerBottomPx = with(density) { (icon + gapY).roundToPx() }
            val collides =
                remember(laidFull, fullPx, speakerBottomPx) {
                    val reservePx = with(density) { reserve.roundToPx() }
                    (0 until laidFull.lineCount).any { i ->
                        // 行的纵向区间 [lineTop, lineBottom] 与喇叭 [0, speakerBottom] 有交集才看横向
                        if (laidFull.getLineTop(i) >= speakerBottomPx) {
                            false
                        } else {
                            val lineW = laidFull.getLineRight(i) - laidFull.getLineLeft(i)
                            (fullPx + lineW) / 2 > fullPx - reservePx
                        }
                    }
                }
            val laid =
                remember(text, narrow, style) {
                    measurer.measure(
                        AnnotatedString(text),
                        style = style,
                        constraints = Constraints(maxWidth = narrowPx),
                    )
                }
            // 只有「喇叭区间内刚好排完几行、后面还有文字」时才拆两段
            val splitAt =
                remember(laid, narrow, density) {
                    var k = 0
                    // 与喇叭纵向区间 [0, icon+gapY] 有交集的行（行顶还在喇叭底上方）都要让位
                    while (k < laid.lineCount && with(density) { laid.getLineTop(k).toDp() } < icon + gapY) {
                        k++
                    }
                    if (k <= 0 || k >= laid.lineCount) -1 else laid.getLineStart(k)
                }
            val head = if (splitAt > 0) text.substring(0, splitAt).trimEnd() else text
            val tail = if (splitAt > 0) text.substring(splitAt).trimStart() else ""
            // 单行短语只差几 dp 放不进让位后的窄列时，轻微缩字号保持一行（如 play basketball），
            // 不为了 2dp 把它硬折成两行；最多缩到 82%，再宽就正常折行。
            val headStyle =
                remember(laidFull, splitAt, narrowPx, style) {
                    val fullLineW: Float = if (laidFull.lineCount == 1) laidFull.getLineRight(0) - laidFull.getLineLeft(0) else 0f
                    val fs = style.fontSize
                    if (splitAt <= 0 && fullLineW > narrowPx.toFloat() && fs.value > 0f) {
                        val scale = (narrowPx.toFloat() / fullLineW).coerceAtLeast(0.82f)
                        style.copy(fontSize = (fs.value * scale).sp)
                    } else {
                        style
                    }
                }
            if (!collides) {
                Text(
                    text,
                    style = style,
                    color = color,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            } else {
                Column(Modifier.fillMaxWidth()) {
                    // 环绕的关键：左侧不缩进、只把右边让给喇叭——这样头部几行的左边缘与下方通栏行对齐，
                    // 视觉上才是「文字绕开喇叭」，而不是「整段被推到右边」
                    Box(Modifier.fillMaxWidth().padding(end = reserve)) {
                        Text(
                            head,
                            style = headStyle,
                            color = color,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (tail.isNotEmpty()) {
                        Text(
                            tail,
                            style = style,
                            color = color,
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
        VikiSpeakButton(
            onClick = onSpeak,
            diameter = 40.dp,
            modifier = Modifier.align(Alignment.TopEnd),
        )
    }
}

/**
 * 题面卡内容区。
 * 2026-12-10 用户定：所有带喇叭的题型统一走「四周型环绕」，喇叭浮在题面右上角（由
 * [AroundSpeakerText] 自己画），不再为它留一条 48dp 专用槽——槽位会把正文整段压到下面，
 * 和喇叭毫无咬合，已被否决。这里只负责把内容整幅居中铺开。
 */
@Composable
private fun QuizPane(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

/**
 * 把音节串拆成可用的分块（Mon-day → [Mon, day]）。
 * 只有「含连字符、且去掉连字符后与单词完全一致」才认，避免音节表与词对不上时错位。
 */
private fun syllableChunks(
    word: String,
    syllable: String,
): List<String> {
    if (!syllable.contains('-')) return emptyList()
    val parts = syllable.split('-').filter { it.isNotBlank() }
    if (parts.size < 2) return emptyList()
    if (!parts.joinToString("").equals(word, ignoreCase = true)) return emptyList()
    return parts
}

/** 字母格：每位 48×56dp，当前格描边主色，已填字 32sp（UI_SPEC §5.5） */
@Composable
private fun SpellBoxes(
    /** 只要字母的小写目标串（判对用） */
    target: String,
    /** 题面逐位掩码：字母位 '_'，空格留空位，- / ' 等标点原样展示（用户不用敲） */
    mask: String,
    /** 逐位「答案这一格是不是大写」（判对不分大小写，显示跟原词走） */
    upperAt: List<Boolean> = emptyList(),
    syllable: String,
    value: String,
    enabled: Boolean,
    speaker: VikiSpeaker,
    /** 手机横屏窄屏：格子矮一点、字号小一点，让题面和键盘共享一屏（2026-12-12） */
    compact: Boolean = false,
) {
    // 一格对一位，从 0 开始（首字母也要用户自己敲，见 2026-12-10 的口径）
    fun letterAt(slot: Int): String = value.getOrNull(slot)?.toString().orEmpty()

    fun isCurrentAt(slot: Int): Boolean {
        if (!enabled) return false
        return slot == value.length
    }

    /** 小写输入在「答案是大写」的格子里自动抬高显示 */
    fun shownAt(
        slot: Int,
        raw: String,
    ): String = if (raw.isNotEmpty() && upperAt.getOrElse(slot) { false }) raw.uppercase() else raw

    val colors = MaterialTheme.vikiColors
    val chunks = syllableChunks(target, syllable)
    // 只有包里真有分片音频（且块数与音频数一致）才给分块喇叭，避免点了没声
    val hasChunkAudio = remember(target) { chunks.isNotEmpty() && speaker.syllableCount(target) == chunks.size }
    Box {
        if (chunks.size >= 2 && target.all { it.isLetter() }) {
            // 多音节：按音节分区，一块一块拼；每块上方一个小喇叭只读这个音节
            Row(
                horizontalArrangement = Arrangement.spacedBy(26.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                var offset = 0
                chunks.forEachIndexed { idx, chunk ->
                    val start = offset
                    offset += chunk.length
                    Column(modifier = Modifier.weight(chunk.length.toFloat())) {
                        if (hasChunkAudio) {
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = if (compact) 36.dp else 48.dp)
                                        .clip(CircleShape)
                                        .clickable(enabled = enabled) { speaker.speakSyllable(chunk, target, idx) }
                                        .padding(vertical = 4.dp),
                            ) {
                                // 音节块上的小喇叭：36dp 钮，靠外层的整行热区（≥44dp）够到 48dp 下限
                                VikiSpeakButton(
                                    onClick = { speaker.speakSyllable(chunk, target, idx) },
                                    diameter = if (compact) 28.dp else 36.dp,
                                )
                            }
                        }
                        Spacer(Modifier.height(if (compact) 4.dp else 6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            chunk.indices.forEach { j ->
                                val i = start + j
                                val letter = shownAt(i, letterAt(i))
                                val isCurrent = isCurrentAt(i)
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier =
                                        Modifier
                                            .weight(1f)
                                            .heightIn(min = if (compact) 44.dp else 56.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(colors.surface)
                                            .border(
                                                width = if (isCurrent) 2.dp else 1.dp,
                                                color = if (isCurrent) colors.primary else colors.outline,
                                                shape = RoundedCornerShape(12.dp),
                                            ),
                                ) {
                                    if (letter.isEmpty()) {
                                        // 空位给一条淡灰短线（灰影占位），比纯空白更像「待填」
                                        Box(Modifier.width(18.dp).height(2.dp).background(colors.outline))
                                    } else {
                                        Text(
                                            letter,
                                            style =
                                                MaterialTheme.vikiType.t30.copy(fontWeight = FontWeight.Bold),
                                            color = colors.textPrimary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // 掩码逐位：字母位给方框（用户敲的字母落在这几格），空格位留一段明显空档，
            // `-` / `'` 这类标点直接印在题面上——用户只敲字母（2026-12-09 用户定）
            var slot = 0
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                mask.forEach { ch ->
                    when {
                        ch == '_' -> {
                            val s = slot++
                            val letter = shownAt(s, letterAt(s))
                            val isCurrent = isCurrentAt(s)
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .heightIn(min = if (compact) 44.dp else 56.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(colors.surface)
                                        .border(
                                            width = if (isCurrent) 2.dp else 1.dp,
                                            color = if (isCurrent) colors.primary else colors.outline,
                                            shape = RoundedCornerShape(12.dp),
                                        ),
                            ) {
                                if (letter.isEmpty()) {
                                    Box(Modifier.width(20.dp).height(2.dp).background(colors.outline))
                                } else {
                                    Text(
                                        letter,
                                        style =
                                            if (compact) {
                                                MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.Bold)
                                            } else {
                                                MaterialTheme.vikiType.t30.copy(fontWeight = FontWeight.Bold)
                                            },
                                        color = colors.textPrimary,
                                    )
                                }
                            }
                        }
                        // 空格位直接亮出来：留一段明显空档当词间隔，但不成格、不参与输入
                        ch == ' ' -> Spacer(Modifier.width(22.dp))
                        else ->
                            Text(
                                ch.toString(),
                                style = MaterialTheme.vikiType.t30.copy(fontWeight = FontWeight.Bold),
                                color = colors.textPrimary,
                                modifier = Modifier.padding(horizontal = 1.dp),
                            )
                    }
                }
            }
        }
    }
}

/**
 * 自绘 QWERTY 键盘（FEATURE_SPEC §8.5）：拼写/听写一律不用系统输入法——
 * 系统联想、候选词、语音输入都由输入法 App 控制，应用层关不掉，换机即失效。
 * 只做小写字母，不给 Shift；退格挂在最后一行字母的末位（空格与标点都在题面预置，不用敲）。
 */
@Composable
private fun VikiKeyboard(
    enabled: Boolean,
    onKey: (String) -> Unit,
    onBackspace: () -> Unit,
    /** 点字母时念一遍字母音（辅助不认字母的低龄用户），可空 */
    speaker: VikiSpeaker? = null,
    /** 手机横屏（宽但矮）：键矮一点、行距小一点，给题面留出高度（2026-12-12） */
    compact: Boolean = false,
) {
    val haptic = LocalHapticFeedback.current
    val tap: (() -> Unit) -> Unit = { action ->
        if (enabled) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            action()
        }
    }
    // 三段行里只有字母，退格挂在最后一行字母的末位（不再单独占一整行）：
    // 空格、- / ' 这类字符都由题面预置显示，用户只敲字母（2026-12-09 用户定）
    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp), modifier = Modifier.fillMaxWidth()) {
        val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
        rows.forEachIndexed { index, row ->
            val last = index == rows.lastIndex
            Row(horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp), modifier = Modifier.fillMaxWidth()) {
                // 末尾多一个退格后，左右留白都按「行里实际键数」重算，整行才不歪
                val keys = row.length + if (last) 1 else 0
                val pad = (10 - keys) / 2f
                if (pad > 0f) Spacer(Modifier.weight(pad))
                row.forEach { c ->
                    KeyCap(c.toString(), enabled, compact = compact) {
                        tap {
                            // 字母念名走内置 mp3 + SoundPool（连按不排队），没有音频才退 TTS
                            speaker?.speakLetter(c.toString())
                            onKey(c.toString())
                        }
                    }
                }
                if (last) KeyCap("⌫", enabled, compact = compact) { tap { onBackspace() } }
                if (pad > 0f) Spacer(Modifier.weight(pad))
            }
        }
    }
}

@Composable
private fun RowScope.KeyCap(
    label: String,
    enabled: Boolean,
    compact: Boolean = false,
    modifier: Modifier = Modifier.weight(1f),
    action: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .heightIn(min = if (compact) 34.dp else 56.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (enabled) colors.primarySoft else colors.surface)
                .border(1.dp, colors.outline, RoundedCornerShape(10.dp))
                .clickable(enabled = enabled) { action() },
    ) {
        Text(
            label,
            style =
                if (compact) {
                    MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.Bold)
                } else {
                    MaterialTheme.vikiType.t20.copy(fontWeight = FontWeight.Bold)
                },
            color = if (enabled) colors.textPrimary else colors.textTertiary,
        )
    }
}

@Composable
private fun QuizResult(
    ctx: android.content.Context,
    questions: List<QuizQuestion>,
    correct: Int,
    wrongWords: List<String>,
    itemModes: List<QuizMode>,
    pronRecords: List<PronAttempt>,
    usedSec: Int,
    groupNo: Int = 0,
    groupTotal: Int = 0,
    nextGroupLeft: Int = 0,
    onNextGroup: () -> Unit = {},
    onRetry: () -> Unit,
    onRetryWrong: () -> Unit,
    onExit: () -> Unit,
) {
    var data by remember { mutableStateOf<SummaryData?>(null) }
    LaunchedEffect(questions, correct, wrongWords, itemModes, pronRecords, groupNo, groupTotal, nextGroupLeft) {
        data =
            withContext(Dispatchers.IO) {
                buildQuizSummary(
                    ctx,
                    questions,
                    itemModes,
                    correct,
                    wrongWords,
                    pronRecords,
                    usedSec,
                    groupNo,
                    groupTotal,
                    nextGroupLeft,
                )
            }
    }
    val d = data
    if (d == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("正在批改…", style = MaterialTheme.vikiType.t135, color = MaterialTheme.vikiColors.textTertiary)
        }
        return
    }
    val hasNext = nextGroupLeft > 0
    VikiSummaryScreen(
        data = d,
        onPrimary =
            when {
                hasNext -> onNextGroup
                wrongWords.isNotEmpty() -> onRetryWrong
                else -> onRetry
            },
        onClose = onExit,
        // 拍板方案 B（再练优先）后结算页只有两枚：主位永远是「练」，次位是另一条练法或出口。
        onSecondary =
            when {
                hasNext -> if (wrongWords.isNotEmpty()) onRetryWrong else onExit
                wrongWords.isNotEmpty() -> onRetry
                else -> onExit
            },
    )
}

/** 小测结算：记忆题答对记一次复习、答错进错题本；跟读题不判对错，单独按跟读口径汇总。 */
private suspend fun buildQuizSummary(
    ctx: android.content.Context,
    questions: List<QuizQuestion>,
    itemModes: List<QuizMode>,
    correct: Int,
    wrongWords: List<String>,
    pronRecords: List<PronAttempt>,
    usedSec: Int,
    groupNo: Int,
    groupTotal: Int,
    nextGroupLeft: Int,
): SummaryData {
    val wrong = wrongWords.toSet()
    val modeByWord =
        questions.indices.associate { i ->
            questions[i].word.lowercase() to (itemModes.getOrNull(i) ?: QuizMode.CHOICE)
        }
    val purePron =
        questions.isNotEmpty() && questions.indices.all { (itemModes.getOrNull(it) ?: QuizMode.CHOICE) == QuizMode.PRONUNCIATION }
    val inputs =
        questions.distinctBy { it.word.lowercase() }.map { q ->
            val qMode = modeByWord[q.word.lowercase()] ?: QuizMode.CHOICE
            val isPron = qMode == QuizMode.PRONUNCIATION
            SummaryWord(
                word = q.word,
                meaning = q.cn,
                ok = if (isPron) true else q.word !in wrong,
                fail = if (!isPron && q.word in wrong) "答错" else null,
                wrongTimes = if (!isPron && q.word in wrong) VikiWeak.wrongCount(ctx, q.word) else 0,
                noMemoryResult = isPron,
            )
        }
    val enriched = VikiSummary.enrich(ctx, inputs)
    val words = enriched.map { if (it.noMemoryResult) it.copy(weakLeft = -1) else it }
    val pronStats = PronDayStats.fromAttempts(VikiDay.learningDayKey(), pronRecords).takeIf { it.total > 0 }
    val hasNext = nextGroupLeft > 0

    if (purePron) {
        val done = pronStats?.done ?: 0
        val avg = pronStats?.avgScore
        val primary =
            if (hasNext) {
                "下一组\n还剩 $nextGroupLeft 个词"
            } else {
                "再读一次"
            }
        val secondary = "回首页"
        return SummaryData(
            pill =
                if (groupTotal > 1) {
                    "小测 · 第 $groupNo/$groupTotal 组 · 跟读 · ${questions.size} 题"
                } else {
                    "随手练一练 · 跟读 · ${questions.size} 题"
                },
            title =
                when {
                    done == 0 -> "这次没有跟读"
                    else -> "跟读小测完成"
                },
            usedSec = usedSec,
            correct = done,
            asked = questions.size,
            correctLabel = "跟读完成",
            askedSuffix = " 个",
            thirdValue = avg?.let { "$it 分" } ?: "—",
            thirdLabel = "平均发音",
            words = words,
            headerRight = if (done >= questions.size) "全部读完" else "共 $done 个已读",
            wordsTitle = "这次跟读的 ${words.size} 个词",
            dist = VikiSummary.distOf(words),
            distTitle = "这 ${words.size} 个词下次什么时候见（跟读不改变原计划）",
            note =
                if (hasNext) {
                    "还有 $nextGroupLeft 个词没测，点「下一组」接着来；跟读不判对错。"
                } else {
                    "跟读不计对错、不进错题本；读过的词不会改变下次复习日期。"
                },
            primary = primary,
            secondary = secondary,
            pron = pronStats,
        )
    }

    val memoryCount = questions.indices.count { (itemModes.getOrNull(it) ?: QuizMode.CHOICE) != QuizMode.PRONUNCIATION }
    val allRight = memoryCount > 0 && correct == memoryCount
    val primary =
        when {
            hasNext -> "下一组\n还剩 $nextGroupLeft 个词"
            wrongWords.isNotEmpty() -> "只练这 ${wrongWords.size} 个词"
            else -> "再测一次"
        }
    val secondary =
        when {
            hasNext -> if (wrongWords.isNotEmpty()) "先练错词" else "回首页"
            wrongWords.isNotEmpty() -> "再测一次"
            else -> "回首页"
        }
    return SummaryData(
        pill =
            if (groupTotal > 1) {
                "小测 · 第 $groupNo/$groupTotal 组 · ${questions.size} 题"
            } else {
                "随手练一练 · ${questions.size} 题"
            },
        title =
            when {
                hasNext -> "第 $groupNo 组完成"
                allRight -> "小测全对！"
                else -> "小测完成"
            },
        usedSec = usedSec,
        correct = correct,
        asked = memoryCount,
        thirdValue = "${wrongWords.size}",
        thirdLabel = "新进错题本",
        words = words,
        headerRight = if (wrongWords.isEmpty()) "全对" else "已进错题本",
        dist = VikiSummary.distOf(words),
        note =
            when {
                hasNext -> "还有 $nextGroupLeft 个词没测，点「下一组」接着来；每组做完单独出成绩。"
                pronStats != null -> "答对的词也记了一次复习；跟读只记录发音，不计入正确率，不改变复习日期。"
                groupTotal > 1 -> "全部 $groupTotal 组测完了。答对的词也记了一次复习；下次复习日期见每个词右侧。"
                else -> "答对的词也记了一次复习；下次复习日期见每个词右侧。"
            },
        primary = primary,
        secondary = secondary,
        pron = pronStats,
    )
}

/** 小测里的跟读任务：已学词读例句（无例句降级读单词），未学词读单词。 */
private suspend fun buildQuizPronTask(
    ctx: android.content.Context,
    q: QuizQuestion,
    learned: Boolean,
    examples: Map<String, Pair<String, String>>,
    images: Map<String, String>,
    index: Int,
    total: Int,
): PronTask {
    val pair = examples[q.word.lowercase()]
    val pairs = parseVikiExamples(pair?.first.orEmpty(), pair?.second.orEmpty()).filter { it.first.isNotBlank() }
    val image = images[q.word.lowercase()].orEmpty()
    if (learned && pairs.isNotEmpty()) {
        val (scores, lastHash) = VikiPron.sentenceHistory(ctx, q.word)
        val picked = VikiPron.pickSentence(pairs.map { it.first }, scores, lastHash) ?: pairs.first().first
        val cn = pairs.firstOrNull { it.first.equals(picked, ignoreCase = true) }?.second.orEmpty()
        return PronTask(
            word = q.word,
            ipa = "",
            cn = q.cn,
            image = image,
            syllable = q.syllable,
            kind = PronKind.SENTENCE,
            sentence = picked,
            sentenceCn = cn,
            isNew = false,
            index = index + 1,
            total = total,
        )
    }
    return PronTask(
        word = q.word,
        ipa = "",
        cn = q.cn,
        image = image,
        syllable = q.syllable,
        kind = PronKind.WORD,
        isNew = !learned,
        index = index + 1,
        total = total,
    )
}

/** 复读时长估算：内置音频约 0.6~1.2s，按字符数给一个够用的窗口，读完再起倒计时 */
private fun estimateSpeechMs(text: String): Long = (520L + text.length * 78L).coerceIn(600L, 3000L)
