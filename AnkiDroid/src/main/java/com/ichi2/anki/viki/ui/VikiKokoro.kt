// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：App 内置的 Kokoro 神经语音引擎（sherpa-onnx + Kokoro int8 多语模型）。
// 目的：整句（例句）朗读不依赖机型自带 TTS，音色与内置词音同源（af_heart / bf_emma）。
// 模型文件随 APK 打包在 assets/tts/kokoro/，首次使用解压到 filesDir（约 165MB）。
package com.ichi2.anki.viki.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private const val KOKORO_TAG = "VikiKokoro"

/** assets 里模型目录 */
private const val ASSET_ROOT = "tts/kokoro"

/** 解压版本号：换了模型/音色就把这个改掉，老目录会被清掉重解 */
private const val ASSET_VERSION = "kokoro-int8-v1_0"

/** 与内置词音同源的音色：美音 af_heart = 3，英音 bf_emma = 21（voices.bin 里的 sid） */
internal const val SID_US = 3
internal const val SID_UK = 21

internal fun kokoroSid(accent: String): Int = if (accent == "uk") SID_UK else SID_US

/**
 * 内置 TTS 引擎。所有方法都可能耗时（解压 165MB、加载模型、推理），
 * 只能在工作线程调用；[play] 之外不要在主线程直接用。
 */
internal object VikiKokoro {
    private var engine: OfflineTts? = null
    private var failed = false
    private val loading = AtomicBoolean(false)
    private val lock = Any()

    /** 合成队列：sherpa 的 OfflineTts 不是线程安全的，串行推 */
    internal val worker =
        Executors.newSingleThreadExecutor { r ->
            Thread(r, "viki-kokoro").apply { priority = Thread.NORM_PRIORITY }
        }

    /** 已经就绪则直接返回 true；否则尝试加载一次（失败后不再重试，避免每次朗读都卡） */
    fun prepare(context: Context): Boolean {
        synchronized(lock) {
            engine?.let { return true }
            if (failed) return false
            loading.set(true)
            return try {
                val dir = ensureAssets(context)
                val model = File(dir, "model.int8.onnx")
                val voices = File(dir, "voices.bin")
                // 解压没写全（存储不足 / 中途被杀）就别往下走：sherpa 的 native 层读不到模型
                // 不是抛异常，而是直接 abort 整个进程（真机上表现为点喇叭 App 闪退到桌面）
                if (model.length() < 1_000_000L || voices.length() < 1_000_000L) {
                    failed = true
                    Log.e(KOKORO_TAG, "model files incomplete: model=${model.length()} voices=${voices.length()}")
                    return false
                }
                val tokens = File(dir, "tokens.txt").absolutePath
                val dataDir = File(dir, "espeak-ng-data").absolutePath
                val config =
                    OfflineTtsConfig(
                        model =
                            OfflineTtsModelConfig(
                                kokoro =
                                    OfflineTtsKokoroModelConfig(
                                        model = model.absolutePath,
                                        voices = voices.absolutePath,
                                        tokens = tokens,
                                        dataDir = dataDir,
                                        // 词典必须「美音在前、英音兜底」：sherpa 的 Kokoro 分词只认词典，
                                        // 查不到的词会静默丢掉（不回落 espeak），真机上就是整词被吞。
                                        // 实测 lexicon-us-en.txt 缺 wants / wanted / oranges 这些变形，
                                        // 只有 lexicon-gb-en.txt 收录，所以必须两份都挂上。
                                        lexicon =
                                            // 补丁词典（全库 OOV 词，见 tools/tts/make_lexicon_extra.py）必须排最前，
                                            // 它只收 us/gb 两份词典都没有的词，不影响正常词条。
                                            File(dir, "lexicon-extra.txt").absolutePath +
                                                "," +
                                                File(dir, "lexicon-us-en.txt").absolutePath +
                                                "," +
                                                File(dir, "lexicon-gb-en.txt").absolutePath,
                                        lang = "en-us",
                                    ),
                                numThreads = 4,
                                debug = false,
                                provider = "cpu",
                            ),
                        ruleFsts = "",
                        ruleFars = "",
                        // Kokoro 只支持单句推理，多句会在 native 层被忽略
                        maxNumSentences = 1,
                        silenceScale = 0.2f,
                    )
                val t0 = System.currentTimeMillis()
                // assetManager 必须传 null：路径全是 filesDir 绝对路径。
                // 传了 AssetManager，sherpa 会拿绝对路径去 assets 里找，找不到就 exit(-1)，
                // 进程直接死（12-05 真机第一次点喇叭就是这么闪退的）。
                engine = OfflineTts(assetManager = null, config = config)
                Log.i(KOKORO_TAG, "engine ready in ${System.currentTimeMillis() - t0}ms")
                // 首帧预热：ONNX Runtime 第一次推理要建内存池/选算子，不预热的话
                // 第一句真人要等 1 秒以上。这里合一句短的丢掉，把这份开销提前吃掉。
                val tw = System.currentTimeMillis()
                runCatching { engine?.generate("Hi.", sid = SID_US, speed = 1.0f) }
                Log.i(KOKORO_TAG, "warm-up inference ${System.currentTimeMillis() - tw}ms")
                true
            } catch (t: Throwable) {
                failed = true
                Log.e(KOKORO_TAG, "engine init failed: ${t.message}", t)
                false
            } finally {
                loading.set(false)
            }
        }
    }

