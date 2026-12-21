// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：学习数据上报（给守护 App com.family.screenlock 的显式有序广播，协议见 docs/SPEC.md §9）
package com.ichi2.anki.report

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.preference.PreferenceManager
import com.ichi2.anki.viki.PronAttempt
import com.ichi2.anki.viki.PronKind
import com.ichi2.anki.viki.PronStatus
import com.ichi2.anki.viki.VikiDay
import com.ichi2.anki.viki.VikiPron
import com.ichi2.anki.viki.ui.vikiGoalNew
import com.ichi2.anki.viki.ui.vikiGoalReview
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * 一次学习会话的聚合计数，按 §9.3 只发聚合不发逐题。
 */
object WordReport {
    private const val TAG = "VikiWordReport"
    private const val PREFS = "viki_word_report"
    private const val KEY_QUEUE = "queue"
    private const val KEY_DAY = "day"
    private const val KEY_DAY_SEC = "day_sec"

    // 按日累计（"daysec_2026-11-30" → 当天计分秒数），给报告页周柱取真实时长用
    private const val PREFIX_DAY_SEC = "daysec_"
    private const val KEEP_DAY_SEC = 45

    // ---- 今日目标 / 完成量（2026-12-13 守护端 v1.15.1xx 新增 4 字段）----
    // 目标快照：首页「新词 x/7 · 复习 x/20」的分子分母就是这两个，跨进程由 VikiGoal 写进来，
    // 这里只负责读出来上报（报告层不重算：复习目标 revTarget 依赖当日到期数，重算会与首页不一致）。
    private const val KEY_GOAL_SNAP_DAY = "goal_snap_day"
    private const val KEY_GOAL_SNAP_NEW = "goal_snap_new"
    private const val KEY_GOAL_SNAP_REV = "goal_snap_rev"

    // plan 包台账：当天同一份计划沿用同一 session_id（幂等）；目标值变了才换新 id 重发一条。
    // plan 不落补发队列、不写当日账、不计健康度 streak——回执失败一律丢弃。
    private const val KEY_PLAN_DAY = "plan_day"
    private const val KEY_PLAN_NEW = "plan_new"
    private const val KEY_PLAN_REV = "plan_rev"
    private const val KEY_PLAN_SID = "plan_sid"

    // 当日完成量账本：先按「词」去重存集合（"doneword_new_2026-12-13" → Set<小写单词>），
    // 再补一个纯计数（给不带 wordKey 的老路径兜底）。同一天同一个词只算一次，与百词斩口径一致。
    private const val PREFIX_DONE_NEW_SET = "doneword_new_"
    private const val PREFIX_DONE_REV_SET = "doneword_rev_"
    private const val PREFIX_DONE_NEW_CNT = "donecnt_new_"
    private const val PREFIX_DONE_REV_CNT = "donecnt_rev_"
    private const val KEEP_DONE_DAY = 45

    // ---- 当日全量（2026-12-14：守护端改成「覆盖更新」，不再自己累加）----
    // 按词存一本当日账（"dayword_2026-12-14" → {"decide":{"n":1,"ok":1,"b":"BS-7B","u":3}}），
    // 每次上报都从这本账推出「今天到目前为止」的全量；守护端直接覆盖即可，重发/乱序都不会翻倍。
    private const val PREFIX_DAY_WORDS = "dayword_"
    private const val PREFIX_DAY_ANSWER = "dayanswer_"
    private const val PREFIX_DAY_SESSIONS = "daysess_"
    private const val PREFIX_DAY_QUIZ = "dayquiz_"
    // 当日学习会话「每个词第一次作答」的正误账（首页首答正确率用；不含小测/跟读）
    private const val PREFIX_FIRST_ANSWER = "firstans_"

    // 当天每场小测的明细（"dayquizlist_2026-12-14" → [{"id":"s-...","a":10,"c":8}]），场次按 id 幂等去重
    private const val PREFIX_DAY_QUIZ_LIST = "dayquizlist_"

    // 连续拿不到回执的次数（§6.1 D：≥3 时设置页顶部浮出灰行）
    private const val KEY_UNKNOWN_STREAK = "unknown_streak"

    // 守护端回执里的 `day`：它本机主快照已走到的那一天（yyyy-MM-dd）。
    // 判断「旧包」只能拿它比，不能拿「今天」比——见 flushQueue 的注释。
    private const val KEY_LAST_ACK_DAY = "last_ack_day"

    private const val ACTION = "com.family.screenlock.REPORT_WORD"
    private const val TARGET_PKG = "com.family.screenlock"
    private const val TARGET_CLS = "com.family.screenlock.WordReportReceiver"

    private const val MAX_QUEUE = 200
    private const val PREF_LIMIT_MIN = "viki_daily_limit_min" // 0 = 不限
    private const val PREF_BLOCK = "viki_block_when_done"
    private const val DEFAULT_LIMIT_MIN = 30
    private const val KEY_GOAL_NOTIFIED = "goal_notified_day"
    private const val GAP_CAP_MS = 60_000L
    private const val ACK_TIMEOUT_MS = 10_000L

    private var current: Session? = null

    /** 空闲浮层弹出期间暂停计时：暂停时段一律不计入，恢复后从恢复时刻重新起算 */
    private var paused = false

    private data class Session(
        val id: String,
        val type: String,
        val startedAt: Long,
        var lastTick: Long,
        /** 最后一次真实触控（点选项、点喇叭、翻页都算）：只用来扣空转，不参与作答间隔 */
        var lastTouch: Long,
        var durationMs: Long = 0,
        /** 本场已落盘到 daysec 的毫秒数：onAnswer 即时落盘增量，close 尾段再补，避免强杀丢时长 */
        var persistedMs: Long = 0,
        var newCount: Int = 0,
        var reviewCount: Int = 0,
        var answerCount: Int = 0,
        var correctCount: Int = 0,
        /** 翻卡结算次数（看新词卡点「下一篇」）：证明确实在看，不算作答 */
        var tickCount: Int = 0,
        /**
         * 词级首答记录（key = 小写单词）。上报口径按「词」算，不按「作答次数」算：
         * 同一个词被回炉补答再答对，也不会把首答结论改写成对。
         */
        val firstAnswers: MutableMap<String, WordFirst> = HashMap(),
        /**
         * 词级「已完成」记录（key = 小写单词）：只有这个词的全部题答完、调度真正写库（settle 成功）
         * 才记一笔。上报与首页「今日完成」都以它为准——答一半就退出、没结算的词不算完成。
         */
        val settledWords: MutableMap<String, WordDone> = HashMap(),
    )

    /**
     * 一个词在本会话里的首答快照。[book]/[unit] 用于守护端按课本分栏（`book + " U" + unit`）。
     */
    private data class WordFirst(
        val isNew: Boolean,
        val ok: Boolean,
        val book: String,
        val unit: Int?,
    )

    /**
     * 一个词「完成」时的结论（走过 settle 结算流程才产生）。[ok] 是这个词两题全对且没回炉过。
     */
    private data class WordDone(
        val isNew: Boolean,
        val ok: Boolean,
        val book: String,
        val unit: Int?,
    )

