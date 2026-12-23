// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：跟读（单词 / 例句）的数据层——评分口径、例句抽选、落库与 14 学习日 JSONL 详情日志。
package com.ichi2.anki.viki

import android.content.Context
import com.ichi2.anki.CollectionManager.withCol
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.min
import kotlin.random.Random

enum class PronKind { WORD, SENTENCE }

/** 跟读入口：新词学词跟读 / 复习例句跟读 / 跟读小测。 */
enum class PronSource { NEW_WORD, REVIEW_SENTENCE, QUIZ }

enum class PronStatus { DONE, SKIPPED, NO_SPEECH }

enum class PronLevel(
    val label: String,
    val zh: String,
) {
    PERFECT("Perfect", "完美"),
    GREAT("Great", "很棒"),
    GOOD("Good", "还不错"),
    KEEP_GOING("Keep going", "继续加油"),
    TRY_AGAIN("Try again", "再试一次"),
    ;

    /** 结果页评分条胶囊文案（方案 3：英文等级 + 中文短评） */
    val capsule: String get() = "$label · $zh"
}

data class PronPhone(
    val ipa: String,
    val prob: Double,
)

data class PronWordScore(
    val word: String,
    val score: Int,
    val rawProb: Double,
    val phones: List<PronPhone>,
)

/** 引擎原始评分（原生侧据此做漏词封顶与定档）。 */
data class PronScorePayload(
    val text: String,
    val words: List<PronWordScore>,
    val rawScore: Int,
    val audioMs: Int,
    val durationMs: Int,
    val inferMs: Int,
    val endReason: String,
    val vadNoiseFloor: Double,
    val vadThreshold: Double,
)

/** 一次跟读任务的结果（同一题「再读一遍」会追加一条，但界面计数只取该题最新）。 */
data class PronAttempt(
    val attemptId: String,
    val ts: Long,
    val dayKey: String,
    val word: String,
    val kind: PronKind,
    /** [PronSource] 名称；旧版本记录为空串，上报时归入「其他/未知」不计入三类 */
    val source: String = "",
    val sentence: String,
    val sentenceHash: String,
    val status: PronStatus,
    val score: Int? = null,
    val level: PronLevel? = null,
    val wordScores: List<PronWordScore> = emptyList(),
    val capApplied: Boolean = false,
    val durationMs: Int = 0,
    val audioMs: Int = 0,
    val endReason: String = "",
    val retryIndex: Int = 1,
    val inferMs: Int = 0,
    val vadNoiseFloor: Double = 0.0,
    val vadThreshold: Double = 0.0,
) {
    val taskKey: String get() = "${word.lowercase(Locale.US)}|${kind.name}|$sentenceHash"
}

data class PronDayStats(
    val dayKey: String,
    val total: Int = 0,
    val done: Int = 0,
    val skipped: Int = 0,
    val avgScore: Int? = null,
    val perfect: Int = 0,
    val great: Int = 0,
    val good: Int = 0,
    val keepGoing: Int = 0,
    val tryAgain: Int = 0,
    /** 每个跟读任务的最新结果（用于词表第二行徽章） */
    val latest: List<PronAttempt> = emptyList(),
) {
    val isEmpty: Boolean get() = total == 0

    fun count(level: PronLevel): Int =
        when (level) {
            PronLevel.PERFECT -> perfect
            PronLevel.GREAT -> great
            PronLevel.GOOD -> good
            PronLevel.KEEP_GOING -> keepGoing
            PronLevel.TRY_AGAIN -> tryAgain
        }

    companion object {
        fun fromAttempts(
            dayKey: String,
            attempts: List<PronAttempt>,
        ): PronDayStats {
            val byTask = LinkedHashMap<String, PronAttempt>()
            attempts.forEach { byTask[it.taskKey] = it }
            val latest = byTask.values.toList()
            val done = latest.filter { it.status == PronStatus.DONE && it.score != null }
            val skipped = latest.count { it.status == PronStatus.SKIPPED }
            val avg = if (done.isEmpty()) null else Math.round(done.sumOf { it.score ?: 0 }.toDouble() / done.size).toInt()
            return PronDayStats(
                dayKey = dayKey,
                total = latest.size,
                done = done.size,
                skipped = skipped,
                avgScore = avg,
                perfect = done.count { it.level == PronLevel.PERFECT },
                great = done.count { it.level == PronLevel.GREAT },
                good = done.count { it.level == PronLevel.GOOD },
                keepGoing = done.count { it.level == PronLevel.KEEP_GOING },
                tryAgain = done.count { it.level == PronLevel.TRY_AGAIN },
                latest = latest,
            )
        }
    }
}

