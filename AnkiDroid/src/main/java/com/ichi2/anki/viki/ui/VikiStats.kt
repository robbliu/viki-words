// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：首页 / 报告的数据聚合（全部本地集合 + 本地上报状态，不联网）
package com.ichi2.anki.viki.ui

import android.content.Context
import androidx.preference.PreferenceManager
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.libanki.CardType
import com.ichi2.anki.report.WordReport
import com.ichi2.anki.viki.VikiDay
import com.ichi2.anki.viki.VikiMastery
import com.ichi2.anki.viki.VikiPlan
import com.ichi2.anki.viki.VikiPron
import com.ichi2.anki.viki.VikiStudy
import timber.log.Timber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val DAY_MS = 86_400_000L
private const val DAY_SEC = 86_400L

/**
 * 首页与报告页共用的一份快照。
 *
 * 口径（与 SPEC §9 上报口径一致）：
 * - 时长取 [WordReport.todayUsedSec]，即真实累计的学习时长（2026-12-01 起不再有每日目标、不再封顶）；
 * - 周柱今天及已上报过的日子取 [WordReport.usedSecOn] 的真实累计，更早的日子回落到 revlog 估算；
 * - 正确率 = ease > 1 的作答 / 总作答；
 * - 新词 / 复习 = 指定学习日按词账（dayword_）已结算数，与首页、上报同源；只有词账上线前的旧日子才回退 revlog.type。
 * - 新词的「认出 / 会写」直接读掌握档（VikiMastery），集合同样取词账新词侧，跟词卡角标、选题型同一口径。
 */
/** 首页/记录页共用一份快照；首答正确率与当日作答正确率是两个口径。 */
data class VikiStats(
    val todaySeconds: Long,
    val dueNew: Int,
    val dueLrn: Int,
    val dueRev: Int,
    /** 历史逾期复习数（due < 今天），首页「逾期 N」胶囊用；不进达标分母 */
    val dueOverdue: Int = 0,
    val todayAnswered: Int,
    val todayCorrect: Int,
    val todayNew: Int,
    val todayRev: Int,
    /** 7 根柱子，index 0 = 6 天前 … 6 = 今天，单位分钟 */
    val weekMinutes: IntArray,
    /** 今天这一天的星期（Calendar.DAY_OF_WEEK，周日 = 1）；柱子的星期字按它推 */
    val todayDow: Int = 1,
    val streakDays: Int,
    val studyDays: Int,
    /** 掌握词量：卡片间隔 ≥ 21 天（进入长时记忆）的张数 */
    val masteredCards: Int = 0,
    /** 累计作答次数（全表 revlog，排除手动改到期） */
    val totalAnswered: Int = 0,
    /** 单日答题峰值 */
    val peakDayAnswered: Int = 0,
    /** 累计答对数（ease > 1，排除手动改到期）——「准确」徽章用 */
    val totalCorrect: Int = 0,
    /**
     * 最快一组里「平均每题」用了多少秒（窗口长度 = 当前设置的一组几个词），
     * 0 = 还没凑够一组——「速度」徽章用。存每题秒而不是整组秒，组大小改了也不会失真。
     */
    val fastestGroupSec: Int = 0,
    /** 累计计分学习分钟（daysec_ 汇总） */
    val totalMinutes: Int = 0,
    /** 今天答对攒的星数（纯本地计数，见 VikiStars） */
    val todayStars: Int = 0,
    /** 今天的新词里升到「认得出」及以上的个数（掌握档口径，只展示、不设目标） */
    val todayNewKnown: Int = 0,
    /** 今天的新词里升到「会写」的个数（掌握档口径） */
    val todayNewWritten: Int = 0,
    /** 今日学习会话首答统计（首页「首答正确率」，不含小测/跟读，回炉重答不重复计）。 */
    val todayFirstAnswered: Int = 0,
    val todayFirstCorrect: Int = 0,
    /** 今日跟读汇总（首页发音练习行；只统计 DONE） */
    val todayPronDone: Int = 0,
    val todayPronAvg: Int? = null,
    /** 跟读徽章累计统计 */
    val pronDoneTotal: Int = 0,
    val pronPerfectTotal: Int = 0,
    val pronSentenceGreatTotal: Int = 0,
    val pronStreakDays: Int = 0,
    /** 是否已有在学且已导入的计划词书；空日用来区分「还没选词书」和「计划册已学完」 */
    val hasPlanBooks: Boolean = false,
) {
    val accuracy: Float
        get() = if (todayAnswered <= 0) 0f else todayCorrect.toFloat() / todayAnswered

    /** 今日首答正确率；今天还没有首答时为 null（首页显示「—」）。 */
    val firstAccuracy: Float?
        get() = if (todayFirstAnswered <= 0) null else todayFirstCorrect.toFloat() / todayFirstAnswered

    val weekMax: Int get() = weekMinutes.maxOrNull()?.coerceAtLeast(1) ?: 1
}