    /**
     * 当天的全量账（含本场）：给守护端「覆盖更新」用。
     *
     * 全部由客户端那本按词账推出，所以同一 `day_key` 下每次上报都是完整快照：
     * 重发、乱序、补发都不会让数字翻倍，守护端也不需要自己累加。
     */
    private data class DayTotals(
        val newWords: Int,
        val reviewWords: Int,
        val newOk: Int,
        val reviewOk: Int,
        val answerCount: Int,
        val durationSec: Long,
        val sessions: Int,
        val quizSessions: Int,
        /** 当日学习会话首答：每词只计第一次作答（不含小测/跟读） */
        val firstAnswers: Int,
        val firstCorrect: Int,
        /** 当天小测累计答题数 / 答对数（= 各场之和） */
        val quizAnswers: Int,
        val quizCorrect: Int,
        /** 当天每场小测明细：[{"id","a","c"}]，按场给个数，守护端可取当场也能自己加 */
        val quizItems: JSONArray,
        val books: JSONObject,
    )

    // ---------------------------------------------------------------- 会话

    fun begin(
        ctx: Context,
        type: String = "study",
    ) {
        val existing = current
        if (existing != null && existing.type == type) return
        close(ctx, "back")
        val now = System.currentTimeMillis()
        current = Session(id = newSessionId(now), type = type, startedAt = now, lastTick = now, lastTouch = now)
        Log.i(TAG, "session begin id=${current!!.id} type=$type")
    }

    /**
     * 每题作答调用一次；isNew=首学卡，isCorrect=非「忘记」。
     *
     * [wordKey] 传单词拼写（大小写不敏感）：同一个词只记一次「首答」，用于上报
     * `new_correct_words` / `review_correct_words`（百词斩口径：正确词数 / 词数）。
     * 不传时退化成旧的「按作答次数」计数，兼容 AnkiDroid 自带复习页。
     * [book]/[unit] 是这道题所属册与课，守护端据此按课本分栏。
     */
    fun onAnswer(
        ctx: Context,
        isNew: Boolean,
        isCorrect: Boolean,
        wordKey: String? = null,
        book: String? = null,
        unit: Int? = null,
    ) {
        val s = current ?: return
        // 浮层期间如果有了作答（正常不会，防御一下）：先按恢复处理，暂停时段不计
        if (paused) resume()
        val now = System.currentTimeMillis()
        // 有效时长：两次作答间隔超过 1 分钟视为离开，只按 1 分钟计
        val gap = now - s.lastTick
        s.durationMs += if (gap > GAP_CAP_MS) GAP_CAP_MS else gap
        s.lastTick = now
        s.lastTouch = now
        s.answerCount++
        s.correctCount += if (isCorrect) 1 else 0
        // #81 作答次数即时落账：不等 close，被杀 / 强杀后重拉不丢当日作答累计。
        runCatching {
            val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val ak = PREFIX_DAY_ANSWER + dayString(now)
            p.edit().putInt(ak, p.getInt(ak, 0) + 1).apply()
            flushDuration(p, now)
        }
        val key = wordKey?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (key != null) {
            val first = s.firstAnswers.putIfAbsent(key, WordFirst(isNew, isCorrect, book.orEmpty().trim(), unit))
            // 首页「首答正确率」：只记学习会话（study）里每个词当天第一次作答；
            // 小测（quiz）不算，回炉重答也不覆盖已有记录。
            if (first == null && s.type == "study") {
                runCatching {
                    val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    val fk = PREFIX_FIRST_ANSWER + dayString(now)
                    val obj = JSONObject(p.getString(fk, "{}") ?: "{}")
                    if (!obj.has(key)) {
                        obj.put(key, if (isCorrect) 1 else 0)
                        p.edit().putString(fk, obj.toString()).apply()
                    }
                }
            }
        } else {
            if (isNew) s.newCount++ else s.reviewCount++
        }
    }

    /**
     * 一个词「完成」时调用：这个词的全部题答完、走过结算流程（与首页/revlog 同一时刻）。
     * 注：VikiStudy.settle 对调度失败容错（失败也返回 true），所以这里记的是「结算流程走到」，不等于卡片一定写库成功。
     *
     * 为什么单独记一笔、而不是复用 [onAnswer]：作答只证明「看过/答过」，首页的「今日完成」和
     * 调度里新卡是否还在，都以结算为准。答到一半退出（比如只答了选择题就走）时，牌组里它仍是
     * 未学的新卡，这时若把它算成完成，首页 0/7 与上报 1 就会对不上——2026-12-13 实测踩过这个坑。
     *
     * [ok]：这个词是「两题全对且没回炉」才算对，回炉补对的照 scheduler 口径算错过。
     */
    fun onWordSettled(
        ctx: Context,
        isNew: Boolean,
        ok: Boolean,
        wordKey: String,
        book: String? = null,
        unit: Int? = null,
    ) {
        val s = current ?: return
        val key = wordKey.trim().lowercase()
        if (key.isEmpty()) return
        s.settledWords.putIfAbsent(key, WordDone(isNew, ok, book.orEmpty().trim(), unit))
        // #81 即时落账：不等 close，直接写当日按词账。进程被杀 / 升级强杀时本场已入帐，
        // 重拉后 mergeDayTotals 能从账本还原全量，不会从零开始（昨晚 02:41 丢账的根因）。
        runCatching {
            val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            persistSettledWord(prefs, dayString(System.currentTimeMillis()), key, WordDone(isNew, ok, book.orEmpty().trim(), unit))
        }
        Log.i(TAG, "session ${s.id} word done=$key new=$isNew ok=$ok total=${s.settledWords.size}")
    }

    /**
     * 页内任意触控（点选项、点喇叭、点下一题、滑一下都算）：只刷新 [Session.lastTouch]。
     * 触控本身就是学习动作——点喇叭说明在读这个词，所以这段间隔不能当空转扣掉。
     */
    fun touch() {
        val s = current ?: return
        if (paused) return
        s.lastTouch = System.currentTimeMillis()
    }

    /**
     * 翻卡结算：看新词卡点「下一篇」/「看完了」时调用。
     *
     * 翻卡不是作答（不增加 answerCount、不写调度），但它是真实的学习动作：
     * 结算后本会话就算「看过内容」，不会因为 0 作答被整条丢弃；单段同样受 [GAP_CAP_MS] 封顶。
     * 空闲仍由 30 秒浮层兜底——超过 30 秒没触控会先 [pause]，所以这里只结算真实阅读段。
     */
    fun tick() {
        val s = current ?: return
        if (paused) return
        val now = System.currentTimeMillis()
        val gap = (now - s.lastTick).coerceAtLeast(0L)
        s.durationMs += if (gap > GAP_CAP_MS) GAP_CAP_MS else gap
        s.lastTick = now
        s.lastTouch = now
        s.tickCount++
        Log.i(TAG, "session ${s.id} tick gap=${gap}ms used=${s.durationMs}ms cards=${s.tickCount}")
    }

    /**
     * 本场有效时长增量即时落盘（#81 强杀兜底）：不等 close 也能把已学时长写进 `daysec_<today>`，
     * 被杀 / 升级冷启动 replay 能读到累计时长。close 尾段再补一次，靠 [Session.persistedMs] 防重复累加。
     * 小测（quiz）会话不计时长，沿用 close 里 cappedMs=0 的口径，这里直接跳过。
     */
    private fun flushDuration(
        prefs: android.content.SharedPreferences,
        now: Long,
    ) {
        val s = current ?: return
        if (s.type == "quiz") return
        val today = dayString(now)
        if (prefs.getString(KEY_DAY, null) != today) {
            // 跨日对齐：当日时长从持久化 daysec_<today> 还原，不盲目清零，避免新日已落账时长被覆盖。
            val base = prefs.getLong(PREFIX_DAY_SEC + today, 0L)
            prefs
                .edit()
                .putString(KEY_DAY, today)
                .putLong(KEY_DAY_SEC, base)
                .apply()
            s.persistedMs = 0L
        }
        val deltaSec = (s.durationMs - s.persistedMs) / 1000
        if (deltaSec <= 0) return
        val used = prefs.getLong(KEY_DAY_SEC, 0L)
        prefs
            .edit()
            .putLong(KEY_DAY_SEC, used + deltaSec)
            .putLong(PREFIX_DAY_SEC + today, used + deltaSec)
            .apply()
        s.persistedMs += deltaSec * 1000
    }

