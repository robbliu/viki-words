// SPDX-License-Identifier: GPL-3.0-or-later
package com.ichi2.anki.viki

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

/**
 * 学生端操作审计日志（本地滚动保留 14 天）。
 *
 * 写入 `filesDir/viki-audit/audit-yyyy-MM-dd.jsonl`，一行一条 JSON；同时打 logcat tag `VikiAudit`。
 * 记录点击/页面/外部 Activity 启动与前后台切换，供排查“是否从 Viki 点到文件管理器/浏览器”等问题。
 * 不记录输入内容与单词作答文本。
 */
object VikiAudit {
    private const val TAG = "VikiAudit"
    private const val DIR_NAME = "viki-audit"
    private const val KEEP_DAYS = 14L

    private val lock = Any()
    private val writer =
        Executors.newSingleThreadExecutor { r ->
            Thread(r, "viki-audit").apply { isDaemon = true }
        }
    private val tsFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX")

    @Volatile private var appContext: Context? = null

    @Volatile private var page: String = "unknown"

    @Volatile private var lastPruneDay: String? = null

    fun init(ctx: Context) {
        appContext = ctx.applicationContext
    }

    fun setPage(value: String) {
        page = value.ifBlank { "unknown" }
    }

    fun currentPage(): String = page

    fun click(
        target: String,
        detail: String = "",
    ) {
        write("click", target, detail)
    }

    fun event(
        type: String,
        target: String,
        detail: String = "",
    ) {
        write(type, target, detail)
    }

    fun external(
        target: String,
        detail: String = "",
    ) {
        write("external", target, detail)
    }

    /** 根 View 兜底记录：组件没单独命名的点击，也能从坐标 + 当前页面还原。 */
    fun tap(
        x: Float,
        y: Float,
    ) {
        write("tap", "coord:${x.toInt()},${y.toInt()}", "")
    }

    private fun write(
        type: String,
        target: String,
        detail: String,
    ) {
        val now = System.currentTimeMillis()
        val dt = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
        val json =
            JSONObject()
                .apply {
                    put("ts", dt.format(tsFmt))
                    put("epoch_ms", now)
                    put("type", type)
                    put("page", page)
                    put("target", target.take(120))
                    if (detail.isNotBlank()) put("detail", detail.take(300))
                }.toString()
        Log.i(TAG, json)
        val ctx = appContext ?: return
        val day = dt.toLocalDate().toString()
        writer.execute {
            runCatching {
                synchronized(lock) {
                    val dir = File(ctx.filesDir, DIR_NAME).apply { mkdirs() }
                    if (lastPruneDay != day) {
                        prune(dir, dt.toLocalDate().minusDays(KEEP_DAYS - 1).toString())
                        lastPruneDay = day
                    }
                    File(dir, "audit-$day.jsonl").appendText(json + "\n")
                }
            }.onFailure { Log.w(TAG, "write audit failed", it) }
        }
    }

    private fun prune(
        dir: File,
        cutoffDay: String,
    ) {
        val nameRe = Regex("""audit-(\d{4}-\d{2}-\d{2})\.jsonl""")
        dir.listFiles()?.forEach { f ->
            val day = nameRe.matchEntire(f.name)?.groupValues?.getOrNull(1) ?: return@forEach
            if (day < cutoffDay) f.delete()
        }
    }
}
