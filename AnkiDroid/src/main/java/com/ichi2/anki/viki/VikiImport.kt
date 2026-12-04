// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：把 apkg 真正导进当前集合（SAF 选中的文件 / 手机 Download/viki 文件夹）
package com.ichi2.anki.viki

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import anki.import_export.ImportAnkiPackageOptions
import anki.import_export.ImportAnkiPackageUpdateCondition
import com.google.protobuf.ByteString
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.observability.undoableOp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File

/** 一次批量导入的结果，给 UI 拼提示用。 */
data class VikiImportOutcome(
    val imported: Int = 0,
    val skipped: Int = 0,
    val failures: List<String> = emptyList(),
) {
    /** 导入结果统一文案：一句话说清新导/跳过/失败。 */
    fun summary(): String =
        buildString {
            append("导入完成：新导入 $imported 本")
            if (skipped > 0) append("，已导过跳过 $skipped 本")
            if (failures.isNotEmpty()) {
                append("\n")
                append(failures.joinToString("\n"))
            }
        }
}

/**
 * 为什么不用 AnkiDroid 自带的 `showImportDialog`：
 * 那条链路要求宿主 Activity 实现 `ApkgImportResultLauncherProvider`
 * （见 `ImportFileSelectionFragment.openImportFilePicker`），Viki 自己的设置页/首页
 * 没有注册那个 ActivityResultLauncher，结果就是弹窗点完什么也不发生。
 *
 * 这里自己走：uri/文件 → cacheDir → 后端 `import_anki_package` → 记 undo。
 * 已导过的包按「文件名 + 大小」记在 prefs 里，重复点不会重复建卡。
 */
object VikiImport {
    private const val PREFS = "viki_import_prefs"
    private const val KEY_DONE = "imported_apkg"

    /** 手机上下载词书的固定目录（App 有 MANAGE_EXTERNAL_STORAGE，可直接读）。 */
    fun downloadDir(): File = File("/storage/emulated/0/Download/viki")

    /** 该目录下所有 apkg（按文件名排序，导的顺序稳定）。 */
    fun apkgFilesIn(dir: File): List<File> =
        dir
            .listFiles { file -> file.isFile && file.name.endsWith(".apkg", ignoreCase = true) }
            ?.sortedBy { it.name }
            .orEmpty()

    /** 导入一个 SAF 选中的 apkg（先拷到 cache，后端按本地路径解包）。 */
    suspend fun importApkg(
        context: Context,
        uri: Uri,
    ): String? {
        var cached: File? = null
        try {
            val name = displayName(context, uri)
            val dir = File(context.cacheDir, "viki-import").apply { mkdirs() }
            val dest = File(dir, name)
            cached = dest
            withContext(Dispatchers.IO) {
                val input =
                    context.contentResolver.openInputStream(uri)
                        ?: error("无法打开所选文件")
                input.use { src -> dest.outputStream().use { src.copyTo(it) } }
            }
            return importFile(context, dest, dedupeKey = dedupeKey(dest))
                .also { runCatching { addMediaFromPackage(dest) }.onFailure { e -> Timber.w(e, "VikiImport: media import failed") } }
        } catch (e: Exception) {
            Timber.w(e, "VikiImport: failed to import $uri")
            return e.message?.takeIf { it.isNotBlank() } ?: "导入失败"
        } finally {
            cached?.delete()
        }
    }

    /** 批量导入某目录下的 apkg，已导过的跳过。 */
    suspend fun importFolder(
        context: Context,
        dir: File,
    ): VikiImportOutcome {
        val files = apkgFilesIn(dir)
        var imported = 0
        var skipped = 0
        var media = 0
        val failures = mutableListOf<String>()
        files.forEach { file ->
            val key = dedupeKey(file)
            when (val error = importFile(context, file, key)) {
                null -> imported++
                ALREADY_IMPORTED -> skipped++
                else -> failures.add("${file.name}：$error")
            }
            // 后端 import_anki_package 只搬笔记不搬媒体（实测 media 目录始终为空），
            // 配图得自己从 apkg 里读出来写进 collection.media
            runCatching { media += addMediaFromPackage(file) }
                .onFailure { Timber.w(it, "VikiImport: media import failed for ${file.name}") }
        }
        Timber.i("VikiImport: imported=$imported skipped=$skipped media=$media")
        return VikiImportOutcome(imported = imported, skipped = skipped, failures = failures)
    }