    /**
     * 暂停计时（空闲浮层弹出时调用）：先把「到弹层这一刻」的有效时间结算进会话，再停表。
     *
     * 只扣「最后一次触控之后」的空转：这一段的起点是 [Session.lastTouch]，长度就是空闲阈值，
     * 之前的作答/点喇叭/翻页时间照常计入；作答间隔本身仍受 [GAP_CAP_MS] 上限约束。
     */
    fun pause(ctx: Context) {
        val s = current ?: return
        if (paused) return
        val now = System.currentTimeMillis()
        val gap = now - s.lastTick
        val idle = (now - s.lastTouch).coerceIn(0L, gap.coerceAtLeast(0L))
        val valid = (gap - idle).coerceAtLeast(0L)
        s.durationMs += if (valid > GAP_CAP_MS) GAP_CAP_MS else valid
        s.lastTick = now
        s.lastTouch = now
        paused = true
        Log.i(TAG, "session ${s.id} pause gap=${gap}ms idle=${idle}ms used=${s.durationMs}ms")
    }

    /** 恢复计时：从当前时刻重新起算，弹层停留的时间整段丢弃 */
    fun resume() {
        val s = current ?: return
        if (!paused) return
        paused = false
        val now = System.currentTimeMillis()
        s.lastTick = now
        s.lastTouch = now
        Log.i(TAG, "session ${s.id} resume")
    }

    /** 会话结束：正常返回 / 息屏 / 被杀前回调 */
    fun end(
        ctx: Context,
        exitReason: String,
    ) = close(ctx, exitReason)

    private fun close(
        ctx: Context,
        exitReason: String,
    ) {
        val s = current ?: return
        current = null
        val wasPaused = paused
        paused = false
        val now = System.currentTimeMillis()
        // 暂停中退出：弹层期间的停留一点不算，只留 pause 时已结算的部分
        val tail = if (wasPaused) 0L else now - s.lastTick
        s.durationMs += if (tail > GAP_CAP_MS) GAP_CAP_MS else tail
        // study 会话只翻卡、没作答，不产生完成量，也不落 dayword/dayanswer/daysec，
        // 直接丢弃不入队，避免上报一条 answer=0/sec=0 的空快照（#81 P2）；
        // quiz 维持原口径：既没作答也没翻卡才丢弃。
        val empty =
            if (s.type == "quiz") {
                s.answerCount == 0 && s.tickCount == 0
            } else {
                s.answerCount == 0
            }
        if (empty) {
            Log.i(TAG, "session ${s.id} 无作答（answers=${s.answerCount} cards=${s.tickCount}），丢弃")
            return
        }
        val payload = buildPayload(ctx, s, exitReason)
        Log.i(TAG, "session ${s.id} end reason=$exitReason answers=${s.answerCount} cards=${s.tickCount} used=${s.durationMs}ms")
        enqueue(ctx, s.id, payload)
        send(ctx, s.id, payload)
    }

    // ---------------------------------------------------------------- payload

    /** 按跟读入口（新词 / 复习例句 / 跟读小测）拆分统计，写入 `day_pron_<name>_*` 字段。 */
    private fun putPronSourceFields(
        json: JSONObject,
        prefix: String,
        latest: List<PronAttempt>,
        sourceName: String,
    ) {
        val rows = latest.filter { it.source == sourceName }
        val done = rows.filter { it.status == PronStatus.DONE && it.score != null }
        val avg =
            if (done.isEmpty()) {
                JSONObject.NULL
            } else {
                Math.round(done.sumOf { it.score ?: 0 }.toDouble() / done.size).toInt()
            }
        json.put(prefix + "done_count", done.size)
        json.put(prefix + "word_done_count", done.count { it.kind == PronKind.WORD })
        json.put(prefix + "sentence_done_count", done.count { it.kind == PronKind.SENTENCE })
        json.put(prefix + "avg_score", avg)
        json.put(prefix + "skipped_count", rows.count { it.status == PronStatus.SKIPPED })
        json.put(prefix + "no_speech_count", rows.count { it.status == PronStatus.NO_SPEECH })
    }