/**
 * 报告页「某一天」的快照（2026-12-03 新增）：报告不再只有今天，左右箭头最多翻到 13 天前。
 * 口径与首页一致：时长优先取会话落盘的 daysec_，没记录才用 revlog.time 估；
 * 正确率 = ease > 1 的作答 / 总作答；type = 4 的手动改到期不算作答。
 */
data class VikiDayStats(
    val seconds: Long,
    val answered: Int,
    val correct: Int,
    val newWords: Int,
    val revWords: Int,
) {
    val accuracy: Float get() = if (answered <= 0) 0f else correct.toFloat() / answered
}

suspend fun loadVikiDayStats(
    ctx: Context,
    daysAgo: Int,
): VikiDayStats? =
    runCatching {
        val ago = daysAgo.coerceIn(0, 13)
        CollectionManager.withCol {
            val endMs = sched.dayCutoff * 1000L - ago * DAY_MS
            val startMs = endMs - DAY_MS
            val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(startMs))
            var answered = 0
            var correct = 0
            var revlogNew = 0
            var revlogRev = 0
            var revlogMs = 0L
            db
                .query("select type, ease, time from revlog where id > ? and id <= ? and type <> 4", startMs, endMs)
                .use { cur ->
                    while (cur.moveToNext()) {
                        answered++
                        if (cur.getInt(1) > 1) correct++
                        if (cur.getInt(0) == CardType.New.code) revlogNew++ else revlogRev++
                        revlogMs += cur.getInt(2)
                    }
                }
            // 新学/复习与首页、上报同一本按词账（dayword_）：revlog.type 在 Viki 的 learning/relearn
            // 卡上也会落 0（v3 复习卡全是 q=3/type=1），按它分会把复习词全算成新学。
            // 今天永远以词账为准（还没结算就是 0，和首页一致）；往前翻到词账上线前的旧日子才回退 revlog。
            var newWords = 0
            var revWords = 0
            if (ago == 0 || WordReport.hasDayLedger(ctx, dateKey)) {
                val settled = WordReport.settledOn(ctx, dateKey)
                newWords = settled.first
                revWords = settled.second
            } else {
                newWords = revlogNew
                revWords = revlogRev
            }
            val daySec = WordReport.usedSecOn(ctx, dateKey)
            // 那天没落 daysec_ 记录（旧版本或没结算）但有作答 → 用 revlog.time 兜底，免得「答了题却 0 分钟」
            val sec =
                when {
                    ago == 0 -> WordReport.todayUsedSec(ctx).takeIf { it > 0 } ?: (revlogMs / 1000)
                    else -> daySec.takeIf { it > 0 } ?: (revlogMs / 1000)
                }
            VikiDayStats(sec, answered, correct, newWords, revWords)
        }
    }.onFailure { Timber.w(it, "Viki: 单日统计读取失败 daysAgo=$daysAgo") }.getOrNull()

/**
 * 在 IO 侧读集合。集合没打开时 [CollectionManager.withCol] 会负责打开；任何异常都返回 null，
 * 让界面显示占位而不是崩。
 */