/** 跟读徽章用的累计统计：只统计 DONE，按「学习日 + 题目 taskKey」去重。 */
data class PronBadgeStats(
    val doneTasks: Int = 0,
    val perfectTasks: Int = 0,
    val sentenceGreatTasks: Int = 0,
    val streakDays: Int = 0,
)

object VikiPron {
    val THRESHOLDS = listOf(95, 85, 75, 65)

    /** 每题跟读次数上限只用于保护 UI 的 retryIndex，不限制用户点再读。 */
    fun levelOf(score: Int): PronLevel =
        when {
            score >= 95 -> PronLevel.PERFECT
            score >= 85 -> PronLevel.GREAT
            score >= 75 -> PronLevel.GOOD
            score >= 65 -> PronLevel.KEEP_GOING
            else -> PronLevel.TRY_AGAIN
        }

    /**
     * 句分 = 各词分算术平均；句中只要有整词漏读 / 未识别（0 分），整句封顶到 Good（79）。
     * 单词跟读同样口径（漏读记 0）。
     */
    fun finalizeScore(
        payload: PronScorePayload,
        kind: PronKind,
    ): Triple<Int, PronLevel, Boolean> {
        val omitted = payload.words.any { it.score <= 0 }
        val cap = kind == PronKind.SENTENCE && omitted
        val score = if (cap) min(payload.rawScore, 79) else payload.rawScore.coerceIn(0, 100)
        return Triple(score, levelOf(score), cap)
    }

    fun normalizeText(text: String): String = text.replace(Regex("\\s+"), " ").trim().lowercase(Locale.US)

    fun hashOf(sentence: String): String {
        val norm = normalizeText(sentence)
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest(norm.toByteArray(Charsets.UTF_8))
        return bytes.take(6).joinToString("") { "%02x".format(it) }
    }

    /**
     * 例句抽选：
     * 1) 未读过的按原顺序优先；
     * 2) 全读过 → 以最近一次分数 s 计算权重 w = 1 + 4*(100-s)/100 加权随机；
     * 3) 多于一句时排除上一次刚读的句子。
     */
    fun pickSentence(
        examples: List<String>,
        latestScores: Map<String, Int>,
        lastHash: String?,
        rng: Random = Random.Default,
    ): String? {
        val list = examples.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (list.isEmpty()) return null
        if (list.size == 1) return list[0]
        val unread = list.filter { hashOf(it) !in latestScores }
        if (unread.isNotEmpty()) return unread.first()
        val candidates = list.filter { hashOf(it) != lastHash }.ifEmpty { list }
        val weights =
            candidates.map { s ->
                val score = latestScores[hashOf(s)] ?: 100
                1.0 + 4.0 * (100 - score.coerceIn(0, 100)) / 100.0
            }
        val total = weights.sum()
        var r = rng.nextDouble() * total
        for (i in candidates.indices) {
            r -= weights[i]
            if (r <= 0.0) return candidates[i]
        }
        return candidates.last()
    }

    // ---------------- 存储：viki_pron_attempt 表 ----------------

    private const val TABLE = "viki_pron_attempt"

    private const val CREATE_SQL =
        "create table if not exists $TABLE (" +
            "attempt_id text primary key, ts integer not null, day_key text not null, " +
            "word text not null, kind text not null, source text not null default '', " +
            "sentence text not null, sentence_hash text not null, " +
            "status text not null, score integer, level text, word_scores text not null default '', " +
            "cap_applied integer not null default 0, duration_ms integer not null default 0, " +
            "audio_ms integer not null default 0, end_reason text not null default '', " +
            "retry_index integer not null default 1, infer_ms integer not null default 0, " +
            "vad_noise real not null default 0, vad_threshold real not null default 0, " +
            "thresholds text not null default '[90,80,70,60]')"

    private suspend fun ensureTable() {
        withCol {
            db.execute(CREATE_SQL)
            // 旧库补列：source（ALTER TABLE ADD COLUMN 幂等检查）
            var hasSource = false
            db.query("pragma table_info($TABLE)").use { cur ->
                while (cur.moveToNext()) {
                    if (cur.getString(1) == "source") {
                        hasSource = true
                        break
                    }
                }
            }
            if (!hasSource) {
                db.execute("alter table $TABLE add column source text not null default ''")
            }
        }
    }