    private fun buildPayload(
        ctx: Context,
        s: Session,
        exitReason: String,
    ): String {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val today = dayString(now)
        if (prefs.getString(KEY_DAY, null) != today) {
            val base = prefs.getLong(PREFIX_DAY_SEC + today, 0L)
            prefs
                .edit()
                .putString(KEY_DAY, today)
                .putLong(KEY_DAY_SEC, base)
                .apply()
        }
        // #81 本场尾段/增量即时落盘：不等 close 也把已学时长写进 daysec，强杀冷启动 replay 不丢本场时长。
        flushDuration(prefs, now)
        val isQuiz = s.type == "quiz"
        // 2026-12-01：取消「每日 30 分钟」目标与计分封顶，只记录真实学习时长。
        // 2026-12-13：小测（随手练一练）首页明写「不计时长」，所以 quiz 会话时长记 0、
        // 也不累加进每天时长，否则首页「已学 X 分钟」和守护端 durationSec 都会被小测抬高。
        val cappedMs = if (isQuiz) 0L else s.durationMs
        // flushDuration 已把本场增量并入 KEY_DAY_SEC，这里直接取当日累计，不再二次加 cappedMs。
        val totalSec = prefs.getLong(KEY_DAY_SEC, 0L)
        prefs
            .edit()
            .putLong(KEY_DAY_SEC, totalSec)
            .putLong(PREFIX_DAY_SEC + today, totalSec)
            .apply()
        pruneDaySec(prefs)

        // ---- 词级口径（2026-12-12 守护端 v1.15.140 接口升级）----
        // 分母改成「去重词数」、分子是「首答即正确的词数」，与百词斩同口径；
        // 回炉补对不改变首答结论，所以不会洗成 100%。没有词级记录时退回旧的作答次数口径。
        val done = s.settledWords.values
        val firsts = s.firstAnswers.values
        // 完成量只认「做完并结算」的词（与首页 revlog / 牌组剩余数同一时刻）；答过没做完的不算。
        // 没有词级记录的旧路径（AnkiDroid 自带复习页）没有词可数，退回旧的计数累加。
        val newWords =
            when {
                done.isNotEmpty() -> done.count { it.isNew }
                firsts.isNotEmpty() -> 0
                else -> s.newCount
            }
        val reviewWords =
            when {
                done.isNotEmpty() -> done.count { !it.isNew }
                firsts.isNotEmpty() -> 0
                else -> s.reviewCount
            }
        val newOk = done.count { it.isNew && it.ok }
        val reviewOk = done.count { !it.isNew && it.ok }
        // 课本栏：整场会话只归一本（且只归一课）时才带 book/unit；跨书会话只进总账，
        // 避免把词算到错的书上——守护端拿不到 book 就不建课本栏。
        val books = done.map { it.book }.filter { it.isNotBlank() }.distinct()
        val units = done.mapNotNull { it.unit }.distinct()
        val book = books.singleOrNull()
        val unit = if (book != null && units.size == 1) units.first() else null

        // ---- 今日目标 / 今日完成量（含本场，绝对值快照；字段可选，守护端缺失即回落自累加）----
        val (goalNew, goalRev) = resolveGoals(ctx, today)
        // 当天全量（2026-12-14）：守护端改成「整条覆盖」，不再自己累加。
        // 2026-12-15：`done_*` 不再单独记一本账，直接取 `day_*`（与守护端的交叉校验永不分叉）。
        val day = mergeDayTotals(prefs, s, today, isQuiz, totalSec)
        val doneNew = day.newWords
        val doneRev = day.reviewWords

        return JSONObject()
            .apply {
                put("session_id", s.id)
                put("session_type", s.type)
                put("duration_ms", cappedMs)
                // quiz 会话强制新学为 0（守护端同规则，这里先自己守住）
                put("new_count", if (isQuiz) 0 else newWords)
                put("review_count", reviewWords)
                // 今日目标（首页口径）/ 今日完成（去重词数，含本场）；完成量可以超目标，不截断
                put("goal_new", goalNew)
                put("goal_review", goalRev)
                put("done_new", doneNew)
                put("done_review", doneRev)
                // ---- 当日全量（覆盖用；重发/乱序都同一份快照）----
                put("day_key", today)
                put("day_new", day.newWords)
                put("day_review", day.reviewWords)
                put("day_new_ok", day.newOk)
                put("day_review_ok", day.reviewOk)
                put("day_correct_count", day.newOk + day.reviewOk)
                put("day_answer_count", day.answerCount)
                put("day_duration_sec", day.durationSec)
                put("day_sessions", day.sessions)
                put("day_quiz_sessions", day.quizSessions)
                put("day_quiz_answer_count", day.quizAnswers)
                put("day_quiz_correct_count", day.quizCorrect)
                put("day_quiz_items", day.quizItems)
                put("day_books", day.books)
                // 首答正确率（学习会话里每个词当天第一次作答；不含小测/跟读）
                put("day_first_answer_count", day.firstAnswers)
                put("day_first_correct_count", day.firstCorrect)
                put(
                    "day_first_accuracy",
                    if (day.firstAnswers > 0) {
                        Math.round(day.firstCorrect * 100.0 / day.firstAnswers).toInt()
                    } else {
                        JSONObject.NULL
                    },
                )
                // 今日跟读（从 pron-YYYYMMDD.jsonl 聚合；只统计 DONE，跳过/无声音单列）
                val ps = VikiPron.dayStatsFromLog(ctx, today)
                val doneLatest = ps.latest.filter { it.status == com.ichi2.anki.viki.PronStatus.DONE && it.score != null }
                put("day_pron_total_count", ps.total)
                put("day_pron_done_count", doneLatest.size)
                put("day_pron_word_done_count", doneLatest.count { it.kind == com.ichi2.anki.viki.PronKind.WORD })
                put("day_pron_sentence_done_count", doneLatest.count { it.kind == com.ichi2.anki.viki.PronKind.SENTENCE })
                put("day_pron_avg_score", ps.avgScore ?: JSONObject.NULL)
                put("day_pron_skipped_count", ps.skipped)
                put("day_pron_no_speech_count", ps.latest.count { it.status == com.ichi2.anki.viki.PronStatus.NO_SPEECH })
                put("day_pron_perfect_count", ps.perfect)
                put("day_pron_great_count", ps.great)
                put("day_pron_good_count", ps.good)
                put("day_pron_keep_going_count", ps.keepGoing)
                put("day_pron_try_again_count", ps.tryAgain)
                putPronSourceFields(this, "day_pron_new_", ps.latest, "NEW_WORD")
                putPronSourceFields(this, "day_pron_review_", ps.latest, "REVIEW_SENTENCE")
                putPronSourceFields(this, "day_pron_quiz_", ps.latest, "QUIZ")
                put("answer_count", s.answerCount)
                // 首答口径也收到词上：同一词只算一次，旧卡片（correct/first_answer）跟着变准
                put("correct_count", if (done.isNotEmpty() || firsts.isNotEmpty()) done.count { it.ok } else s.correctCount)
                put("first_answer_count", if (firsts.isEmpty()) s.answerCount else firsts.size)
                // 方案 A：正确词数 / 词数（词级零失误口径）
                put("new_correct_words", if (isQuiz) 0 else newOk)
                put("review_correct_words", reviewOk)
                if (book != null) {
                    put("book", book)
                    unit?.let { put("unit", it) }
                }
                put("started_at", iso8601(s.startedAt))
                put("ended_at", iso8601(System.currentTimeMillis()))
                put("exit_reason", exitReason)
                put("idle_ms", 0)
                put("offline", true)
                put("suspicious", false)
            }.toString()
    }

    /**
     * 每日时长上限：已废弃（2026-12-01 起产品不再设每日时长目标，只记录真实时长）。
     * 恒返回 0，让 [consumeGoalNotification] / [goalLocked] 自然失效，同时保留函数签名给调用方。
     */
    @Suppress("UNUSED_PARAMETER")
    fun dailyLimitSec(ctx: Context): Long = 0

    /**
     * 首页把「今日目标」算出来的那一刻调一次（VikiGoal.vikiGoalPlan），记成当天快照。
     *
     * 为什么要快照而不是报告层重算：复习目标 revTarget = min(设置上限, 当日到期数 + 今日已过数)，
     * 依赖当天真实到期量，报告层算不出来；只取首页那份，家长端看到的数与孩子看到的数才能对上。
     */
    fun noteGoalSnapshot(
        ctx: Context,
        newTarget: Int,
        reviewTarget: Int,
    ) {
        runCatching {
            val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val today = dayString(System.currentTimeMillis())
            val n = newTarget.coerceIn(0, 200)
            val r = reviewTarget.coerceIn(0, 200)
            if (prefs.getString(KEY_GOAL_SNAP_DAY, null) == today &&
                prefs.getInt(KEY_GOAL_SNAP_NEW, -1) == n &&
                prefs.getInt(KEY_GOAL_SNAP_REV, -1) == r
            ) {
                return
            }
            prefs
                .edit()
                .putString(KEY_GOAL_SNAP_DAY, today)
                .putInt(KEY_GOAL_SNAP_NEW, n)
                .putInt(KEY_GOAL_SNAP_REV, r)
                .apply()
            Log.i(TAG, "goal snapshot day=$today new=$n review=$r")
        }
    }

    /**
     * 今日目标（new, review）。优先用当天快照；快照不在（没进过首页/隔了夜）回落到设置里的每日目标，
     * 保证字段永远有值，不会因为某天没打开首页就缺一截。
     */
    private fun resolveGoals(
        ctx: Context,
        today: String,
    ): Pair<Int, Int> {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val snapDay = prefs.getString(KEY_GOAL_SNAP_DAY, null)
        if (snapDay == today) {
            val n = prefs.getInt(KEY_GOAL_SNAP_NEW, -1)
            val r = prefs.getInt(KEY_GOAL_SNAP_REV, -1)
            if (n >= 0 && r >= 0) return n.coerceIn(0, 200) to r.coerceIn(0, 200)
        }
        return runCatching { vikiGoalNew(ctx).coerceIn(0, 200) to vikiGoalReview(ctx).coerceIn(0, 200) }
            .getOrDefault(0 to 0)
    }