suspend fun loadVikiStats(ctx: Context): VikiStats? =
    runCatching {
        val usedSec = WordReport.todayUsedSec(ctx)
        val firstAns = WordReport.firstAnswerStatsOn(ctx, VikiDay.learningDayKey())
        val pronBadge = VikiPron.badgeStats(ctx)
        val pronToday = VikiPron.dayStats(ctx)
        CollectionManager.withCol {
            val counts = sched.counts()
            // 注意：Scheduler.dayCutoff 是「明天 4 点」的边界，不是今天开始。
            // 拿它直接当「今天 0 点」用会把今天已有的作答全部挡在外面（今日作答/正确率恒为 0），
            // 所以要减一天的秒数。
            val todayStartMs = (sched.dayCutoff - DAY_SEC) * 1000L
            // 今天这一天的星期几（Calendar.DAY_OF_WEEK，周日 = 1）。柱子的星期字必须按它算，
            // 写死「一…日」会把今天永远标成周日。注意 dayCutoff 是「明天 4 点」，
            // 直接拿它取星期会多算一天（周六被标成周日），必须用 todayStartMs。
            val todayDow =
                java.util.Calendar
                    .getInstance()
                    .apply { timeInMillis = todayStartMs }
                    .get(java.util.Calendar.DAY_OF_WEEK)

            var answered = 0
            var correct = 0
            // 新词/复习完成数都按词级账本取（与首页/上报同源，见 SPEC §9.3），不数 revlog 行
            val settled = WordReport.settledToday(ctx)
            val newToday = settled.first
            val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val todayKey = dayFormat.format(Date(todayStartMs))

            db
                // type = 4 是「手动改到期」的流水（ease 恒为 0），不是一次作答：
                // 错题逻辑把卡改到今天到期时会补写一条，算进分母会把正确率腰斩。
                .query("select ease from revlog where id > ? and type <> 4", todayStartMs)
                .use { cur ->
                    while (cur.moveToNext()) {
                        answered++
                        if (cur.getInt(0) > 1) correct++
                    }
                }
            // 复习进度与目标同一本账（按词、同一天只算一次），读词账复习侧（SPEC §9.3 口径 3），
            // 不再数 revlog 行、也不用 gdone 不分身份的第二本账：
            // 行数会把补答、回炉重考、同日重来重复计进去；gdone 会把先新后复的词又算成复习。
            val revToday = settled.second

            // 今天的新词里「认出 / 会写」各几个：集合必须来自今天的按词账（n=1），
            // 不能拿 revlog.type=0 的卡来凑——Viki 的 learning/relearn 卡也会落 type=0。
            val newWordsToday = WordReport.settledNewWordsOn(ctx, todayKey)
            val newLevels = VikiMastery.levels(ctx, newWordsToday)
            val newKnown = newWordsToday.count { (newLevels[it.lowercase()] ?: 0) >= VikiMastery.KNOWN }
            val newWritten = newWordsToday.count { (newLevels[it.lowercase()] ?: 0) >= VikiMastery.WRITTEN }

            // 最近 7 天（含今天）：一根柱子一天，按 dayCutoff 的日界切
            val bars = IntArray(7)
            db
                .query("select id, time from revlog where id > ?", todayStartMs - 6 * DAY_MS)
                .use { cur ->
                    while (cur.moveToNext()) {
                        val idx = ((todayStartMs - cur.getLong(0)) / DAY_MS).toInt()
                        if (idx in 0..6) bars[6 - idx] += cur.getInt(1) / 60_000 // time 列单位是毫秒，除以 60000 得分钟
                    }
                }

            // 真实时长优先：会话结束时 WordReport 会按日落一份「当天计分秒数」（含 2 分钟空闲封顶），
            // 有记录就直接用它，没有（比如装了新版之前的日子）才回落到上面按 revlog.time 估的分钟数。
            run {
                val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                for (idx in 0..6) {
                    val day = fmt.format(Date(todayStartMs - idx * DAY_MS))
                    val sec = WordReport.usedSecOn(ctx, day)
                    if (sec > 0) bars[6 - idx] = (sec / 60).toInt()
                }
            }

            // 累计学习天数：只往回看 400 天，够用且不扫全表
            var totalDays = 0
            db
                .query("select id from revlog where id > ? order by id desc", todayStartMs - 400 * DAY_MS)
                .use { cur ->
                    var lastIdx = -1
                    while (cur.moveToNext()) {
                        val idx = ((todayStartMs - cur.getLong(0)) / DAY_MS).toInt()
                        if (idx == lastIdx) continue
                        lastIdx = idx
                        totalDays++
                    }
                }

            // 每日学习目标（2026-12-04）：到期复习（封顶到 R）+ 新词 N，过完即达标
            // 新词目标按计划册当日库存收窄：库存空则目标 0，与首页目标卡同一本账（#56）。
            val planNew = VikiPlan.countPlanNew(this, ctx)
            val goalNew = minOf(vikiGoalNew(ctx), planNew.coerceAtLeast(0))
            val goalRevCap = vikiReviewCap(ctx)
            // 计划册内到期复习数（与取词同范围、同就绪口径，#110 甲），达标分母与首页复习格同一本账
            val dueReviewAll =
                VikiPlan.countDueReview(this, ctx)
            // 其中历史逾期（due < 今天）：仅做胶囊提示，不拆达标算账（#49）
            val dueOverdue = VikiPlan.countOverdue(this, ctx, sched.today)
            val revAll = dueReviewAll + revToday
            val revTarget = if (goalRevCap <= 0) revAll else minOf(goalRevCap, revAll)
            val goalTotal = goalNew + revTarget
            val goalDone = minOf(newToday, goalNew) + minOf(revToday, revTarget)
            val goalMet = goalTotal > 0 && goalDone >= goalTotal
            markGoalMet(ctx, todayKey, goalMet)
            // 连续达标天数：今天还没达标就从昨天往前数，不显示刺眼的 0
            val streak =
                goalStreakDays(ctx, todayKey, goalMet) { ago ->
                    dayFormat.format(Date(todayStartMs - ago * DAY_MS))
                }

            // 筛牌组按每日上限重新收卡，counts().new 永远能收满（还有 1429 张新卡没碰），
            // 所以「今天还能学几个新词」按 daily.new 减掉今天已答的新卡数再封顶。
            // 目标口径统一：首页「只看新词」的可用量也按每日学习目标 N 算，避免「目标 7 个、这格写 20 个」
            val newQuota = minOf(VikiPlan.newPerDay(ctx), vikiGoalNew(ctx))
            val newLeft = (newQuota - newToday).coerceAtLeast(0).coerceAtMost(counts.new)

            // 首页「只看新词」走计划册实际库存（type=0 直接数），不经过 sched.counts()。

            android.util.Log.i(
                "VikiStats",
                "counts new=${counts.new} lrn=${counts.lrn} rev=${counts.rev} newLeft=$newLeft " +
                    "planNew=$planNew dueReviewAll=$dueReviewAll dueOverdue=$dueOverdue " +
                    "answered=$answered correct=$correct todayStart=$todayStartMs cutoff=${sched.dayCutoff}",
            )

            // 徽章口径的累计量：掌握词量按单词去重（同一词多册多卡只算 1 个），保留大小写
            val masteredHeads = HashSet<String>()
            db
                .query(
                    "select n.flds from cards c join notes n on n.id = c.nid " +
                        "where c.ivl >= 21 and c.queue <> -1",
                ).use { cur ->
                    while (cur.moveToNext()) {
                        val head = (cur.getString(0) ?: "").substringBefore('\u001f').trim()
                        if (head.isNotEmpty()) masteredHeads.add(head)
                    }
                }
            val mastered = masteredHeads.size
            var totalAnswered = 0
            var totalCorrect = 0
            var fastestGroupSec = 0
            var peakDay = 0
            run {
                val perDay = HashMap<Int, Int>()
                // 速度徽章：窗口取「当前一组几个词」那么多次连续作答（组大小是设置项，3~30），
                // 算这一组里平均每题的用时，再取最快的那一组（time 列单位毫秒）
                val speedWindow = VikiStudy.batchSize(ctx).coerceAtLeast(1)
                val window = ArrayDeque<Int>()
                var winMs = 0L
                var bestAvgMs = 0L
                db.query("select id, ease, time from revlog where type <> 4 order by id").use { cur ->
                    while (cur.moveToNext()) {
                        totalAnswered++
                        if (cur.getInt(1) > 1) totalCorrect++
                        val dayIdx = ((sched.dayCutoff * 1000L - cur.getLong(0)) / DAY_MS).toInt()
                        perDay[dayIdx] = (perDay[dayIdx] ?: 0) + 1
                        val ms = cur.getLong(2)
                        window.addLast(ms.toInt())
                        winMs += ms
                        if (window.size > speedWindow) winMs -= window.removeFirst()
                        if (window.size == speedWindow && winMs > 0) {
                            val avgMs = winMs / speedWindow
                            if (bestAvgMs == 0L || avgMs < bestAvgMs) bestAvgMs = avgMs
                        }
                    }
                }
                peakDay = perDay.values.maxOrNull() ?: 0
                // 平均每题秒数；不足 1 秒按 1 秒记（0 是「还没数据」的哨兵，不能拿来当成绩）
                fastestGroupSec = if (bestAvgMs <= 0L) 0 else (bestAvgMs / 1000L).toInt().coerceAtLeast(1)
            }
            var totalSec = 0L
            var hasToday = false
            run {
                val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                val todayKey = "daysec_" + fmt.format(Date(todayStartMs))
                PreferenceManager.getDefaultSharedPreferences(ctx).all.forEach { (k, v) ->
                    if (k.startsWith("daysec_")) {
                        val sec = (v as? Long) ?: (v as? String)?.toLongOrNull() ?: 0L
                        totalSec += sec
                        if (k == todayKey) hasToday = true
                    }
                }
                // 今天还没结算会话时 daysec_ 里没有今天，补上当前计分秒，避免总时长倒扣
                if (!hasToday) totalSec += usedSec
            }

            val planCodes = VikiPlan.books(ctx)
            val hasPlanBooks =
                planCodes.isNotEmpty() &&
                    with(VikiPlan) { deckNamesForPlan(ctx, planCodes).isNotEmpty() }

            VikiStats(
                todaySeconds = usedSec,
                dueNew = planNew,
                dueLrn = 0,
                dueRev = dueReviewAll,
                dueOverdue = dueOverdue,
                todayAnswered = answered,
                todayCorrect = correct,
                todayNew = newToday,
                todayRev = revToday,
                weekMinutes = bars,
                todayDow = todayDow,
                streakDays = streak,
                studyDays = totalDays,
                masteredCards = mastered,
                totalAnswered = totalAnswered,
                peakDayAnswered = peakDay,
                totalCorrect = totalCorrect,
                fastestGroupSec = fastestGroupSec,
                totalMinutes = (totalSec / 60).toInt(),
                todayStars = VikiStars.today(ctx),
                todayNewKnown = newKnown,
                todayNewWritten = newWritten,
                todayFirstAnswered = firstAns.first,
                todayFirstCorrect = firstAns.second,
                todayPronDone = pronToday.done,
                todayPronAvg = pronToday.avgScore,
                pronDoneTotal = pronBadge.doneTasks,
                pronPerfectTotal = pronBadge.perfectTasks,
                pronSentenceGreatTotal = pronBadge.sentenceGreatTasks,
                pronStreakDays = pronBadge.streakDays,
                hasPlanBooks = hasPlanBooks,
            )
        }
    }.onFailure { Timber.w(it, "Viki: 首页统计读取失败") }.getOrNull()