    suspend fun nextRetryIndex(
        word: String,
        kind: PronKind,
        sentenceHash: String,
    ): Int =
        runCatching {
            withCol {
                db
                    .query(
                        "select count(*) from $TABLE where lower(word)=? and kind=? and sentence_hash=?",
                        word.lowercase(Locale.US),
                        kind.name,
                        sentenceHash,
                    ).use { cur -> if (cur.moveToFirst()) cur.getInt(0) + 1 else 1 }
            }
        }.getOrDefault(1)

    /** 写入一条跟读结果（含 SKIPPED / NO_SPEECH），并写一条 JSONL 详情日志、顺手清理 14 学习日之前日志。 */
    suspend fun record(
        ctx: Context,
        attempt: PronAttempt,
    ) {
        ensureTable()
        withCol {
            db.execute(
                "insert or replace into $TABLE (" +
                    "attempt_id, ts, day_key, word, kind, source, sentence, sentence_hash, status, score, level, " +
                    "word_scores, cap_applied, duration_ms, audio_ms, end_reason, retry_index, infer_ms, " +
                    "vad_noise, vad_threshold, thresholds" +
                    ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                attempt.attemptId,
                attempt.ts,
                attempt.dayKey,
                attempt.word,
                attempt.kind.name,
                attempt.source,
                attempt.sentence,
                attempt.sentenceHash,
                attempt.status.name,
                attempt.score,
                attempt.level?.name,
                wordScoresJson(attempt.wordScores),
                if (attempt.capApplied) 1 else 0,
                attempt.durationMs,
                attempt.audioMs,
                attempt.endReason,
                attempt.retryIndex,
                attempt.inferMs,
                attempt.vadNoiseFloor,
                attempt.vadThreshold,
                THRESHOLDS.joinToString(",", "[", "]"),
            )
        }
        writeLog(ctx, attempt)
    }

    private fun wordScoresJson(words: List<PronWordScore>): String {
        val arr = JSONArray()
        words.forEach { w ->
            val o = JSONObject()
            o.put("word", w.word)
            o.put("score", w.score)
            o.put("rawProb", w.rawProb)
            val ps = JSONArray()
            w.phones.forEach { p ->
                ps.put(JSONObject().put("p", p.ipa).put("prob", p.prob.coerceIn(0.0, 1.0)))
            }
            o.put("phones", ps)
            arr.put(o)
        }
        return arr.toString()
    }