    /** 把 apkg 里的媒体写进媒体库（已存在的不重复写）。返回新写入的文件数。 */
    private suspend fun addMediaFromPackage(file: File): Int =
        withCol {
            var added = 0
            java.util.zip.ZipFile(file).use { zip ->
                val mediaEntry = zip.getEntry("media") ?: return@use
                val mapping =
                    org.json.JSONObject(
                        String(zip.getInputStream(mediaEntry).readBytes(), Charsets.UTF_8),
                    )
                mapping.keys().forEach { key ->
                    val name = mapping.optString(key)
                    if (name.isBlank() || media.have(name)) return@forEach
                    val entry = zip.getEntry(key) ?: return@forEach
                    val bytes = ByteString.copyFrom(zip.getInputStream(entry).use { it.readBytes() })
                    media.writeData(name, bytes)
                    added++
                }
            }
            added
        }

    const val ALREADY_IMPORTED = "已经导入过"

    /** 真正调后端导一个本地 apkg 文件；已导过返回 [SKIPPED]。 */
    suspend fun importFile(
        context: Context,
        file: File,
        dedupeKey: String,
    ): String? =
        withContext(Dispatchers.Main) {
            val done = doneKeys(context)
            if (dedupeKey in done) return@withContext ALREADY_IMPORTED
            try {
                // 同一个 guid 的笔记用新字段覆盖旧字段（词形/常搭配/易混、多条例句都在这一步补上），
                // 学习进度不受影响；不这么做的话 Anki 默认会跳过已存在的笔记。
                val options =
                    ImportAnkiPackageOptions
                        .newBuilder()
                        .setUpdateNotes(ImportAnkiPackageUpdateCondition.IMPORT_ANKI_PACKAGE_UPDATE_CONDITION_ALWAYS)
                        .setUpdateNotetypes(ImportAnkiPackageUpdateCondition.IMPORT_ANKI_PACKAGE_UPDATE_CONDITION_ALWAYS)
                        .setMergeNotetypes(true)
                        .build()
                val response = withCol { importAnkiPackage(file.absolutePath, options) }
                undoableOp { response.changes }
                markDone(context, dedupeKey)
                null
            } catch (e: Exception) {
                Timber.w(e, "VikiImport: failed to import ${file.name}")
                e.message?.takeIf { it.isNotBlank() } ?: "导入失败"
            }
        }

    /**
     * 去重键：文件名 + 大小 + 修改时间。
     * 只按「文件名 + 大小」判重会漏掉「同样大小、内容更新」的包（重打词表时很常见），
     * 加了 mtime 之后，覆盖推送同名包必定重新导入并覆盖字段。
     */
    private fun dedupeKey(file: File) = "${file.name}:${file.length()}:${file.lastModified()}"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun doneKeys(context: Context): Set<String> = prefs(context).getStringSet(KEY_DONE, emptySet()).orEmpty()

    private fun markDone(
        context: Context,
        key: String,
    ) {
        val prefs = prefs(context)
        prefs.edit().putStringSet(KEY_DONE, doneKeys(context) + key).apply()
    }

    /** 取 SAF 文件显示名，保证以 .apkg 结尾（后端按扩展名解包）。 */
    private fun displayName(
        context: Context,
        uri: Uri,
    ): String {
        val queried =
            runCatching {
                context.contentResolver
                    .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    }
            }.getOrNull()
        val raw =
            queried?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                ?: "import_${System.currentTimeMillis()}.apkg"
        return if (raw.endsWith(".apkg", ignoreCase = true)) raw else "$raw.apkg"
    }
}