    /**
     * 上报「今日计划」包（`session_type="plan"`）：只带今日目标 `goal_new` / `goal_review`，
     * 不带任何完成计数、时长或答对数（#56，需求《今日计划上报》）。
     *
     * 与学习场次解耦：
     * - 不落补发队列、不写当日账、不计健康度 streak；旧守护端回 2（bad_payload）或无接收方，
     *   一律丢弃，不重试、不提示用户。
     * - 幂等：当天且目标值没变就不重发；目标被改（设置页）或库存收窄后变化，换新 id 再发一条。
     *
     * [goalNew] / [goalReview] 传收窄后的目标；不传则回落当天快照 / 设置值。
     */
    fun sendPlan(
        ctx: Context,
        goalNew: Int? = null,
        goalReview: Int? = null,
    ) {
        runCatching {
            val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val today = dayString(System.currentTimeMillis())
            val (snapN, snapR) = resolveGoals(ctx, today)
            val n = (goalNew ?: snapN).coerceIn(0, 200)
            val r = (goalReview ?: snapR).coerceIn(0, 200)
            val same =
                prefs.getString(KEY_PLAN_DAY, null) == today &&
                    prefs.getInt(KEY_PLAN_NEW, -1) == n &&
                    prefs.getInt(KEY_PLAN_REV, -1) == r
            if (same) {
                Log.i(TAG, "plan 当天同值 ($n/$r)，不重发")
                return
            }
            val sid = "plan-${today.replace("-", "")}-${UUID.randomUUID().toString().replace("-", "").take(4)}"
            val payload =
                JSONObject()
                    .apply {
                        put("session_id", sid)
                        put("session_type", "plan")
                        put("goal_new", n)
                        put("goal_review", r)
                        put("day_key", today)
                        put("generated_at", iso8601(System.currentTimeMillis()))
                    }.toString()
            prefs
                .edit()
                .putString(KEY_PLAN_DAY, today)
                .putInt(KEY_PLAN_NEW, n)
                .putInt(KEY_PLAN_REV, r)
                .putString(KEY_PLAN_SID, sid)
                .apply()
            sendPlanBroadcast(ctx, sid, payload)
            Log.i(TAG, "plan 发送 sid=$sid new=$n review=$r")
        }
    }

