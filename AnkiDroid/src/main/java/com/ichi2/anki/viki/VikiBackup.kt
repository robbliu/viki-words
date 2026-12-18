// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：本地备份 / 导入恢复 / 自动日快照。
//
// 口径（2026-12-05 拍板，见 docs/viki/docs/BACKUP_DESIGN.md §6）：
//   1. 默认不带词库本体（C 层），只导 A 学习状态 + B 设置与计划 + B2 我的词本
//   2. 恢复默认「合并」，覆盖是次级入口并二次确认
//   3. 自动快照每天 1 份、保留最近 7 天
//   4. 只做本地，不接云
//   5. 一台设备只属于一个孩子，不提供切换
//   6. 设置整组以备份为准
//   7. 我的词本默认进包，不给开关
//   8. 包不绑设备也不绑账号：设备名/id 只作预览展示，导入不校验
//
// 包就是一个 zip（扩展名 .viki 防误点）：
//   manifest.json  格式版本 / App 版本 / 导出时间 / 设备名 / 各层条目数 / 校验和
//   prefs.json     白名单内的 SharedPreferences 条目（带类型标记，避免 Int/Long/String 混淆）
//   plan.json      在学词书 code 列表
package com.ichi2.anki.viki

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.preference.PreferenceManager
import com.ichi2.anki.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** 导入预览里要显示的东西：包来自哪、装了什么、和本机比差多少 */
data class BackupPreview(
    val info: BackupInfo,
    val newWords: Int,
    val improvedWords: Int,
    val weakerWords: Int,
    val sameWords: Int,
    val changedSettings: Int,
    val booksInPackage: Int,
    val bookWordAdds: Int,
)

/** 恢复/导出的结果，直接拿去拼一行文案回给用户 */
data class BackupResult(
    val words: Int,
    val settings: Int,
    val books: Int,
    val bytes: Long,
    val path: String,
)

/** 包本身的自述信息，只用于展示 */
data class BackupInfo(
    val format: Int,
    val appVersion: String,
    val exportedAt: Long,
    val deviceName: String,
    val wordCount: Int,
    val settingCount: Int,
    val bookCount: Int,
)

/** 解析出来的包；[error] 非空表示不能用（校验和不符 / 不是 viki 包 / 版本太新） */
data class ParsedBackup(
    val info: BackupInfo?,
    val prefs: Map<String, Any?>,
    val plan: List<String>,
    val error: String? = null,
    /** 已导入过的 apkg 记录（去重键）；老包没有这一项，为空集 */
    val imports: Set<String> = emptySet(),
) {
    val ok: Boolean get() = error == null && info != null
}

object VikiBackup {
    /** 2 = 多了 imports.json（已导入 apkg 记录）；1 = 只有 prefs/plan */
    const val FORMAT = 2

    const val EXT = ".viki"

    /** 导入记录存在独立 prefs 文件里（VikiImport 写的是这个），不在默认 prefs */
    private const val IMPORT_PREFS = "viki_import_prefs"

    private const val KEY_IMPORTED = "imported_apkg"

    /** 导出落点：公共下载目录下这一层 */
    private const val DIR_NAME = "VikiWords"

    /** 快照放 App 私有目录，用户无感 */
    private const val SNAP_DIR = "backup"

    /** 保留最近 7 天、每天 1 份 */
    private const val SNAP_KEEP = 7

    private const val PRE_RESTORE = "pre-restore$EXT"

    private const val KEY_DEVICE_ID = "viki_device_id"

    private const val KEY_LAST_SNAP = "viki_backup_last_snap"

    private const val SEEN = "viki_m_seen_"

    private const val REC = "viki_m_rec_"

    private const val RECDAY = "viki_m_recday_"

    /** 写作分（半次单位，2026-12-08 加）与它配套的「当天最高 / 当天是哪天」 */
    private const val WSCORE = "viki_m_wscore_"

    private const val WSCOREDAY = "viki_m_wscoreday_"

    private const val WSCOREMAX = "viki_m_wscoremax_"

    private const val STREAK = "viki_weak_streak_"

    private const val LASTDAY = "viki_weak_lastday_"

    private const val RECOG = "viki_weak_recognized_"

    private const val FIRSTDAY = "viki_weak_firstday_"