    fun isReady(): Boolean = engine != null

    /** 已经确认不可用（初始化失败），调用方应直接回退系统 TTS */
    fun isBroken(): Boolean = failed

    /** 把文本合成为 24kHz 单声道 float 采样；失败返回 null */
    fun synthesize(
        context: Context,
        text: String,
        sid: Int,
        speed: Float,
    ): FloatArray? {
        if (!prepare(context)) return null
        val tts = engine ?: return null
        return try {
            val t0 = System.currentTimeMillis()
            val audio = tts.generate(text, sid = sid, speed = speed)
            Log.i(
                KOKORO_TAG,
                "synth '${text.take(24)}' ${audio.samples.size} samples in ${System.currentTimeMillis() - t0}ms (speed=$speed sid=$sid)",
            )
            audio.samples
        } catch (t: Throwable) {
            Log.e(KOKORO_TAG, "synthesize failed: ${t.message}", t)
            null
        }
    }

    /** 采样率固定 24k（见 Kokoro 模型口径） */
    const val SAMPLE_RATE = 24000

    /**
     * 播一段 PCM：STATIC 模式一次性写好再播，短句延迟最小。
     * 返回 AudioTrack，便于调用方 stop 掉上一段。
     */
    fun play(
        samples: FloatArray,
        onDone: (() -> Unit)? = null,
    ): AudioTrack? {
        if (samples.isEmpty()) return null
        return runCatching {
            val track =
                AudioTrack
                    .Builder()
                    .setAudioAttributes(
                        AudioAttributes
                            .Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    ).setAudioFormat(
                        AudioFormat
                            .Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build(),
                    ).setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(samples.size * 4)
                    .build()
            // 响度对齐：内置词音是归一化过的 mp3，模型直出的 PCM 峰值常常只有 0.3 左右，
            // 直接播会明显比单词小声。这里把峰值拉到 0.92 再写，句子与单词同一档音量（UI_SPEC 附录 P.8）
            val peak = samples.maxOfOrNull { kotlin.math.abs(it) } ?: 0f
            val gain = if (peak in 0.05f..0.91f) 0.92f / peak else 1f
            val out =
                if (gain == 1f) {
                    samples
                } else {
                    FloatArray(samples.size) { i -> (samples[i] * gain).coerceIn(-1f, 1f) }
                }
            track.write(out, 0, out.size, AudioTrack.WRITE_BLOCKING)
            track.setNotificationMarkerPosition(out.size)
            // 播完一定自己释放：以前只在传了 onDone 时才挂监听，没传就等着下一次
            // 点喇叭被 stopKokoro 顺手收掉，等于常驻一台 AudioTrack 不还
            track.setPlaybackPositionUpdateListener(
                object : AudioTrack.OnPlaybackPositionUpdateListener {
                    override fun onMarkerReached(t: AudioTrack?) {
                        onDone?.invoke()
                        runCatching { t?.release() }
                    }

                    override fun onPeriodicNotification(t: AudioTrack?) = Unit
                },
            )
            track.play()
            track
        }.getOrElse {
            Log.w(KOKORO_TAG, "play failed: ${it.message}")
            null
        }
    }

    /** 模型解压到 filesDir，版本变了就整目录重建 */
    private fun ensureAssets(context: Context): File {
        val root = File(context.filesDir, "tts/$ASSET_VERSION")
        val marker = File(root, ".ready")
        if (marker.exists()) {
            // 老版本解压出来的目录没有后来加的补丁词典，这里只补缺的那一个文件，
            // 不整包重解压（165MB，重来一次要好几秒）
            val extra = File(root, "lexicon-extra.txt")
            if (!extra.exists()) {
                context.assets.open("$ASSET_ROOT/lexicon-extra.txt").use { input ->
                    extra.outputStream().use { out -> input.copyTo(out, 1 shl 16) }
                }
            }
            return root
        }
        root.deleteRecursively()
        root.mkdirs()
        val t0 = System.currentTimeMillis()
        val want =
            listOf(
                "model.int8.onnx",
                "voices.bin",
                "tokens.txt",
                "lexicon-extra.txt",
                "lexicon-us-en.txt",
                "lexicon-gb-en.txt",
            )
        for (name in want) {
            context.assets.open("$ASSET_ROOT/$name").use { input ->
                File(root, name).outputStream().use { out -> input.copyTo(out, 1 shl 16) }
            }
        }
        // espeak-ng-data 是目录树，得递归遍历（asset 目录不能直接 open）
        copyAssetTree(context, "$ASSET_ROOT/espeak-ng-data", File(root, "espeak-ng-data"))
        marker.writeText(ASSET_VERSION)
        Log.i(KOKORO_TAG, "assets extracted in ${System.currentTimeMillis() - t0}ms -> ${root.absolutePath}")
        return root
    }

    private fun copyAssetTree(
        context: Context,
        assetPath: String,
        dest: File,
    ) {
        val children = context.assets.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            dest.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                dest.outputStream().use { out -> input.copyTo(out, 1 shl 16) }
            }
            return
        }
        dest.mkdirs()
        for (child in children) copyAssetTree(context, "$assetPath/$child", File(dest, child))
    }

    /** 简单地跟随系统音量：AudioTrack 默认就吃媒体音量，这里什么都不做，留个说明 */
    @Suppress("unused")
    private fun audioManagerOf(context: Context) = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
}