    /** plan 包专用有序广播：回执只记日志，不碰队列 / 状态 / streak；失败即丢弃。 */
    private fun sendPlanBroadcast(
        ctx: Context,
        sid: String,
        payload: String,
    ) {
        val intent =
            Intent(ACTION).apply {
                setComponent(ComponentName(TARGET_PKG, TARGET_CLS))
                putExtra("payload", payload)
            }
        val appCtx = ctx.applicationContext
        val handler = Handler(Looper.getMainLooper())
        var settled = false
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    c: Context,
                    intent: Intent,
                ) {
                    if (settled) return
                    settled = true
                    when {
                        resultCode == 0 -> Log.i(TAG, "plan $sid accepted")
                        resultCode == 1 -> Log.i(TAG, "plan $sid duplicate")
                        resultCode == 2 -> Log.w(TAG, "plan $sid rejected: $resultData（旧守护不认 plan，丢弃）")
                        else -> Log.w(TAG, "plan $sid 无回执（缺接收方/无权限），丢弃")
                    }
                }
            }
        try {
            appCtx.sendOrderedBroadcast(intent, null, receiver, handler, android.app.Activity.RESULT_CANCELED, null, null)
        } catch (e: Exception) {
            Log.w(TAG, "plan $sid 发送异常: ${e.message}")
        }
    }

    /**
     * 把一个已结算词写入当日按词账（`putIfAbsent`，同词当天只记一笔）。
     * `onWordSettled` 即时落账与 `mergeDayTotals` close 落账共用，避免两套写入分叉。
     */
    private fun persistSettledWord(
        prefs: android.content.SharedPreferences,
        dayKey: String,
        word: String,
        done: WordDone,
    ) {
        val key = PREFIX_DAY_WORDS + dayKey
        val words =
            runCatching { JSONObject(prefs.getString(key, "{}") ?: "{}") }.getOrDefault(JSONObject())
        if (words.has(word)) return
        words.put(
            word,
            JSONObject().apply {
                put("n", if (done.isNew) 1 else 0)
                put("ok", if (done.ok) 1 else 0)
                if (done.book.isNotBlank()) put("b", done.book)
                done.unit?.let { put("u", it) }
            },
        )
        prefs.edit().putString(key, words.toString()).apply()
    }

    /**
     * 合并本场进「当日按词账」，并算出当天全量（含本场）。
     *
     * 按词存：同一个词当天只记一笔（`putIfAbsent`），一个词当天先当新词学、又当复习考，
     * 只算新词侧——`done_new` / `done_review` 也直接取这本账，两处不可能对不上
     * （2026-12-15 起不再单独记一本 done 账）。
     * 不带 wordKey 的老路径（AnkiDroid 自带复习页）没有词可去重，退化成按计数累加。
     * 课本栏按词归书：整场跨册也能正确落到各自书里（单场 payload 里的 `book` 仍是「整场同册才带」）。
     */
    private fun mergeDayTotals(
        prefs: android.content.SharedPreferences,
        s: Session,
        today: String,
        isQuiz: Boolean,
        daySec: Long,
    ): DayTotals {
        val key = PREFIX_DAY_WORDS + today
        // 本场已结算词落账（onWordSettled 已即时写过一遍，这里幂等兜底），随后重读账本供统计
        s.settledWords.forEach { (word, done) -> persistSettledWord(prefs, today, word, done) }
        val words =
            runCatching { JSONObject(prefs.getString(key, "{}") ?: "{}") }.getOrDefault(JSONObject())
        // 作答次数已在 onAnswer 即时累加进 dayanswer_，这里只读累计，不再叠加本场 s.answerCount
        val ans = prefs.getInt(PREFIX_DAY_ANSWER + today, 0)
        val sess = prefs.getInt(PREFIX_DAY_SESSIONS + today, 0) + 1
        val quiz = prefs.getInt(PREFIX_DAY_QUIZ + today, 0) + if (isQuiz) 1 else 0

        // 老路径（无 wordKey 的作答，如 AnkiDroid 自带复习页）没有词可去重，只能按计数累加
        var legacyNew = prefs.getInt(PREFIX_DONE_NEW_CNT + today, 0)
        var legacyRev = prefs.getInt(PREFIX_DONE_REV_CNT + today, 0)
        if (s.settledWords.isEmpty() && s.firstAnswers.isEmpty()) {
            legacyNew += s.newCount
            legacyRev += s.reviewCount
        }

        // 小测：每场一行明细（id 幂等），场次/答题数/答对数都从明细推出来，三者天然自洽
        val quizKey = PREFIX_DAY_QUIZ_LIST + today
        val quizList =
            runCatching { JSONArray(prefs.getString(quizKey, "[]") ?: "[]") }.getOrDefault(JSONArray())
        if (isQuiz) {
            var replaced = false
            for (i in 0 until quizList.length()) {
                val one = quizList.optJSONObject(i) ?: continue
                if (one.optString("id") == s.id) {
                    one.put("a", s.answerCount)
                    one.put("c", s.correctCount)
                    one.put("t", s.type)
                    replaced = true
                    break
                }
            }
            if (!replaced) {
                quizList.put(
                    JSONObject().apply {
                        put("id", s.id)
                        put("a", s.answerCount)
                        put("c", s.correctCount)
                        put("t", s.type)
                        put("at", iso8601(s.startedAt))
                    },
                )
            }
        }
        var qAns = 0
        var qOk = 0
        for (i in 0 until quizList.length()) {
            val one = quizList.optJSONObject(i) ?: continue
            qAns += one.optInt("a")
            qOk += one.optInt("c")
        }
        prefs
            .edit()
            .putString(key, words.toString())
            .putInt(PREFIX_DAY_ANSWER + today, ans)
            .putInt(PREFIX_DAY_SESSIONS + today, sess)
            .putInt(PREFIX_DAY_QUIZ + today, quiz)
            .putString(quizKey, quizList.toString())
            .putInt(PREFIX_DONE_NEW_CNT + today, legacyNew)
            .putInt(PREFIX_DONE_REV_CNT + today, legacyRev)
            .apply()

        var nNew = 0
        var nRev = 0
        var okNew = 0
        var okRev = 0
        val books = JSONObject()
        words.keys().forEach { w ->
            val o = words.optJSONObject(w) ?: return@forEach
            val isNew = o.optInt("n") == 1
            val ok = o.optInt("ok") == 1
            if (isNew) {
                nNew++
                if (ok) okNew++
            } else {
                nRev++
                if (ok) okRev++
            }
            val book = o.optString("b")
            if (book.isNotBlank()) {
                val cell = books.optJSONObject(book) ?: JSONObject().also { books.put(book, it) }
                val side = if (isNew) "new" else "review"
                val one = cell.optJSONObject(side) ?: JSONObject().also { cell.put(side, it) }
                one.put("n", one.optInt("n") + 1)
                one.put("ok", one.optInt("ok") + (if (ok) 1 else 0))
            }
        }
        // 每本书两个 sides 都给齐（守护端覆盖时不会因为缺 key 把旧值留下）
        books.keys().forEach { b ->
            val cell = books.optJSONObject(b) ?: return@forEach
            listOf("new", "review").forEach { side ->
                if (!cell.has(side)) {
                    cell.put(
                        side,
                        JSONObject().apply {
                            put("n", 0)
                            put("ok", 0)
                        },
                    )
                }
            }
        }
        val (firstAnsTotal, firstAnsCorrect) = firstAnswerStatsFromPrefs(prefs, today)
        return DayTotals(
            nNew + legacyNew,
            nRev + legacyRev,
            okNew,
            okRev,
            ans,
            daySec,
            sess,
            quiz,
            firstAnsTotal,
            firstAnsCorrect,
            qAns,
            qOk,
            quizList,
            books,
        )
    }

    /** 只留最近 [KEEP_DONE_DAY] 天的账本，避免 SharedPreferences 无限长 */
    private fun pruneDayDone(prefs: android.content.SharedPreferences) {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val oldest = fmt.format(Date(System.currentTimeMillis() - KEEP_DONE_DAY.toLong() * 86_400_000L))
        val stale =
            prefs.all
                .keys
                .filter { k ->
                    (
                        k.startsWith(PREFIX_DONE_NEW_SET) || k.startsWith(PREFIX_DONE_REV_SET) ||
                            k.startsWith(PREFIX_DONE_NEW_CNT) || k.startsWith(PREFIX_DONE_REV_CNT) ||
                            k.startsWith(PREFIX_DAY_WORDS) || k.startsWith(PREFIX_DAY_ANSWER) ||
                            k.startsWith(PREFIX_DAY_SESSIONS) || k.startsWith(PREFIX_DAY_QUIZ) ||
                            k.startsWith(PREFIX_FIRST_ANSWER)
                    ) &&
                        k.takeLast(10) < oldest
                }
        if (stale.isEmpty()) return
        val editor = prefs.edit()
        stale.forEach { editor.remove(it) }
        editor.apply()
    }

    /** 某一学习日（yyyy-MM-dd 起始日期，04:00 cutoff）的计分秒数；没有记录返回 0 */
    fun usedSecOn(
        ctx: Context,
        day: String,
    ): Long = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(PREFIX_DAY_SEC + day, 0L)

    /**
     * 指定学习日按词账里已结算的 (新词数, 复习词数)——词级去重，与上报 `day_new` / `day_review` 同源。
     * `dayword_` 只收带 wordKey 的 Viki 会话；不带 wordKey 的老路径（AnkiDroid 自带复习页）
     * 只累加 `donecnt_*`，所以两本账相加才是当天全量。首页、报告页都从这一处取数。
     */
    fun settledOn(
        ctx: Context,
        dayKey: String,
    ): Pair<Int, Int> {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val words =
            runCatching { JSONObject(prefs.getString(PREFIX_DAY_WORDS + dayKey, "{}") ?: "{}") }
                .getOrDefault(JSONObject())
        var nNew = 0
        var nRev = 0
        words.keys().forEach { w ->
            val o = words.optJSONObject(w) ?: return@forEach
            if (o.optInt("n") == 1) nNew++ else nRev++
        }
        val legacyNew = prefs.getInt(PREFIX_DONE_NEW_CNT + dayKey, 0)
        val legacyRev = prefs.getInt(PREFIX_DONE_REV_CNT + dayKey, 0)
        return (nNew + legacyNew) to (nRev + legacyRev)
    }

    /** 指定学习日按词账里归入「新词」侧的小写词集合（掌握档「今日新词里认得/会写」用） */
    fun settledNewWordsOn(
        ctx: Context,
        dayKey: String,
    ): Set<String> {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val words =
            runCatching { JSONObject(prefs.getString(PREFIX_DAY_WORDS + dayKey, "{}") ?: "{}") }
                .getOrDefault(JSONObject())
        val out = HashSet<String>()
        words.keys().forEach { w ->
            val o = words.optJSONObject(w) ?: return@forEach
            if (o.optInt("n") == 1) out.add(w)
        }
        return out
    }

    /** 这一学习日是否已有按词账/旧计数落盘（没有才允许统计页回退到 revlog 行数） */
    fun hasDayLedger(
        ctx: Context,
        dayKey: String,
    ): Boolean {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.contains(PREFIX_DAY_WORDS + dayKey) ||
            prefs.contains(PREFIX_DONE_NEW_CNT + dayKey) ||
            prefs.contains(PREFIX_DONE_REV_CNT + dayKey)
    }

    /**
     * 当日按词账里已结算的 (新词数, 复习词数)。
     * 首页进度、剩余预算读数都从这里取，不再各自数 revlog 行：type=0 行会把已学词的重考、
     * 同词跨册副本重复累计成新词（#73③）。口径见 SPEC §9.3「跨册同词口径」。
     */
    fun settledToday(ctx: Context): Pair<Int, Int> = settledOn(ctx, dayString(System.currentTimeMillis()))

    /**
     * 某学习日学习会话的「首答」统计：(首答总数, 首答答对数)。
     * 每个词当天只计第一次作答；不含小测和跟读。
     */
    fun firstAnswerStatsOn(
        ctx: Context,
        dayKey: String,
    ): Pair<Int, Int> =
        firstAnswerStatsFromPrefs(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE), dayKey)

    private fun firstAnswerStatsFromPrefs(
        prefs: android.content.SharedPreferences,
        dayKey: String,
    ): Pair<Int, Int> {
        val obj =
            runCatching { JSONObject(prefs.getString(PREFIX_FIRST_ANSWER + dayKey, "{}") ?: "{}") }
                .getOrDefault(JSONObject())
        var total = 0
        var correct = 0
        obj.keys().forEach { w ->
            total++
            if (obj.optInt(w, 0) == 1) correct++
        }
        return total to correct
    }

    // 只保留最近 KEEP_DAY_SEC 天，避免 SharedPreferences 无限长
    private fun pruneDaySec(prefs: android.content.SharedPreferences) {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val oldest =
            fmt.format(Date(System.currentTimeMillis() - KEEP_DAY_SEC.toLong() * 86_400_000L))
        val stale =
            prefs.all
                .keys
                .filter { it.startsWith(PREFIX_DAY_SEC) }
                .filter { it.removePrefix(PREFIX_DAY_SEC) < oldest }
        if (stale.isEmpty()) return
        val editor = prefs.edit()
        stale.forEach { editor.remove(it) }
        editor.apply()
    }

    /** 当日已计分秒数（本地累计，含守护端回填值） */
    fun todayUsedSec(ctx: Context): Long {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = dayString(System.currentTimeMillis())
        if (prefs.getString(KEY_DAY, null) != today) return 0
        return prefs.getLong(KEY_DAY_SEC, 0L)
    }

    /**
     * 到达上限时返回 true（每天只提示一次），由复习页决定弹提示或不弹。
     * 默认只提示不阻断；"到点锁定"由家长开关控制（默认关）。
     */
    fun consumeGoalNotification(ctx: Context): Boolean {
        val limit = dailyLimitSec(ctx)
        if (limit <= 0) return false
        if (todayUsedSec(ctx) < limit) return false
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = dayString(System.currentTimeMillis())
        if (prefs.getString(KEY_GOAL_NOTIFIED, null) == today) return false
        prefs.edit().putString(KEY_GOAL_NOTIFIED, today).apply()
        return true
    }

    /** 家长开关：到点锁定（默认关，需家长密码；设置页「Viki 设置」里改） */
    fun blockWhenGoalReached(ctx: Context): Boolean {
        val appPrefs = PreferenceManager.getDefaultSharedPreferences(ctx)
        if (appPrefs.contains(PREF_BLOCK)) return appPrefs.getBoolean(PREF_BLOCK, false)
        // 兼容旧版本：值写在 viki_word_report 里
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(PREF_BLOCK, false)
    }

    /** 到点锁定生效中：开了开关且今天已到上限 */
    fun goalLocked(ctx: Context): Boolean {
        if (!blockWhenGoalReached(ctx)) return false
        val limit = dailyLimitSec(ctx)
        return limit > 0 && todayUsedSec(ctx) >= limit
    }

    // ---------------------------------------------------------------- 上报健康度（§6.1 D）

    /** 连续拿不到回执的次数；一次 accepted/duplicate 后清零 */
    fun unknownStreak(ctx: Context): Int = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_UNKNOWN_STREAK, 0)

    /** 待续传（pending/unknown）条数 */
    fun pendingCount(ctx: Context): Int {
        val arr = JSONArray(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_QUEUE, "[]"))
        var n = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("state") in setOf("pending", "unknown")) n++
        }
        return n
    }

    /** 手动重发：清掉异常计数并把 pending/unknown 全部重发一次 */
    fun retryNow(ctx: Context) {
        ctx
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_UNKNOWN_STREAK, 0)
            .apply()
        flushQueue(ctx)
    }

    private fun bumpStreak(
        ctx: Context,
        reset: Boolean,
    ) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (reset) {
            if (prefs.getInt(KEY_UNKNOWN_STREAK, 0) != 0) prefs.edit().putInt(KEY_UNKNOWN_STREAK, 0).apply()
        } else {
            prefs.edit().putInt(KEY_UNKNOWN_STREAK, prefs.getInt(KEY_UNKNOWN_STREAK, 0) + 1).apply()
        }
    }

    // ---------------------------------------------------------------- 队列

    private fun enqueue(
        ctx: Context,
        sid: String,
        payload: String,
    ) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString(KEY_QUEUE, "[]"))
        val entry =
            JSONObject().apply {
                put("session_id", sid)
                put("payload", payload)
                put("state", "pending")
                put("attempts", 0)
                put("ts", System.currentTimeMillis())
            }
        arr.put(entry)
        while (arr.length() > MAX_QUEUE) arr.remove(0)
        prefs.edit().putString(KEY_QUEUE, arr.toString()).apply()
    }

    private fun setState(
        ctx: Context,
        sid: String,
        state: String,
        detail: String? = null,
    ) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString(KEY_QUEUE, "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("session_id") == sid) {
                o.put("state", state)
                o.put("attempts", o.optInt("attempts") + 1)
                if (detail != null) o.put("detail", detail)
            }
        }
        // 终态条目保留最近 40 条，避免无限膨胀
        val keep = JSONArray()
        var done = 0
        for (i in arr.length() - 1 downTo 0) {
            val o = arr.optJSONObject(i) ?: continue
            val terminal = o.optString("state") in setOf("accepted", "duplicate", "rejected")
            if (terminal) {
                if (done >= 40) continue
                done++
            }
            keep.put(o)
        }
        val ordered = JSONArray()
        for (i in keep.length() - 1 downTo 0) ordered.put(keep.opt(i))
        prefs.edit().putString(KEY_QUEUE, ordered.toString()).apply()
    }

    /**
     * load 阶段校正学习日键（#81 P2）：跨日 / 冷启动后 `day` 可能残留旧学习日，
     * 这里对齐到当前学习日；当日时长从持久化 `daysec_<today>` 还原，不盲目清零，
     * 避免新日已落账的时长被读成 0 或被旧值带过来。
     */
    private fun reconcileDay(
        prefs: android.content.SharedPreferences,
        today: String,
    ) {
        if (prefs.getString(KEY_DAY, null) == today) return
        val sec = prefs.getLong(PREFIX_DAY_SEC + today, 0L)
        prefs
            .edit()
            .putString(KEY_DAY, today)
            .putLong(KEY_DAY_SEC, sec)
            .apply()
    }

    /** App 启动/回前台补发 */
    fun flushQueue(ctx: Context) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = dayString(System.currentTimeMillis())
        reconcileDay(prefs, today)
        // 守护端主快照走到的那天（回执 `day`）。只有「比它更早」的包才真的没救：
        // 主快照还停在昨天时，昨天 23:50 断网学的那一场它照样会合并、随心跳补进云端，
        // 我们先丢掉就等于把它从账里抹了。所以阈值用 ackDay，不是 today。
        val ackDay = prefs.getString(KEY_LAST_ACK_DAY, null)?.takeIf { isDayString(it) }
        val arr = JSONArray(prefs.getString(KEY_QUEUE, "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val state = o.optString("state")
            if (state == "pending" || state == "unknown") {
                val sid = o.optString("session_id")
                val payload = o.optString("payload")
                val key = payloadDayKey(payload)?.takeIf { isDayString(it) }
                if (key != null && ackDay != null && ackDay <= today && key < ackDay) {
                    // 主快照已经翻篇，这一场落在更早的日期上，守护端会直接判 stale。
                    setState(ctx, sid, "rejected", "stale_day")
                    Log.i(TAG, "session $sid day_key=$key < ack_day=$ackDay，丢弃不再重发")
                    continue
                }
                // 其余一律照发一次：不知道 ackDay 时（首次安装/清数据）也发，
                // 守护端对真过期包回执 1（duplicate），不会触发重试，最多白跑一次广播。
                if (key != null && key != today) {
                    Log.i(TAG, "session $sid day_key=$key != today=$today，但 ack_day=$ackDay，仍补发一次")
                }
                send(ctx, sid, payload)
            }
        }
        // #81 被杀/升级兜底：本场 close 没跑、没入队，但当日账本已被即时落账；队列又无当天记录时，
        // 按账本造一条全量快照补发，避免守护端只看到新进程从零开始的少量词。
        runCatching { replayTodayIfNeeded(ctx) }
    }

    /**
     * 被杀 / 升级 / 强杀兜底：close 未执行 → 本场没入队，但 `onWordSettled` / `onAnswer` 已即时写当日账本。
     * 重拉起后若队列里还没有任何当天记录、而账本有完成量 / 作答 / 时长，就按账本补一条全量快照。
     * 守护端按 day_key 覆盖合并，重复补不会翻倍。
     */
    private fun replayTodayIfNeeded(ctx: Context) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = dayString(System.currentTimeMillis())
        val wordsKey = PREFIX_DAY_WORDS + today
        val words =
            runCatching { JSONObject(prefs.getString(wordsKey, "{}") ?: "{}") }.getOrDefault(JSONObject())
        val ans = prefs.getInt(PREFIX_DAY_ANSWER + today, 0)
        val sec = prefs.getLong(PREFIX_DAY_SEC + today, 0L)
        if (words.length() == 0 && ans == 0 && sec == 0L) return

        // 队列里已有当天任意记录（含已回执），说明当天进度已带上，不重复补。
        // payload 在队列里是 JSON 字符串，必须用 payloadDayKey 解析，不能 optJSONObject。
        val arr = JSONArray(prefs.getString(KEY_QUEUE, "[]"))
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i) ?: continue
            if (payloadDayKey(p.optString("payload")) == today) return
        }

        var nNew = 0
        var nRev = 0
        var okNew = 0
        var okRev = 0
        val books = JSONObject()
        words.keys().forEach { w ->
            val o = words.optJSONObject(w) ?: return@forEach
            val isNew = o.optInt("n") == 1
            val ok = o.optInt("ok") == 1
            if (isNew) {
                nNew++
                if (ok) okNew++
            } else {
                nRev++
                if (ok) okRev++
            }
            val book = o.optString("b")
            if (book.isNotBlank()) {
                val cell = books.optJSONObject(book) ?: JSONObject().also { books.put(book, it) }
                val side = if (isNew) "new" else "review"
                val one = cell.optJSONObject(side) ?: JSONObject().also { cell.put(side, it) }
                one.put("n", one.optInt("n") + 1)
                one.put("ok", one.optInt("ok") + (if (ok) 1 else 0))
            }
        }
        books.keys().forEach { b ->
            val cell = books.optJSONObject(b) ?: return@forEach
            listOf("new", "review").forEach { side ->
                if (!cell.has(side)) {
                    cell.put(
                        side,
                        JSONObject().apply {
                            put("n", 0)
                            put("ok", 0)
                        },
                    )
                }
            }
        }

        val (goalNew, goalRev) = resolveGoals(ctx, today)
        val sid = "replay-$today-${UUID.randomUUID().toString().replace("-", "").take(4)}"
        val payload =
            JSONObject()
                .apply {
                    put("session_id", sid)
                    put("session_type", "study")
                    put("day_key", today)
                    put("goal_new", goalNew)
                    put("goal_review", goalRev)
                    put("done_new", nNew)
                    put("done_review", nRev)
                    put("day_new", nNew)
                    put("day_review", nRev)
                    put("day_new_ok", okNew)
                    put("day_review_ok", okRev)
                    put("day_correct_count", okNew + okRev)
                    put("day_answer_count", ans)
                    put("day_duration_sec", sec)
                    put("day_books", books)
                    // 接收器必填校验：new_count/review_count/duration_ms 缺失会被判 bad_payload。
                    // replay 是全天累计口径，新词/复习数取当日账本，时长由当日秒数换算毫秒。
                    put("new_count", nNew)
                    put("review_count", nRev)
                    put("duration_ms", sec * 1000L)
                    put("answer_count", ans)
                    put("correct_count", okNew + okRev)
                    put("new_correct_words", okNew)
                    put("review_correct_words", okRev)
                }
        enqueue(ctx, sid, payload.toString())
        Log.i(TAG, "被杀兜底：账本 $nNew 新/$nRev 复习，队列无当天记录，补发全量快照 $sid")
        send(ctx, sid, payload.toString())
    }

    // ---------------------------------------------------------------- 发送

    /**
     * 显式有序广播 + 回执。判定必须同时看 resultCode 与 extras（§9.8）：
     * 无接收方或无权限时 resultCode 仍是初始值、extras 为空。
     */
    private fun send(
        ctx: Context,
        sid: String,
        payload: String,
    ) {
        val intent =
            Intent(ACTION).apply {
                setComponent(ComponentName(TARGET_PKG, TARGET_CLS))
                putExtra("payload", payload)
            }
        val appCtx = ctx.applicationContext
        val handler = Handler(Looper.getMainLooper())
        var settled = false
        val timeout =
            Runnable {
                if (!settled) {
                    settled = true
                    Log.w(TAG, "session $sid 回执超时 → unknown")
                    setState(appCtx, sid, "unknown", "timeout")
                    bumpStreak(appCtx, reset = false)
                }
            }
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    c: Context,
                    intent: Intent,
                ) {
                    if (settled) return
                    settled = true
                    handler.removeCallbacks(timeout)
                    val extras = getResultExtras(false)
                    val hasDay = extras?.containsKey("day") == true
                    val sec = extras?.getInt("today_duration_sec", -1) ?: -1
                    if (sec >= 0) {
                        appCtx
                            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                            .edit()
                            .putLong("last_today_sec", sec.toLong())
                            .apply()
                    }
                    // 记住守护端主快照走到的那天，给 flushQueue 判「真过期」用
                    val ackDay = extras?.getString("day")?.takeIf { isDayString(it) }
                    if (ackDay != null) {
                        appCtx
                            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                            .edit()
                            .putString(KEY_LAST_ACK_DAY, ackDay)
                            .apply()
                    }
                    when {
                        resultCode == 0 && hasDay -> {
                            setState(appCtx, sid, "accepted")
                            bumpStreak(appCtx, reset = true)
                            Log.i(TAG, "session $sid accepted today_sec=$sec")
                        }
                        resultCode == 1 && hasDay -> {
                            setState(appCtx, sid, "duplicate")
                            bumpStreak(appCtx, reset = true)
                            Log.i(TAG, "session $sid duplicate")
                        }
                        resultCode == 2 -> {
                            setState(appCtx, sid, "rejected", resultData)
                            bumpStreak(appCtx, reset = true)
                            Log.w(TAG, "session $sid rejected: $resultData")
                        }
                        else -> {
                            setState(appCtx, sid, "unknown", "no_receiver")
                            bumpStreak(appCtx, reset = false)
                            Log.w(TAG, "session $sid 无回执（缺接收方/无权限）→ unknown")
                        }
                    }
                }
            }
        handler.postDelayed(timeout, ACK_TIMEOUT_MS)
        try {
            appCtx.sendOrderedBroadcast(intent, null, receiver, handler, android.app.Activity.RESULT_CANCELED, null, null)
        } catch (e: Exception) {
            settled = true
            handler.removeCallbacks(timeout)
            Log.w(TAG, "session $sid 发送异常: ${e.message}")
            setState(appCtx, sid, "unknown", "exception")
            bumpStreak(appCtx, reset = false)
        }
    }

    // ---------------------------------------------------------------- 工具

    private fun newSessionId(now: Long): String {
        val fmt = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
        val rand =
            UUID
                .randomUUID()
                .toString()
                .replace("-", "")
                .take(6)
        return "s-${fmt.format(Date(now))}-$rand"
    }

    /**
     * 当日 dayKey（#81 统一学习日口径）：取 04:00 学习日起始日期，与内核 dayCutoff 同源。
     * 替代旧的自然日 `yyyy-MM-dd`；上报 `day_key`、当日账本键、目标快照 / plan 台账都用它。
     */
    private fun dayString(now: Long): String = VikiDay.learningDayKey(now)

    /** 从 payload 里取出 `day_key`；老格式（没有该字段）返回 null，由调用方按老逻辑处理 */
    private fun payloadDayKey(payload: String): String? =
        runCatching { JSONObject(payload).optString("day_key", "").takeIf { it.isNotEmpty() } }.getOrNull()

    /** yyyy-MM-dd 字符串才参与日期比较（`yyyy-MM-dd` 定长，字典序即时间序） */
    private fun isDayString(s: String): Boolean = Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(s)

    private fun iso8601(ts: Long): String {
        val fmt =
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
        return fmt.format(Date(ts))
    }
}