    /**
     * 进度类 key：合并时逐字段取「更好」，其余 key 一律以备份为准。
     * 必须按长度从长到短匹配：`viki_m_recday_` 也以 `viki_m_rec_` 开头，`viki_m_wscore` 系列同理，
     * 短前缀先命中会把词名截错。
     */
    private val PROGRESS_PREFIXES =
        listOf(SEEN, REC, RECDAY, WSCORE, WSCOREDAY, WSCOREMAX, STREAK, LASTDAY, RECOG, FIRSTDAY)
            .sortedByDescending { it.length }

    /**
     * 不备份：家长密码（本机门禁）、设备 id、集合路径（跨机无效）。
     * 其余设置一律进包——「设置整组以备份为准」必须真的整组。
     */
    private val SKIP_KEYS =
        setOf(
            "viki_parent_pin",
            // 家长密码的位数与密保问答同样属于本机门禁，别跟着备份跑到别的设备
            "viki_parent_pin_len",
            "viki_parent_q",
            "viki_parent_a",
            KEY_DEVICE_ID,
            "deckPath",
        )

    /** 不备份：备份自身的记账项 */
    private val SKIP_PREFIXES = listOf("viki_backup_")

    private fun prefs(ctx: Context) = PreferenceManager.getDefaultSharedPreferences(ctx)

    // ---------------- 黑名单（默认全收） ----------------

    private fun exportable(key: String): Boolean = key !in SKIP_KEYS && SKIP_PREFIXES.none { key.startsWith(it) }

    /** 词条的「复习进度」key 才算进度；词书/计划/设置都不算 */
    private fun progressPrefixOf(key: String): String? = PROGRESS_PREFIXES.firstOrNull { key.startsWith(it) }

    private fun wordOf(key: String): String? {
        val prefix = progressPrefixOf(key) ?: return null
        return key.removePrefix(prefix).ifBlank { null }
    }

    private fun wordsIn(map: Map<String, Any?>): Set<String> = map.keys.mapNotNull { wordOf(it) }.toSet()

    // ---------------- 序列化 ----------------

    private fun encodeValue(value: Any?): JSONObject =
        when (value) {
            is Boolean -> JSONObject().put("t", "b").put("v", value)
            is Int -> JSONObject().put("t", "i").put("v", value)
            is Long -> JSONObject().put("t", "l").put("v", value)
            is Float -> JSONObject().put("t", "f").put("v", value.toDouble())
            is String -> JSONObject().put("t", "s").put("v", value)
            is Set<*> -> JSONObject().put("t", "ss").put("v", JSONArray(value.map { it.toString() }))
            else -> JSONObject().put("t", "s").put("v", value?.toString() ?: "")
        }

    private fun decodeValue(o: JSONObject): Any? =
        when (o.optString("t")) {
            "b" -> o.optBoolean("v")
            "i" -> o.optInt("v")
            "l" -> o.optLong("v")
            "f" -> o.optDouble("v").toFloat()
            "ss" -> {
                val arr = o.optJSONArray("v") ?: JSONArray()
                (0 until arr.length()).map { arr.optString(it) }.toSet()
            }
            else -> o.optString("v")
        }

    private fun encodePrefs(map: Map<String, Any?>): String {
        val root = JSONObject()
        map.forEach { (k, v) -> root.put(k, encodeValue(v)) }
        return root.toString()
    }

    private fun decodePrefs(text: String): Map<String, Any?> {
        val root = JSONObject(text)
        val out = LinkedHashMap<String, Any?>()
        root.keys().forEach { k ->
            val o = root.optJSONObject(k) ?: return@forEach
            out[k] = decodeValue(o)
        }
        return out
    }

    /** 一次读完，避免边读边写 */
    private fun collect(ctx: Context): Map<String, Any?> {
        val all = prefs(ctx).all
        val out = LinkedHashMap<String, Any?>()
        all.forEach { (k, v) -> if (exportable(k)) out[k] = v }
        return out
    }

    /** 已导入过的 apkg 记录（去重键），存在独立 prefs 文件里 */
    private fun importPrefs(ctx: Context) = ctx.getSharedPreferences(IMPORT_PREFS, Context.MODE_PRIVATE)

    private fun collectImports(ctx: Context): Set<String> = importPrefs(ctx).getStringSet(KEY_IMPORTED, emptySet()).orEmpty()

    private fun encodeImports(keys: Set<String>): String = JSONObject().put(KEY_IMPORTED, JSONArray(keys.sorted())).toString()