    private fun parseWordScores(raw: String): List<PronWordScore> =
        runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val ps =
                    o.optJSONArray("phones")?.let { pa ->
                        (0 until pa.length()).map { j ->
                            val po = pa.getJSONObject(j)
                            PronPhone(po.optString("p"), po.optDouble("prob", 0.0))
                        }
                    } ?: emptyList()
                PronWordScore(
                    word = o.optString("word"),
                    score = o.optInt("score", 0),
                    rawProb = o.optDouble("rawProb", 0.0),
                    phones = ps,
                )
            }
        }.getOrDefault(emptyList())

    /** 某天所有任务的最新结果 + 汇总（供学习记录页 / 结算页按需查）。 */
    suspend fun dayStats(
        ctx: Context,
        dayKey: String = VikiDay.learningDayKey(),
    ): PronDayStats {
        val rows =
            runCatching {
                ensureTable()
                withCol {
                    val out = ArrayList<PronAttempt>()
                    db
                        .query(
                            "select attempt_id, ts, day_key, word, kind, sentence, sentence_hash, status, score, level, " +
                                "word_scores, cap_applied, duration_ms, audio_ms, end_reason, retry_index, infer_ms, " +
                                "vad_noise, vad_threshold, source from $TABLE where day_key=? order by ts asc",
                            dayKey,
                        ).use { cur ->
                            while (cur.moveToNext()) {
                                out.add(
                                    PronAttempt(
                                        attemptId = cur.getString(0).orEmpty(),
                                        ts = cur.getLong(1),
                                        dayKey = cur.getString(2).orEmpty(),
                                        word = cur.getString(3).orEmpty(),
                                        kind = runCatching { PronKind.valueOf(cur.getString(4).orEmpty()) }.getOrDefault(PronKind.WORD),
                                        sentence = cur.getString(5).orEmpty(),
                                        sentenceHash = cur.getString(6).orEmpty(),
                                        status =
                                            runCatching {
                                                PronStatus.valueOf(
                                                    cur.getString(7).orEmpty(),
                                                )
                                            }.getOrDefault(PronStatus.SKIPPED),
                                        score = if (cur.isNull(8)) null else cur.getInt(8),
                                        level =
                                            cur
                                                .getString(
                                                    9,
                                                )?.takeIf { it.isNotBlank() }
                                                ?.let { runCatching { PronLevel.valueOf(it) }.getOrNull() },
                                        wordScores = parseWordScores(cur.getString(10) ?: ""),
                                        capApplied = cur.getInt(11) != 0,
                                        durationMs = cur.getInt(12),
                                        audioMs = cur.getInt(13),
                                        endReason = cur.getString(14) ?: "",
                                        retryIndex = cur.getInt(15),
                                        inferMs = cur.getInt(16),
                                        vadNoiseFloor = cur.getDouble(17),
                                        vadThreshold = cur.getDouble(18),
                                        source = cur.getString(19).orEmpty(),
                                    ),
                                )
                            }
                        }
                    out
                }
            }.getOrDefault(emptyList())
        return PronDayStats.fromAttempts(dayKey, rows)
    }

    /** 累计跟读徽章统计：按学习日 + 题目去重；同一题「再读一遍」不重复计数；跳过/无声音不算。 */
    suspend fun badgeStats(ctx: Context): PronBadgeStats {
        val keyExpr = "day_key || '|' || lower(word) || '|' || kind || '|' || sentence_hash"
        return runCatching {
            ensureTable()
            withCol {
                var doneTasks = 0
                var perfectTasks = 0
                var sentenceGreat = 0
                db
                    .query(
                        "select count(distinct $keyExpr), " +
                            "count(distinct case when level='PERFECT' then $keyExpr end), " +
                            "count(distinct case when kind='SENTENCE' and score >= 85 then $keyExpr end) " +
                            "from $TABLE where status='DONE' and score is not null",
                    ).use { cur ->
                        if (cur.moveToFirst()) {
                            doneTasks = cur.getInt(0)
                            perfectTasks = cur.getInt(1)
                            sentenceGreat = cur.getInt(2)
                        }
                    }
                val days = HashSet<String>()
                db
                    .query("select distinct day_key from $TABLE where status='DONE' and score is not null")
                    .use { cur ->
                        while (cur.moveToNext()) days.add(cur.getString(0).orEmpty())
                    }
                var streak = 0
                // 今天还没读时，保留到昨天为止的连续天数（今晚读完仍能接上）
                var offset =
                    when {
                        days.contains(VikiDay.dayKeyAgo(0)) -> 0
                        days.contains(VikiDay.dayKeyAgo(1)) -> 1
                        else -> -1
                    }
                while (offset >= 0 && offset < 400 && days.contains(VikiDay.dayKeyAgo(offset))) {
                    streak++
                    offset++
                }
                PronBadgeStats(doneTasks, perfectTasks, sentenceGreat, streak)
            }
        }.getOrDefault(PronBadgeStats())
    }

    /** 从当天 JSONL 详情日志同步聚合（供 WordReport 上报守护端；不访问 Anki 集合库）。 */
    fun dayStatsFromLog(
        ctx: Context,
        dayKey: String,
    ): PronDayStats {
        val f = logFile(ctx, dayKey)
        if (!f.exists()) return PronDayStats(dayKey)
        val attempts =
            runCatching {
                f.readLines(Charsets.UTF_8).mapNotNull { line ->
                    runCatching {
                        val o = JSONObject(line)
                        val levelLabel = o.optString("level")
                        PronAttempt(
                            attemptId = o.optString("attemptId"),
                            ts = o.optLong("ts"),
                            dayKey = o.optString("dayKey", dayKey),
                            word = o.optString("word"),
                            kind = PronKind.valueOf(o.optString("kind", "WORD")),
                            source = o.optString("source", ""),
                            sentence = o.optString("sentence"),
                            sentenceHash = o.optString("sentenceHash"),
                            status = PronStatus.valueOf(o.optString("status", "SKIPPED")),
                            score = if (o.isNull("score")) null else o.optInt("score"),
                            level = PronLevel.entries.firstOrNull { it.label == levelLabel },
                        )
                    }.getOrNull()
                }
            }.getOrDefault(emptyList())
        return PronDayStats.fromAttempts(dayKey, attempts)
    }

    /** 某词各例句的最近一次 DONE 分数，以及最后一次读到的 hash。 */
    suspend fun sentenceHistory(
        ctx: Context,
        word: String,
    ): Pair<Map<String, Int>, String?> =
        runCatching {
            ensureTable()
            withCol {
                val scores = HashMap<String, Int>()
                var lastHash: String? = null
                db
                    .query(
                        "select sentence_hash, score from $TABLE where lower(word)=? and kind='SENTENCE' " +
                            "and status='DONE' and score is not null order by ts asc",
                        word.lowercase(Locale.US),
                    ).use { cur ->
                        while (cur.moveToNext()) {
                            val h = cur.getString(0).orEmpty()
                            scores[h] = cur.getInt(1)
                            lastHash = h
                        }
                    }
                scores to lastHash
            }
        }.getOrDefault(emptyMap<String, Int>() to null)

    /** 清空学习进度时一起清跟读记录与详情日志。 */
    suspend fun clearAll(ctx: Context) {
        runCatching {
            ensureTable()
            withCol { db.execute("delete from $TABLE") }
        }
        val dir = logDir(ctx)
        runCatching { dir.listFiles()?.forEach { it.delete() } }
    }

    // ---------------- JSONL 详情日志（最长 14 个学习日） ----------------

    private const val LOG_KEEP_DAYS = 14

    private fun logDir(ctx: Context): File = File(ctx.filesDir, "pron-logs").apply { mkdirs() }

    private fun logFile(
        ctx: Context,
        dayKey: String,
    ): File = File(logDir(ctx), "pron-${dayKey.replace("-", "")}.jsonl")

    private fun writeLog(
        ctx: Context,
        a: PronAttempt,
    ) {
        runCatching {
            val o = JSONObject()
            o.put("ts", a.ts)
            o.put("dayKey", a.dayKey)
            o.put("attemptId", a.attemptId)
            o.put("word", a.word)
            o.put("kind", a.kind.name)
            o.put("source", a.source)
            o.put("sentence", a.sentence)
            o.put("sentenceHash", a.sentenceHash)
            o.put("status", a.status.name)
            o.put("score", a.score ?: JSONObject.NULL)
            o.put("level", a.level?.label ?: JSONObject.NULL)
            val ws = JSONArray()
            a.wordScores.forEach { w ->
                val wo = JSONObject()
                wo.put("word", w.word)
                wo.put("score", w.score)
                wo.put("rawProb", w.rawProb)
                val ps = JSONArray()
                w.phones.forEach { p -> ps.put(JSONObject().put("p", p.ipa).put("prob", p.prob)) }
                wo.put("phones", ps)
                ws.put(wo)
            }
            o.put("wordScores", ws)
            o.put("capApplied", a.capApplied)
            o.put("thresholds", JSONArray(THRESHOLDS))
            o.put("durationMs", a.durationMs)
            o.put("audioMs", a.audioMs)
            o.put("endReason", a.endReason)
            o.put("retryIndex", a.retryIndex)
            o.put(
                "vad",
                JSONObject().put("noiseFloor", a.vadNoiseFloor).put("threshold", a.vadThreshold),
            )
            o.put("appVersion", "viki-words")
            o.put("engine", "pronunciada-1.3.1")
            o.put("model", "pronunciada-wasm-en")
            logFile(ctx, a.dayKey).appendText(o.toString() + "\n", Charsets.UTF_8)
            pruneLogs(ctx)
        }
    }

    private fun pruneLogs(ctx: Context) {
        runCatching {
            val keep = (0 until LOG_KEEP_DAYS).map { VikiDay.dayKeyAgo(it).replace("-", "") }.toSet()
            logDir(ctx).listFiles()?.forEach { f ->
                val m = Regex("^pron-(\\d{8})\\.jsonl$").find(f.name) ?: return@forEach
                if (m.groupValues[1] !in keep) f.delete()
            }
        }
    }

    fun pruneLogsOnStart(ctx: Context) = pruneLogs(ctx)

    /** 测试 / 调试用：当前日志文件列表。 */
    fun logFiles(ctx: Context): List<File> = logDir(ctx).listFiles()?.sortedBy { it.name }.orEmpty()
}