    private fun sha256(vararg parts: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        parts.forEach { md.update(it) }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun deviceName(): String = (Build.MODEL ?: "Android").trim().ifBlank { "Android" }

    private fun deviceId(ctx: Context): String {
        val p = prefs(ctx)
        val existing = p.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val fresh = UUID.randomUUID().toString()
        p.edit().putString(KEY_DEVICE_ID, fresh).apply()
        return fresh
    }

    private fun stamp(): String = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())

    private fun prettyTime(ms: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(ms))

    // ---------------- 打包 ----------------

    /** 打一个 A+B+B2 的包到内存（几十 KB～几百 KB，不进词库本体） */
    fun buildPackage(ctx: Context): ByteArray {
        val map = collect(ctx)
        val prefsJson = encodePrefs(map).toByteArray(Charsets.UTF_8)
        val planJson =
            JSONObject()
                .put("books", JSONArray(VikiPlan.books(ctx)))
                .toString()
                .toByteArray(Charsets.UTF_8)
        val importsJson = encodeImports(collectImports(ctx)).toByteArray(Charsets.UTF_8)
        val books = VikiWordbook.books(ctx)
        val manifest =
            JSONObject()
                .put("format", FORMAT)
                .put("app", BuildConfig.VERSION_NAME)
                .put("exportedAt", System.currentTimeMillis())
                .put("deviceName", deviceName())
                .put("deviceId", deviceId(ctx))
                .put("layers", "A,B,B2,C")
                .put("wordCount", wordsIn(map).size)
                .put("settingCount", map.count { wordOf(it.key) == null })
                .put("bookCount", books.size)
                .put("bookWords", books.sumOf { it.words.size })
                .put("sha256", sha256(prefsJson, planJson))
                .put("sha256Imports", sha256(importsJson))
                .toString()
                .toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun put(
                name: String,
                bytes: ByteArray,
            ) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            put("manifest.json", manifest)
            put("prefs.json", prefsJson)
            put("plan.json", planJson)
            put("imports.json", importsJson)
        }
        return out.toByteArray()
    }

    /** 手动导出到 Download/VikiWords/，文件名带日期 */
    fun exportToDownloads(ctx: Context): BackupResult {
        val bytes = buildPackage(ctx)
        val name = "viki-backup-${stamp()}$EXT"
        val path = writeToDownloads(ctx, name, bytes)
        val map = collect(ctx)
        return BackupResult(
            words = wordsIn(map).size,
            settings = map.count { wordOf(it.key) == null },
            books = VikiWordbook.books(ctx).size,
            bytes = bytes.size.toLong(),
            path = path,
        )
    }

    private fun writeToDownloads(
        ctx: Context,
        name: String,
        bytes: ByteArray,
    ): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values =
                ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + DIR_NAME)
                }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                return "Download/$DIR_NAME/$name"
            }
        }
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), DIR_NAME)
        dir.mkdirs()
        val file = File(dir, name)
        file.writeBytes(bytes)
        return file.absolutePath
    }

    // ---------------- 快照 ----------------

    private fun snapDir(ctx: Context): File = File(ctx.filesDir, SNAP_DIR).apply { mkdirs() }

    private fun snapFiles(ctx: Context): List<File> =
        snapDir(ctx)
            .listFiles { f -> f.isFile && f.name.endsWith(EXT) && f.name.startsWith("snap-") }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()

    // 学习日口径：日界 04:00，dayKey 取学习日起始日期（与 VikiDay 同源）
    private fun dayKey(ms: Long = System.currentTimeMillis()): String = VikiDay.learningDayKey(ms)

    /**
     * 每天第一次进 App / 结束一组学习时调用：同一天只写一份，超过 7 天删最旧。
     * 写失败静默（备份不能拦住学习）。
     */
    fun maybeDailySnapshot(ctx: Context) {
        runCatching {
            val today = dayKey()
            if (prefs(ctx).getString(KEY_LAST_SNAP, null) == today) return
            val bytes = buildPackage(ctx)
            File(snapDir(ctx), "snap-$today$EXT").writeBytes(bytes)
            prefs(ctx).edit().putString(KEY_LAST_SNAP, today).apply()
            snapFiles(ctx).drop(SNAP_KEEP).forEach { it.delete() }
        }
    }

    fun latestSnapshot(ctx: Context): File? = snapFiles(ctx).firstOrNull()

    /** 设置页那一行文案：最近 7 天 · 今天 21:40 / 昨天 21:40 / 还没有 */
    fun snapshotLabel(ctx: Context): String {
        val latest = latestSnapshot(ctx) ?: return "还没有快照"
        val now = System.currentTimeMillis()
        val gapDay = (now - latest.lastModified()) / (24L * 60 * 60 * 1000)
        val day =
            when (gapDay) {
                0L -> "今天"
                1L -> "昨天"
                else -> SimpleDateFormat("M月d日", Locale.US).format(Date(latest.lastModified()))
            }
        val hhmm = SimpleDateFormat("HH:mm", Locale.US).format(Date(latest.lastModified()))
        return "最近 7 天 · $day $hhmm"
    }

    private fun writePreRestore(ctx: Context): File {
        val file = File(snapDir(ctx), PRE_RESTORE)
        file.writeBytes(buildPackage(ctx))
        return file
    }

    fun hasPreRestore(ctx: Context): Boolean = File(snapDir(ctx), PRE_RESTORE).isFile

    // ---------------- 读包 ----------------

    fun read(
        ctx: Context,
        uri: Uri,
    ): ParsedBackup {
        val stream =
            runCatching { ctx.contentResolver.openInputStream(uri) }.getOrNull()
                ?: return ParsedBackup(null, emptyMap(), emptyList(), "读不到这个文件")
        return stream.use { read(it) }
    }

    fun read(file: File): ParsedBackup = file.inputStream().use { read(it) }

    fun read(input: InputStream): ParsedBackup {
        var manifestText: String? = null
        var prefsText: String? = null
        var planText: String? = null
        var importsText: String? = null
        runCatching {
            ZipInputStream(input).use { zip ->
                var entry: ZipEntry? = zip.nextEntry
                while (entry != null) {
                    val buf = ByteArrayOutputStream()
                    val chunk = ByteArray(8 * 1024)
                    while (true) {
                        val n = zip.read(chunk)
                        if (n <= 0) break
                        buf.write(chunk, 0, n)
                    }
                    val text = buf.toByteArray().toString(Charsets.UTF_8)
                    when (entry.name) {
                        "manifest.json" -> manifestText = text
                        "prefs.json" -> prefsText = text
                        "plan.json" -> planText = text
                        "imports.json" -> importsText = text
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }.onFailure { return ParsedBackup(null, emptyMap(), emptyList(), "不是有效的备份包") }
        val manifest =
            runCatching { JSONObject(manifestText ?: "") }.getOrNull()
                ?: return ParsedBackup(null, emptyMap(), emptyList(), "包里没有 manifest.json")
        val format = manifest.optInt("format", 0)
        if (format <= 0) return ParsedBackup(null, emptyMap(), emptyList(), "包格式不认识")
        if (format > FORMAT) return ParsedBackup(null, emptyMap(), emptyList(), "包来自更新的版本，先升级 App")
        val prefsJson = prefsText ?: return ParsedBackup(null, emptyMap(), emptyList(), "包里没有 prefs.json")
        val planJson = planText ?: "{}"
        val expect = manifest.optString("sha256")
        val actual = sha256(prefsJson.toByteArray(Charsets.UTF_8), planJson.toByteArray(Charsets.UTF_8))
        if (expect.isNotBlank() && expect != actual) {
            return ParsedBackup(null, emptyMap(), emptyList(), "校验和不符，文件可能损坏")
        }
        val map = runCatching { decodePrefs(prefsJson) }.getOrDefault(emptyMap())
        val imports =
            runCatching {
                val text = importsText ?: return@runCatching emptySet<String>()
                val expectImportSha = manifest.optString("sha256Imports")
                if (expectImportSha.isNotBlank() && expectImportSha != sha256(text.toByteArray(Charsets.UTF_8))) {
                    return ParsedBackup(null, emptyMap(), emptyList(), "校验和不符，文件可能损坏")
                }
                val arr = JSONObject(text).optJSONArray(KEY_IMPORTED) ?: JSONArray()
                (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }.toSet()
            }.getOrDefault(emptySet())
        val plan =
            runCatching {
                val arr = JSONObject(planJson).optJSONArray("books") ?: JSONArray()
                (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
            }.getOrDefault(emptyList())
        val info =
            BackupInfo(
                format = format,
                appVersion = manifest.optString("app"),
                exportedAt = manifest.optLong("exportedAt"),
                deviceName = manifest.optString("deviceName").ifBlank { "另一台设备" },
                wordCount = manifest.optInt("wordCount"),
                settingCount = manifest.optInt("settingCount"),
                bookCount = manifest.optInt("bookCount"),
            )
        return ParsedBackup(info, map, plan, imports = imports)
    }

    // ---------------- 合并规则 ----------------

    private fun asInt(value: Any?): Int? =
        when (value) {
            is Int -> value
            is Long -> value.toInt()
            else -> null
        }

    /** 值等价判断：集合按内容比，其余按字符串比（Int 5 与 Long 5 视为相同） */
    private fun sameValue(
        a: Any?,
        b: Any?,
    ): Boolean {
        if (a is Set<*> && b is Set<*>) return a.map { it.toString() }.toSet() == b.map { it.toString() }.toSet()
        val ia = asInt(a)
        val ib = asInt(b)
        if (ia != null && ib != null) return ia == ib
        return a?.toString() == b?.toString()
    }

    /** 进度合并：level 取高、streak 取大、最近日取新、首次日取早 */
    private fun mergeProgress(
        key: String,
        local: Any?,
        incoming: Any?,
    ): Any? {
        val a = asInt(local) ?: return incoming
        val b = asInt(incoming) ?: return local
        return if (key.startsWith(FIRSTDAY)) {
            val pa = a.takeIf { it > 0 }
            val pb = b.takeIf { it > 0 }
            when {
                pa == null -> b
                pb == null -> a
                else -> minOf(pa, pb)
            }
        } else {
            maxOf(a, b)
        }
    }

    /** 一个词的进度分：写对次数 * 1000 + 写作分（半次单位）* 100 + 认出 * 10 + 看过，只用于「谁更高」的计数 */
    private fun scoreOf(
        map: Map<String, Any?>,
        word: String,
    ): Int {
        val streak = asInt(map["$STREAK$word"]) ?: 0
        val wscore = asInt(map["$WSCORE$word"]) ?: 0
        val rec = asInt(map["$REC$word"]) ?: 0
        val seen = (asInt(map["$SEEN$word"]) ?: 0) > 0
        return streak * 1000 + wscore * 100 + rec * 10 + if (seen) 1 else 0
    }

    private fun booksJson(ctx: Context): JSONArray? =
        prefs(ctx).getString("viki_wordbooks", null)?.let { runCatching { JSONArray(it) }.getOrNull() }

    private fun mergeWordbooks(
        local: JSONArray?,
        incoming: JSONArray?,
    ): JSONArray? {
        if (incoming == null) return local
        if (local == null) return incoming
        val byName = LinkedHashMap<String, JSONObject>()
        (0 until local.length()).mapNotNull { local.optJSONObject(it) }.forEach { byName[it.optString("name")] = it }
        (0 until incoming.length()).mapNotNull { incoming.optJSONObject(it) }.forEach { inc ->
            val name = inc.optString("name")
            val cur = byName[name]
            if (cur == null) {
                byName[name] = inc
                return@forEach
            }
            val words = LinkedHashMap<String, JSONObject>()
            (0 until cur.optJSONArray("words").orEmptyLength())
                .mapNotNull { i ->
                    cur.optJSONArray("words")?.optJSONObject(i)
                }.forEach { words[it.optString("w").lowercase()] = it }
            (0 until inc.optJSONArray("words").orEmptyLength())
                .mapNotNull { i ->
                    inc.optJSONArray("words")?.optJSONObject(i)
                }.forEach { e ->
                    val key = e.optString("w").lowercase()
                    val old = words[key]
                    if (old == null) {
                        words[key] = e
                    } else if (e.optString("cn").length > old.optString("cn").length) {
                        words[key] = e
                    }
                }
            byName[name] =
                JSONObject(cur.toString()).apply {
                    put("words", JSONArray(words.values.toList()))
                    put("updatedAt", maxOf(cur.optLong("updatedAt"), inc.optLong("updatedAt")))
                }
        }
        return JSONArray(byName.values.toList())
    }

    private fun JSONArray?.orEmptyLength(): Int = this?.length() ?: 0

    // ---------------- 预览与恢复 ----------------

    fun preview(
        ctx: Context,
        parsed: ParsedBackup,
    ): BackupPreview {
        val local = collect(ctx)
        val incoming = parsed.prefs
        val localWords = wordsIn(local)
        val incomingWords = wordsIn(incoming)
        var improved = 0
        var weaker = 0
        var same = 0
        incomingWords.forEach { w ->
            val a = scoreOf(local, w)
            val b = scoreOf(incoming, w)
            when {
                b > a -> improved++
                b < a -> weaker++
                else -> same++
            }
        }
        val changed = incoming.count { (k, v) -> wordOf(k) == null && k != "viki_wordbooks" && !sameValue(local[k], v) }
        val localBooks = VikiWordbook.books(ctx)
        val incomingBooks =
            parsed.prefs["viki_wordbooks"]?.let { runCatching { JSONArray(it.toString()) }.getOrNull() }
        val incomingCount = incomingBooks?.length() ?: parsed.info?.bookCount ?: 0
        val adds =
            if (incomingBooks == null) {
                0
            } else {
                var n = 0
                val localByName = localBooks.associateBy { it.name }
                (0 until incomingBooks.length()).mapNotNull { incomingBooks.optJSONObject(it) }.forEach { b ->
                    val have =
                        localByName[b.optString("name")]
                            ?.words
                            ?.map { it.word.lowercase() }
                            ?.toSet()
                            .orEmpty()
                    val inc =
                        (0 until b.optJSONArray("words").orEmptyLength()).mapNotNull { i ->
                            b
                                .optJSONArray("words")
                                ?.optJSONObject(i)
                                ?.optString("w")
                                ?.lowercase()
                        }
                    n += inc.count { it.isNotBlank() && it !in have }
                }
                n
            }
        return BackupPreview(
            info = parsed.info!!,
            newWords = (incomingWords - localWords).size,
            improvedWords = improved,
            weakerWords = weaker,
            sameWords = same,
            changedSettings = changed,
            booksInPackage = incomingCount,
            bookWordAdds = adds,
        )
    }

    /**
     * 写入。overwrite=true 先清掉本机这批 key 再写；否则逐词取更好、设置以备份为准。
     * 写入前一定先打「恢复前快照」，导入后可撤销。
     */
    fun restore(
        ctx: Context,
        parsed: ParsedBackup,
        overwrite: Boolean,
    ): BackupResult {
        require(parsed.ok) { "备份包不可用" }
        writePreRestore(ctx)
        val p = prefs(ctx)
        val local = collect(ctx)
        val incoming = parsed.prefs
        val editor = p.edit()
        if (overwrite) {
            local.keys.forEach { editor.remove(it) }
        }
        var wordCount = 0
        var settingCount = 0
        incoming.forEach { (k, v) ->
            val prefix = progressPrefixOf(k)
            if (prefix != null) {
                wordCount++
                editor.putInt(k, (if (overwrite) v else mergeProgress(k, local[k], v)).let { asInt(it) ?: 0 })
            } else if (k == "viki_wordbooks") {
                val merged = mergeWordbooks(booksJson(ctx), runCatching { JSONArray(v.toString()) }.getOrNull())
                if (merged != null) editor.putString(k, merged.toString())
            } else {
                settingCount++
                when (v) {
                    is Boolean -> editor.putBoolean(k, v)
                    is Int -> editor.putInt(k, v)
                    is Long -> editor.putLong(k, v)
                    is Float -> editor.putFloat(k, v)
                    is String -> editor.putString(k, v)
                    is Set<*> -> editor.putStringSet(k, v.map { it.toString() }.toSet())
                }
            }
        }
        // 每日新词/复习上限写在牌组配置里（不在 prefs）：清掉「已应用」标记，
        // 下次进复习页会按恢复后的设置把牌组上限重写一遍，否则新机沿用旧上限。
        editor.remove("viki_deck_preset_applied")
        editor.apply()
        if (parsed.plan.isNotEmpty()) {
            VikiPlan.setBooks(ctx, parsed.plan)
        }
        // 导入记录取并集：本机导过的不丢，备份里导过的也不会被重复导入建卡
        if (parsed.imports.isNotEmpty()) {
            val mergedImports = collectImports(ctx) + parsed.imports
            importPrefs(ctx).edit().putStringSet(KEY_IMPORTED, mergedImports).apply()
        }
        return BackupResult(
            words = wordCount,
            settings = settingCount,
            books = VikiWordbook.books(ctx).size,
            bytes = 0,
            path = "",
        )
    }

    /** 撤销上一次恢复：把恢复前快照原样盖回去 */
    fun undoRestore(ctx: Context): BackupResult {
        val file = File(snapDir(ctx), PRE_RESTORE)
        require(file.isFile) { "没有恢复前快照" }
        val parsed = read(file)
        val result = restore(ctx, parsed, overwrite = true)
        file.delete()
        return result
    }

    fun prettyExportedAt(info: BackupInfo): String = prettyTime(info.exportedAt)
}
