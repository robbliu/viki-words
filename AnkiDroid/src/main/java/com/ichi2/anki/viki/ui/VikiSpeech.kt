// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：小测里的英文发音。
// 读音顺序：先播内置神经音色 mp3（美/英可选，默认美音）→ 没有再退回系统 TTS（小米语音优先）。
// 设置页「音效开关」只控制**自动发声**：关掉后进题不自动读，但用户主动点喇叭照样出声。
package com.ichi2.anki.viki.ui

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.SoundPool
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeech.OnInitListener
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.preference.PreferenceManager
import org.json.JSONObject
import java.util.Collections
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

private const val SOUND_KEY = "viki_sound_enabled"
private const val ACCENT_KEY = "viki_voice_accent"
private const val RATE_KEY = "viki_speech_rate"
private const val TAG = "VikiSpeech"

/** 音节朗读序列的 TTS 语句 id：念完音节后回读整词 */
private const val SEQ_UTTERANCE = "viki-syllable-seq"

/** 音节片段之间的静默间隔（毫秒），太紧凑会糊成一串；2026-12-10 用户要求间隔翻倍：90 -> 180 */
private const val SYLLABLE_GAP_MS = 180L

/**
 * 「整词 → 音节」「音节 → 回读整词」两个接缝的静默（毫秒）。
 * 2026-12-10 用户要求三遍之间留气口，取和音节间隔同档的 180ms。
 */
private const val SEQUENCE_GAP_MS = 180L

/**
 * 把 `Mon-day` 拆成 [Mon, day]。
 * 只有「含连字符、去掉连字符后与单词完全一致」才认，避免音节表和词对不上时错位。
 */
internal fun splitSyllableChunks(
    word: String,
    syllable: String,
): List<String> {
    if (!syllable.contains('-')) return emptyList()
    val parts = syllable.split('-').filter { it.isNotBlank() }
    if (parts.size < 2) return emptyList()
    if (!parts.joinToString("").equals(word, ignoreCase = true)) return emptyList()
    return parts
}

internal const val DEFAULT_ACCENT = "us"
internal const val DEFAULT_RATE = "1.0"

/**
 * 整句（例句）在读时的基准速度：长句比单词更容易听不清，压到 0.85。
 * 最终速度 = 这个基准 x 设置页「播放速度」，设置页仍然是唯一的总开关。
 * 2026-12-07：用户反馈句子比单词快、也比单词小声，基准 0.9 -> 0.85，并在 Kokoro 侧做峰值归一化。
 * 2026-12-10：用户再压一档，整句（含回退系统 TTS）统一 rate() x 0.80。
 */
internal const val SENTENCE_BASE_RATE = 0.80f

/** 依次尝试的引擎：小米语音（自带英文）→ 其他已装引擎 → 系统默认。null = 系统默认 */
private val ENGINES = listOf("com.xiaomi.mibrain.speech", "com.google.android.tts", null)

/** 中文发音的候选 locale：释义、中文选项都走这三个里的第一个可用项 */
private val ZH_LOCALES = listOf(Locale.SIMPLIFIED_CHINESE, Locale.CHINA, Locale.CHINESE)

/** 文本里只要出现汉字，就进中文通道（中文引擎），不走内置神经音频 */
internal fun isCjkText(text: String): Boolean = text.any { it in '\u4e00'..'\u9fff' }

/**
 * 省略号在英文朗读里只是占位符，不能原样交给语音引擎（可能被读成 dot dot dot、漏读或吞词）。
 * 统一换成英文逗号 `, ` 留一口气：`as ... as` → `as, as`、`try ... on` → `try, on`；
 * 落在句尾的省略号（`be interested in ...`）直接收掉逗号，避免句尾多一截空白。
 */
private val ELLIPSIS_RE = Regex("\\.{3,}|…+")
private val SPACE_BEFORE_PUNCT_RE = Regex("\\s+([,.;:!?])")
private val COMMA_BEFORE_PUNCT_RE = Regex(",\\s*(?=[.!?;:])")
private val COMMA_RUN_RE = Regex("(?:\\s*,\\s*){2,}")
private val MULTI_SPACE_RE = Regex("\\s+")

private fun ellipsisSpeechText(raw: String): String {
    if (!raw.contains("...") && !raw.contains('…')) return raw
    return raw
        .replace(ELLIPSIS_RE, ", ")
        .replace(SPACE_BEFORE_PUNCT_RE) { it.groupValues[1] }
        .replace(COMMA_BEFORE_PUNCT_RE, "")
        .replace(COMMA_RUN_RE, ", ")
        .replace(MULTI_SPACE_RE, " ")
        .trim()
        .trim(',', ' ')
}

/**
 * 交给语音引擎朗读前的文本归一化。
 * 并列写法 `a/an` 直接喂给 TTS 时，斜杠既不停顿也读不稳，两段会被连读成一团；
 * 这里把 `/` 换成英文逗号 `, `，让前后两段之间留出气口（实测美音约 0.15s、英音约 0.30s）。
 * 注意：内置音频查找仍用原始词（manifest 的 key 就是 `a/an`），只有引擎合成/朗读文本走这里。
 */
internal fun speechText(raw: String): String = ellipsisSpeechText(raw).replace("/", ", ")

/**
 * 整句（例句 / 搭配 / 释义）朗读前的归一化。
 * 真并列同义词（如 `film/movie`、`shop/store`、`ill/sick`、`on/upon`、`if/though`）两边都是真词，
 * 斜杠会被连读或读成 slash，这里同样把 `/` 换成逗号留气口。
 * 词典占位组合（`sb./sth.`、`somebody/something` 等）两边都是占位词，保留原样不拆。
 */
private val SENTENCE_PLACEHOLDERS =
    listOf(
        "sb./sth.",
        "sth./sb.",
        "somebody/something",
        "something/somebody",
        "somebody/yourself",
    )

internal fun sentenceSpeechText(raw: String): String {
    var out = raw
    val guards = mutableListOf<String>()
    for (ph in SENTENCE_PLACEHOLDERS) {
        if (ph in out) {
            val guard = "\u0000${guards.size}\u0000"
            guards.add(ph)
            out = out.replace(ph, guard)
        }
    }
    out = ellipsisSpeechText(out).replace("/", ", ")
    guards.forEachIndexed { i, ph -> out = out.replace("\u0000$i\u0000", ph) }
    return out
}

/** 优先美音 / 优先英音时的候选顺序，最后一个兜底 */
private fun localeOrder(accent: String): List<Locale> =
    if (accent == "uk") listOf(Locale.UK, Locale.US, Locale.ENGLISH) else listOf(Locale.US, Locale.UK, Locale.ENGLISH)

class VikiSpeaker(
    context: Context,
) {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var ready = false
    private var closed = false

    /**
     * 每次「开口 / 停播」都换一代。所有延迟回调、合成完成回调、播放器 completion 都带代次回来，
     * 代次不是当前代就直接丢弃——切页后旧题的整词/音节连播不能再接着响。
     */
    private val generationSeq = AtomicLong(0L)

    @Volatile
    private var generation = 0L

    /** 绑定时挑中的英文 locale：中文读完后要把引擎语言切回来 */
    private var enLocale: Locale? = null
    private var pending: Triple<String, Boolean, Float>? = null

    /** 音节序列念完后要回读的词 */
    private var seqReplayWord: String? = null
    private var seqUtterance: String? = null
    private var engineIndex = -1

    /** 内置引擎当前正在播的那段 PCM（换句/停播时先 release，避免和 MediaPlayer 叠音） */
    private var kokoroTrack: AudioTrack? = null

    /** 内置引擎请求序号：后点的喇叭会顶掉还在合成中的前一句 */
    private var kokoroSeq = 0

    /** 整句合成结果的小缓存：同一句反复点喇叭不用再推理 */
    private val kokoroCache = object : LruCache<String, FloatArray>(12) {}

    init {
        liveSpeakers.add(this)
        bind(0)
        // 空闲时预热内置引擎：首次要解压模型（约 165MB）并建会话，别把这份等待留给第一次点喇叭
        VikiKokoro.worker.execute { VikiKokoro.prepare(appContext) }
    }

    private companion object {
        /** 还在用的 VikiSpeaker。学习页、跟读页各 new 一个，所以「开口」必须在全局层面互相礼让 */
        val liveSpeakers = CopyOnWriteArrayList<VikiSpeaker>()
        val audioLock = Any()
    }

    /**
     * 开始一段新朗读：先让其它 VikiSpeaker（别的页面/跟读页自己的 speaker）和本实例的旧声音全部静音。
     * 必须在主线程调用（现有调用方都在 Compose 点击/Effect 里）。
     */
    private fun beginPlayback(): Long =
        synchronized(audioLock) {
            val gen = nextGeneration()
            liveSpeakers.forEach { if (it !== this) it.stopLocal() }
            stopLocalChannels()
            gen
        }

    @Suppress("DEPRECATION")
    private fun bind(index: Int) {
        engineIndex = index
        val engine = ENGINES.getOrNull(index)
        val accent = accent()
        Log.i(TAG, "bind engine=${engine ?: "default"} accent=$accent")
        tts =
            TextToSpeech(
                appContext,
                OnInitListener { status ->
                    if (closed) return@OnInitListener
                    if (status != TextToSpeech.SUCCESS) {
                        Log.w(TAG, "init failed status=$status engine=${engine ?: "default"}")
                        nextEngine()
                        return@OnInitListener
                    }
                    val available = pickLocale()
                    if (available == null) {
                        Log.w(TAG, "no english locale on engine=${engine ?: "default"}")
                        nextEngine()
                        return@OnInitListener
                    }
                    ready = true
                    enLocale = available
                    tts?.language = available
                    // 音节序列念完后要回读整词，靠这个回调串起来。
                    // 这个编译目标里的 TextToSpeech 桩没有该方法（直接调用编译不过），只能反射挂，
                    // 挂不上就静默降级：音节念完后不再回读整词。
                    tts?.let { engineTts ->
                        runCatching {
                            val listener =
                                object : UtteranceProgressListener() {
                                    @Deprecated("Deprecated in Java")
                                    override fun onStart(utteranceId: String?) = Unit

                                    @Deprecated("Deprecated in Java")
                                    override fun onDone(utteranceId: String?) {
                                        if (utteranceId == null || utteranceId != seqUtterance) return
                                        val word = seqReplayWord ?: return
                                        seqReplayWord = null
                                        seqUtterance = null
                                        val gen = generation
                                        Log.i(TAG, "syllable seq done, replay '$word'")
                                        // 音节念完再回读一遍整词（用内置音频，没音频走 TTS）；先留一口气
                                        mainHandler.postDelayed(
                                            {
                                                if (gen == generation) speak(word, force = true)
                                            },
                                            SEQUENCE_GAP_MS,
                                        )
                                    }

                                    @Deprecated("Deprecated in Java")
                                    override fun onError(utteranceId: String?) {
                                        if (utteranceId == seqUtterance) {
                                            seqReplayWord = null
                                            seqUtterance = null
                                        }
                                    }
                                }
                            val m =
                                TextToSpeech::class
                                    .java
                                    .getMethod("setUtteranceProgressListener", UtteranceProgressListener::class.java)
                            m.invoke(engineTts, listener)
                        }.onFailure { Log.w(TAG, "hook utterance listener failed: " + it.message) }
                    }
                    tts?.setSpeechRate(rate())
                    Log.i(TAG, "ready engine=${engine ?: "default"} locale=$available rate=${rate()}")
                    pending?.let { (text, force, base) ->
                        pending = null
                        speak(text, force, base)
                    }
                },
                engine,
            )
    }

    /** 返回该引擎可用的英文 locale（按当前音色偏好排序），都没有就 null。 */
    private fun pickLocale(): Locale? {
        val engine = tts ?: return null
        return localeOrder(accent()).firstOrNull {
            runCatching { engine.isLanguageAvailable(it) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false)
        }
    }

    private fun nextEngine() {
        if (closed) return
        ready = false
        runCatching { tts?.shutdown() }
        tts = null
        if (engineIndex + 1 < ENGINES.size) {
            bind(engineIndex + 1)
        } else {
            Log.w(TAG, "all engines failed, stay silent")
        }
    }

    /**
     * 读一段英文。
     * @param force true = 用户主动点了喇叭，忽略「音效开关」；false = 自动发声，受开关控制
     * @param baseRate 这一段的基础倍速（整句读时传 [SENTENCE_BASE_RATE]），会再乘上设置页的播放速度
     */
    @Suppress("DEPRECATION")
    fun speak(
        text: String,
        force: Boolean = false,
        baseRate: Float = 1.0f,
    ) {
        if (text.isBlank() || closed) return
        if (!force && !autoSoundEnabled()) {
            Log.i(TAG, "auto sound off, skip '$text'")
            return
        }
        val gen = beginPlayback()
        // 汉字走中文引擎：内置神经音频只有英文，拿去念中文只会读成拼音腔
        if (isCjkText(text)) {
            speakZhInternal(text, force, baseRate, gen)
            return
        }
        val effective = effectiveRate(baseRate)
        // 先播内置音频（统一神经音色、不依赖机型 TTS 引擎），没有再退回 TTS
        if (playBundled(text, accent(), effective)) return
        // 兜底引擎朗读用归一化文本（a/an → a, an）；内置音频查找仍用原始 text
        val say = speechText(text)
        val engine = tts
        if (engine == null || !ready) {
            pending = Triple(text, force, baseRate)
            Log.i(TAG, "not ready, pending '$text'")
            return
        }
        // 上一句可能是中文，读英文前把引擎语言切回来
        runCatching {
            val want = enLocale
            if (want != null && engine.language != want) engine.language = want
        }
        runCatching { engine.setSpeechRate(effective) }
        val result = engine.speak(say, TextToSpeech.QUEUE_FLUSH, null, "viki-${gen}-${text.hashCode()}")
        Log.i(TAG, "speak '$say' result=$result rate=$effective gen=$gen")
    }

    /**
     * 拼写键盘的字母念名。
     *
     * 以前这里直接走 TTS（一次一个字母，QUEUE_FLUSH），手一快就排不上队——用户反馈「按快了发音跟不上」。
     * 现在 26 个字母的念名音频随包内置（assets/audio/letters/a..z.mp3），用 SoundPool 预载并发播放：
     * 连按不同字母可以叠着出声，不再等上一句念完。音频缺失 / 加载失败才退回 TTS。
     */
    fun speakLetter(
        letter: String,
        force: Boolean = true,
    ) {
        val key = letter.trim().lowercase()
        if (key.isEmpty() || closed) return
        if (!force && !autoSoundEnabled()) return
        val pool = letterPool
        val id = letterIds[key]
        if (pool != null && id != null && id > 0) {
            // 打字时字母可以连着叠，但上一页残留的整词/整句朗读必须先掐掉；
            // 其它页面自己的 speaker 也要一起静音（新开口礼让）
            synchronized(audioLock) {
                liveSpeakers.forEach { if (it !== this) it.stopLocal() }
                stopLocalSpeechOnly()
                generationSeq.incrementAndGet().also { generation = it }
            }
            val streamId = pool.play(id, 1f, 1f, 1, 0, 1f)
            if (streamId > 0) activeLetterStreams.add(streamId)
            Log.i(TAG, "letter '$key' pooled stream=$streamId")
            return
        }
        speak(key, force = true)
    }

    /** 字母念名音频池：首次用时才建，26 个 mp3 一次预载（每个约 10KB） */
    private val letterPool: SoundPool? by lazy {
        runCatching {
            val pool =
                SoundPool
                    .Builder()
                    .setMaxStreams(4)
                    .setAudioAttributes(
                        android.media.AudioAttributes
                            .Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    ).build()
            val ids = HashMap<String, Int>(32)
            ('a'..'z').forEach { c ->
                runCatching {
                    appContext.assets.openFd("audio/letters/$c.mp3").use { fd ->
                        ids[c.toString()] = pool.load(fd, 1)
                    }
                }
            }
            letterIds = ids
            letterPoolRef = pool
            Log.i(TAG, "letter pool loaded ${ids.size}/26")
            pool
        }.getOrElse {
            Log.w(TAG, "letter pool failed: ${it.message}")
            null
        }
    }

    private var letterIds: Map<String, Int> = emptyMap()
    private var letterPoolRef: SoundPool? = null
    private val activeLetterStreams: MutableSet<Int> = Collections.synchronizedSet(mutableSetOf())

    /** 停掉 SoundPool 里还在响的字母念名；没有建过池子就不碰，避免停播时反把池子初始化出来 */
    private fun stopLetterStreams() {
        val pool = letterPoolRef
        if (pool != null) {
            synchronized(activeLetterStreams) {
                activeLetterStreams.forEach { streamId -> runCatching { pool.stop(streamId) } }
                activeLetterStreams.clear()
            }
        }
    }

    /**
     * 读中文（释义 / 中文选项 / 中文题面）。
     *
     * 走系统中文 TTS：内置神经音频只有英文音色，拿英文音色念汉字出来是拼音腔。
     * 引擎没有中文包时不硬读，只打日志——孩子点喇叭没反应，总比读出一串怪音节好。
     */
    @Suppress("DEPRECATION")
    fun speakZh(
        text: String,
        force: Boolean = false,
        baseRate: Float = 1.0f,
    ) {
        if (text.isBlank() || closed) return
        if (!force && !autoSoundEnabled()) {
            Log.i(TAG, "auto sound off, skip zh '$text'")
            return
        }
        speakZhInternal(text, force, baseRate, beginPlayback())
    }

    @Suppress("DEPRECATION")
    private fun speakZhInternal(
        text: String,
        force: Boolean,
        baseRate: Float,
        gen: Long,
    ) {
        val engine = tts
        if (engine == null || !ready) {
            pending = Triple(text, force, baseRate)
            Log.i(TAG, "zh not ready, pending '$text'")
            return
        }
        val zh =
            ZH_LOCALES.firstOrNull {
                runCatching { engine.isLanguageAvailable(it) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false)
            }
        if (zh == null) {
            Log.w(TAG, "no chinese locale on engine=${ENGINES.getOrNull(engineIndex) ?: "default"}")
            return
        }
        runCatching { engine.language = zh }
        // 中文语速单独收一点：系统中文引擎 1.0 偏快，一年级听不清
        runCatching { engine.setSpeechRate((rate() * baseRate * 0.9f).coerceIn(0.4f, 1.4f)) }
        // 2026-12-10：百度 TTS 念「名词 银行；岸」会在全角分号处收尾，后半截「岸」被吞掉
        // （logcat: speak zh '名词 银行；岸' result=0 locale=zh_CN，文本是完整的，丢在引擎里）。
        // 改成按「；」切成几句、用 QUEUE_ADD 顺次排进队列，最后一段才一定念得出来。
        val clauses =
            text
                .split('；', ';')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .ifEmpty { listOf(text.trim()) }
        clauses.forEachIndexed { i, c ->
            val queue = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val result = engine.speak(c, queue, null, "viki-zh-$gen-${c.hashCode()}")
            Log.i(TAG, "speak zh [$i/${clauses.size}] '$c' result=$result locale=$zh")
        }
    }

    /**
     * 整句朗读：优先 App 内置 Kokoro 引擎（与词音同源，af_heart / bf_emma），
     * 速度和「0.9 基准 × 设置页倍速」一样，但交给模型参数，不再靠系统 TTS 变速。
     * 引擎初始化失败 / 合成失败时回退系统 TTS。
     */
    fun speakSentence(text: String) {
        if (text.isBlank() || closed) return
        val gen = beginPlayback()
        val say = sentenceSpeechText(text)
        val speed = effectiveRate(SENTENCE_BASE_RATE)
        if (!VikiKokoro.isBroken()) VikiKokoro.prewarmRoute(appContext)
        if (speakByKokoro(say, speed, gen)) return
        speak(say, force = true, baseRate = SENTENCE_BASE_RATE)
    }

    /**
     * 预合成整句：进卡时就把这句交给内置引擎算好放进缓存，点喇叭直接出声。
     * 真机实测 RTF≈1.35（3.5 秒的句子要算 4.7 秒），不预取的话用户点完要干等 5 秒。
     */
    fun prefetchSentence(text: String) {
        if (text.isBlank() || VikiKokoro.isBroken()) return
        val say = sentenceSpeechText(text)
        val speed = effectiveRate(SENTENCE_BASE_RATE)
        val sid = kokoroSid(accent())
        val key = "$sid|${(speed * 100).toInt()}|$say"
        if (kokoroCache.get(key) != null) return
        VikiKokoro.worker.execute {
            if (!VikiKokoro.isReady()) VikiKokoro.prepare(appContext)
            if (!VikiKokoro.isReady() || kokoroCache.get(key) != null) return@execute
            val samples = VikiKokoro.synthesize(appContext, say, sid, speed) ?: return@execute
            if (samples.isNotEmpty()) kokoroCache.put(key, samples)
            Log.i(TAG, "prefetch done '${say.take(24)}' cached=${kokoroCache.get(key) != null}")
        }
    }

    /** 内置引擎合成 + 播放；返回 false 表示要回退系统 TTS */
    private fun speakByKokoro(
        text: String,
        speed: Float,
        gen: Long,
    ): Boolean {
        if (VikiKokoro.isBroken()) return false
        // 首次进 App 时引擎还在解压/加载（165MB，几秒级）。以前这里直接降级成系统 TTS，
        // 结果就是「同一句话第一次听是机器音、还吞词」（小米英文 TTS 尤其明显）。
        // 现在改成：先催一把加载，等最多 2.5 秒；等到了就用内置引擎，等不到才降级。
        val needWait = !VikiKokoro.isReady()
        if (needWait) VikiKokoro.worker.execute { VikiKokoro.prepare(appContext) }
        val sid = kokoroSid(accent())
        val key = "$sid|${(speed * 100).toInt()}|$text"
        // 连点几个喇叭 / 切页时，合成是排队的；合成回来的旧请求不该再抢着播
        val seq = ++kokoroSeq
        VikiKokoro.worker.execute {
            if (needWait) {
                val deadline = System.currentTimeMillis() + 2500
                while (!VikiKokoro.isReady() && !VikiKokoro.isBroken() && System.currentTimeMillis() < deadline) {
                    Thread.sleep(50)
                }
                Log.i(TAG, "waited for kokoro ready=${VikiKokoro.isReady()} '${text.take(24)}'")
            }
            val samples =
                kokoroCache.get(key)
                    ?: VikiKokoro.synthesize(appContext, text, sid, speed)?.also { kokoroCache.put(key, it) }
            if (samples != null && samples.isNotEmpty()) dumpDebugWav(samples, text)
            mainHandler.post {
                if (closed || seq != kokoroSeq || gen != generation) {
                    Log.i(TAG, "stale kokoro result dropped '${text.take(24)}' gen=$gen cur=$generation")
                    return@post
                }
                if (samples != null && samples.isNotEmpty()) {
                    stopKokoro()
                    kokoroTrack = VikiKokoro.play(samples, appContext)
                    Log.i(TAG, "sentence via kokoro '${text.take(24)}' speed=$speed sid=$sid gen=$gen")
                } else {
                    Log.w(TAG, "kokoro unavailable, fallback tts '${text.take(24)}'")
                    speak(text, force = true, baseRate = SENTENCE_BASE_RATE)
                }
            }
        }
        return true
    }

    /**
     * 调试用：把最近一次合成结果落成 wav（`files/tts/last_sentence.wav`）+ 文本，
     * 方便把「设备上实际听到的」和本地复现的逐样本对账。命中缓存时也会落盘。
     */
    private fun dumpDebugWav(
        samples: FloatArray,
        text: String,
    ) {
        runCatching {
            val dir = java.io.File(appContext.filesDir, "tts").apply { mkdirs() }
            val f = java.io.File(dir, "last_sentence.wav")
            java.io.DataOutputStream(java.io.BufferedOutputStream(f.outputStream())).use { out ->
                val dataLen = samples.size * 2

                fun le32(v: Int) {
                    out.write(v and 0xFF)
                    out.write((v shr 8) and 0xFF)
                    out.write((v shr 16) and 0xFF)
                    out.write((v shr 24) and 0xFF)
                }

                fun le16(v: Int) {
                    out.write(v and 0xFF)
                    out.write((v shr 8) and 0xFF)
                }
                out.writeBytes("RIFF")
                le32(36 + dataLen)
                out.writeBytes("WAVEfmt ")
                le32(16)
                le16(1)
                le16(1)
                le32(VikiKokoro.SAMPLE_RATE)
                le32(VikiKokoro.SAMPLE_RATE * 2)
                le16(2)
                le16(16)
                out.writeBytes("data")
                le32(dataLen)
                samples.forEach { s -> le16((s.coerceIn(-1f, 1f) * 32767f).toInt()) }
            }
            java.io.File(dir, "last_sentence.txt").writeText(text)
            Log.i(TAG, "dump wav '${text.take(40)}' samples=${samples.size}")
        }
    }

    /** 停掉内置引擎正在播的 PCM */
    private fun stopKokoro() {
        val track = kokoroTrack ?: return
        kokoroTrack = null
        runCatching {
            runCatching { track.pause() }
            runCatching { track.flush() }
            runCatching { track.stop() }
            track.release()
        }
    }

    /**
     * 同一个词连着读 N 遍（单音节词用这个补节奏）。
     * 有内置音频就按「播完一遍再播下一遍」串起来，没有就交给 TTS 用逗号连成一句。
     */
    private fun playRepeated(
        word: String,
        times: Int,
        gen: Long = generation,
    ) {
        if (times <= 0 || gen != generation) return
        // 先标记为「不自动」，免得整词播放被当成一次新的自动朗读再触发别的逻辑
        val r = rate()
        val ok =
            playBundled(
                word,
                accent(),
                r,
                onDone = { if (gen == generation) playRepeated(word, times - 1, gen) },
            )
        if (ok) {
            Log.i(TAG, "repeat '$word' ${times}x gen=$gen")
            return
        }
        val engine = tts
        if (engine == null || !ready) {
            speak(word)
            return
        }
        runCatching { engine.setSpeechRate(r) }
        val line = List(times) { speechText(word) }.joinToString(", ")
        engine.speak(line, TextToSpeech.QUEUE_FLUSH, null, "viki-repeat-$gen")
        Log.i(TAG, "repeat via tts '$line' x$r")
    }

    /**
     * 学习卡进卡时的完整朗读：整词一遍 → 逐个音节 → 再整词一遍（参考万词王的跟读节奏）。
     * 音节用 TTS 念（内置音频只有整词）；音节念完由 TTS 回调再回读整词。
     * 词没有可拆音节时退化成原来的整词朗读。
     */
    fun speakWordThenSyllables(
        word: String,
        syllable: String,
        force: Boolean = false,
    ) {
        if (word.isBlank() || closed) return
        if (!force && !autoSoundEnabled()) {
            Log.i(TAG, "auto sound off, skip seq '$word'")
            return
        }
        // 短语/句子（含空格或连字符等非字母符号）只读整条，不切音节：
        // 否则像 "I'm hungry" 会被拆成 "I'm hun" / "gry"，TTS 把非词片段按字母念出来。
        val isSingleWord =
            word.isNotBlank() &&
                word.all { it.isLetter() || it == '\'' || it == '’' }
        if (!isSingleWord) {
            speak(word, force)
            return
        }
        val gen = beginPlayback()
        val chunks = splitSyllableChunks(word, syllable)
        if (chunks.size < 2) {
            // 没有音节可拆：单个单词读三遍补上跟读节奏
            playRepeated(word, 3, gen)
            return
        }
        val r = rate()
        val sayChunks = {
            if (gen != generation) {
                Unit
            } else {
                // 优先：音节片段也有内置神经音色音频，逐块串起来播，末尾回读整词
                if (playSyllableChain(word, chunks, 0, r, gen) {
                        if (gen == generation) {
                            // 音节念完先留一口气，再回读整词
                            mainHandler.postDelayed(
                                { if (gen == generation) speak(word, force = true) },
                                SEQUENCE_GAP_MS,
                            )
                        }
                    }
                ) {
                    Log.i(TAG, "say syllables bundled '${chunks.joinToString("-")}' x$r gen=$gen")
                } else {
                    val engine = tts
                    if (engine == null || !ready) {
                        if (gen == generation) speak(word, force)
                    } else {
                        seqReplayWord = word
                        seqUtterance = "$SEQ_UTTERANCE-$gen"
                        runCatching { engine.setSpeechRate(r) }
                        // 音节之间用逗号制造停顿，连读成一句，避免逐块排队抖动
                        val line = chunks.joinToString(", ")
                        val result = engine.speak(line, TextToSpeech.QUEUE_FLUSH, null, seqUtterance)
                        Log.i(TAG, "say syllables tts '$line' result=$result x$r gen=$gen")
                        if (result != TextToSpeech.SUCCESS) {
                            seqReplayWord = null
                            seqUtterance = null
                            speak(word, force = true)
                        }
                    }
                }
                Unit
            }
        }
        // 有内置音频先播整词，音频播完接音节；没有就直接音节→回读整词
        // 整词播的这 1 秒里顺手把前两块音节 prepare 好，音节序列起播不用再等解码
        prewarmChunks(word, chunks, r)
        if (!playBundledByDuration(word, accent(), r, gen, sayChunks)) {
            sayChunks()
        }
    }

    /**
     * 播内置整词并按「音频时长」而不是 completion 回调来衔接下一段。
     * 这台机器上 MediaPlayer 的 completion 回调会比真实播完晚 ~0.6s，用它串音节会多出一截空白。
     */
    private fun playBundledByDuration(
        text: String,
        accent: String,
        rate: Float,
        gen: Long,
        onDone: () -> Unit,
    ): Boolean {
        if (gen != generation) return true
        val pair =
            bundled[text]
                ?: bundled.entries
                    .firstOrNull { it.key.equals(text, ignoreCase = true) }
                    ?.value
                ?: return false
        val path =
            if (accent == "uk") {
                pair.second ?: pair.first
            } else {
                pair.first ?: pair.second
            } ?: return false
        if (!playAudio(path, text, rate)) return false
        val mp = player
        val duration = mp?.duration?.takeIf { it > 0 }
        if (duration != null) {
            // 整词播完留 SEQUENCE_GAP_MS 再接音节（2026-12-10 用户要求三遍之间留气口）
            mainHandler.postDelayed(
                { if (gen == generation) onDone() },
                duration.toLong() + SEQUENCE_GAP_MS,
            )
        } else {
            mp?.setOnCompletionListener { done ->
                done.setOnCompletionListener(null)
                if (gen == generation) onDone()
            }
        }
        return true
    }

    /** 预加载前两块音节片段（双缓冲的两个槽位），失败不影响后续走 TTS */
    private fun prewarmChunks(
        word: String,
        chunks: List<String>,
        rate: Float,
    ) {
        if (chunks.isEmpty()) return
        runCatching {
            val paths = syllablePathsOf(word)
            if (paths != null) {
                paths.take(2).forEachIndexed { slot, path -> slotPrepare(slot, path, rate) }
                return@runCatching
            }
            chunks.take(2).forEachIndexed { slot, chunk ->
                val path = bundledSyllables[chunk.lowercase(Locale.US)] ?: return@forEachIndexed
                slotPrepare(slot, path, rate)
            }
        }
    }

    /**
     * 内置音节音频：整词（小写）-> 按序号的音频路径列表。
     * 同一个拼写片段在不同词里读音不同（`re` 在 `record` 和 `rent`），所以键必须是「词 + 序号」，
     * 不能是片段字符串本身。
     */
    private val wordSyllables: Map<String, List<String>> by lazy { loadWordSyllables() }

    private fun loadWordSyllables(): Map<String, List<String>> =
        runCatching {
            val json =
                appContext.assets
                    .open("audio/manifest.json")
                    .bufferedReader()
                    .use { it.readText() }
            val o = JSONObject(json).optJSONObject("wordSyllables") ?: return@runCatching emptyMap()
            buildMap {
                o.keys().forEach { k ->
                    val arr = o.optJSONArray(k) ?: return@forEach
                    val list = ArrayList<String>(arr.length())
                    for (i in 0 until arr.length()) {
                        val p = arr.optString(i)
                        if (p.isNotBlank()) list.add(p)
                    }
                    if (list.isNotEmpty()) put(k.lowercase(Locale.US), list)
                }
            }
        }.getOrElse {
            Log.w(TAG, "word syllable manifest load failed: ${it.message}")
            emptyMap()
        }

    /** 取一个词的音节音频列表；没有就返回 null，调用方退回片段表或 TTS */
    private fun syllablePathsOf(word: String): List<String>? = wordSyllables[word.lowercase(Locale.US)]?.takeIf { it.isNotEmpty() }

    /**
     * 该词在包内实际存在的音节片段数；没有音频就返回 0。
     * UI 用它决定是否渲染音节胶囊：库里写了 `<x>-<y>` 不等于包里真有音频
     * （短语、缩写、单音节词只做整词，不切片段）。
     */
    fun syllableCount(word: String): Int = syllablePathsOf(word)?.size ?: 0

    /** 兼容旧包里按「片段字符串」存的音节音频（新的词表不再产出，仅作兜底） */
    private val bundledSyllables: Map<String, String> by lazy { loadSyllables() }

    private fun loadSyllables(): Map<String, String> =
        runCatching {
            val json =
                appContext.assets
                    .open("audio/manifest.json")
                    .bufferedReader()
                    .use { it.readText() }
            val o = JSONObject(json).optJSONObject("syllables") ?: return@runCatching emptyMap()
            buildMap {
                o.keys().forEach { k ->
                    val p = o.optString(k)
                    if (p.isNotBlank()) put(k.lowercase(Locale.US), p)
                }
            }
        }.getOrElse {
            Log.w(TAG, "syllable manifest load failed: ${it.message}")
            emptyMap()
        }

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    /**
     * 只读一个音节片段（如 `ing`）：优先内置片段音频，没片段音频再退回 TTS。
     * 用于「点哪个音节听哪个」，不触发整词跟读序列。
     */
    fun speakSyllable(
        chunk: String,
        word: String? = null,
        index: Int = -1,
        force: Boolean = true,
    ) {
        if (chunk.isBlank() || closed) return
        if (!force && !autoSoundEnabled()) return
        val gen = beginPlayback()
        // 优先「这个词的第 i 段」，保证和整词同一读音；旧的片段表只当兜底
        val path =
            word?.let { syllablePathsOf(it)?.getOrNull(index) }
                ?: bundledSyllables[chunk.lowercase(Locale.US)]
        if (path != null && playAudio(path, "syl:$chunk", rate())) return
        val engine = tts
        if (engine == null || !ready) {
            pending = Triple(chunk, force, 1.0f)
            Log.i(TAG, "not ready, pending syllable '$chunk'")
            return
        }
        runCatching { engine.setSpeechRate(rate()) }
        val result = engine.speak(chunk, TextToSpeech.QUEUE_FLUSH, null, "viki-syl-$gen-${chunk.hashCode()}")
        Log.i(TAG, "speak syllable '$chunk' result=$result")
    }

    /**
     * 逐块播音节片段音频，块间留 [SYLLABLE_GAP_MS] 静默，全部播完回调。
     * 只要有任何一块缺音频就返回 false，交给调用方走 TTS。
     */
    private fun playSyllableChain(
        word: String,
        chunks: List<String>,
        index: Int,
        rate: Float,
        gen: Long,
        onDone: () -> Unit,
    ): Boolean {
        if (gen != generation) return true
        // 优先按「词 + 序号」取这批音节音频；缺了再退回旧的片段表
        val paths =
            syllablePathsOf(word)
                ?: chunks.map { bundledSyllables[it.lowercase(Locale.US)] ?: return false }
        return playChain(paths, 0, rate, gen, onDone) { idx -> "syl:$word#$idx" }
    }

    private fun playChain(
        paths: List<String>,
        index: Int,
        rate: Float,
        gen: Long,
        onDone: () -> Unit,
        label: (Int) -> String,
    ): Boolean {
        if (gen != generation) return true
        if (index >= paths.size) {
            onDone()
            return true
        }
        return playSequential(paths, index, 0, rate, gen, onDone, label)
    }

    /** 双缓冲播放器：音节连播时轮换两台，当前块还在响就把下一块 prepare 好，省掉块间的解码准备空档 */
    private val slotPlayers = arrayOfNulls<MediaPlayer>(2)
    private val slotPath = arrayOfNulls<String>(2)

    private fun slotPrepare(
        slot: Int,
        path: String,
        rate: Float,
    ): MediaPlayer? =
        runCatching {
            val mp = slotPlayers[slot] ?: MediaPlayer().also { slotPlayers[slot] = it }
            if (slotPath[slot] == path) {
                // 同一段已经 prepare 过，倒回开头直接播
                mp.seekTo(0)
                return mp
            }
            val fd: AssetFileDescriptor = appContext.assets.openFd(path)
            mp.reset()
            slotPath[slot] = null
            fd.use { mp.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            mp.prepare()
            mp.applyRate(rate)
            slotPath[slot] = path
            mp
        }.getOrElse {
            Log.w(TAG, "slot prepare failed '$path': ${it.message}")
            null
        }

    private fun playSequential(
        paths: List<String>,
        index: Int,
        slot: Int,
        rate: Float,
        gen: Long,
        onDone: () -> Unit,
        label: (Int) -> String,
    ): Boolean {
        if (gen != generation) return true
        if (index >= paths.size) {
            onDone()
            return true
        }
        val mp = slotPrepare(slot, paths[index], rate) ?: return false
        // 趁这一块还在响，先把下一块准备好
        if (index + 1 < paths.size) slotPrepare(1 - slot, paths[index + 1], rate)
        mp.start()
        Log.i(TAG, "play bundled '${label(index)}' <- ${paths[index]} x$rate gen=$gen")
        // 按音频时长自己排下一块：等系统 completion 回调会多出 0.6s 左右的空档
        val duration = mp.duration.takeIf { it > 0 }
        if (duration != null) {
            mainHandler.postDelayed(
                {
                    if (gen != generation) return@postDelayed
                    if (index + 1 >= paths.size) {
                        onDone()
                    } else if (!playSequential(paths, index + 1, 1 - slot, rate, gen, onDone, label)) {
                        onDone()
                    }
                },
                duration.toLong() + SYLLABLE_GAP_MS,
            )
            return true
        }
        // 少数机型拿不到时长：退回「播完回调」的串法
        mp.setOnCompletionListener { done ->
            done.setOnCompletionListener(null)
            if (gen != generation) return@setOnCompletionListener
            if (index + 1 >= paths.size) {
                onDone()
            } else {
                mainHandler.postDelayed(
                    {
                        if (gen == generation) {
                            if (!playSequential(paths, index + 1, 1 - slot, rate, gen, onDone, label)) onDone()
                        }
                    },
                    SYLLABLE_GAP_MS,
                )
            }
        }
        return true
    }

    /** 内置音频：manifest 里 word -> us/uk 资源路径；按音色偏好取，缺失用另一版。 */
    private val bundled: Map<String, Pair<String?, String?>> by lazy { loadManifest() }

    private var player: MediaPlayer? = null

    private fun loadManifest(): Map<String, Pair<String?, String?>> =
        runCatching {
            val json =
                appContext.assets
                    .open("audio/manifest.json")
                    .bufferedReader()
                    .use { it.readText() }
            val items = JSONObject(json).optJSONObject("items") ?: return@runCatching emptyMap()
            buildMap {
                items.keys().forEach { word ->
                    val o = items.optJSONObject(word)
                    put(word, (o?.optString("us")?.ifBlank { null }) to (o?.optString("uk")?.ifBlank { null }))
                }
            }
        }.getOrElse {
            Log.w(TAG, "manifest load failed: ${it.message}")
            emptyMap()
        }

    private fun playBundled(
        text: String,
        accent: String,
        rate: Float,
        onDone: (() -> Unit)? = null,
    ): Boolean {
        val pair =
            bundled[text]
                ?: bundled.entries
                    .firstOrNull { it.key.equals(text, ignoreCase = true) }
                    ?.value
                ?: return false
        val path =
            if (accent == "uk") {
                pair.second ?: pair.first
            } else {
                pair.first ?: pair.second
            } ?: return false
        return playAudio(path, text, rate, onDone)
    }

    /**
     * 播一个 assets 下的音频文件；成功返回 true。
     * 复用同一个 MediaPlayer（reset 而不是 release 重建），音节连播时能省掉每次 0.6s 左右的音轨重建开销。
     */
    private fun playAudio(
        path: String,
        label: String,
        rate: Float,
        onDone: (() -> Unit)? = null,
    ): Boolean {
        val gen = generation
        val reuse =
            runCatching {
                val mp = player ?: MediaPlayer().also { player = it }
                val fd: AssetFileDescriptor = appContext.assets.openFd(path)
                mp.reset()
                fd.use { mp.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                mp.setOnCompletionListener { done ->
                    if (player === done) done.setOnCompletionListener(null)
                    if (gen == generation) onDone?.invoke()
                }
                mp.prepare()
                mp.applyRate(rate)
                mp.start()
            }.isSuccess
        if (reuse) {
            Log.i(TAG, "play bundled '$label' <- $path x$rate gen=$gen")
            return true
        }
        // 复用失败（个别机型 reset 后 setDataSource 会报错）：退回「每次新建」
        return runCatching {
            runCatching { player?.release() }
            player =
                MediaPlayer().apply {
                    val fd: AssetFileDescriptor = appContext.assets.openFd(path)
                    fd.use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                    setOnCompletionListener { done ->
                        if (player === done) player = null
                        if (gen == generation) onDone?.invoke()
                    }
                    prepare()
                    applyRate(rate)
                    start()
                }
            Log.i(TAG, "play bundled '$label' <- $path x$rate (fresh player) gen=$gen")
            true
        }.getOrElse {
            Log.w(TAG, "bundled play failed '$label': ${it.message}, fallback TTS")
            runCatching { player?.release() }
            player = null
            false
        }
    }

    /** 变速：Android 6 起支持；个别机型不支持就按原速播，不影响出声。 */
    private fun MediaPlayer.applyRate(rate: Float) {
        if (rate == 1.0f || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        runCatching { playbackParams = PlaybackParams().setSpeed(rate) }
            .onFailure { Log.w(TAG, "set speed failed: ${it.message}") }
    }

    private fun prefs() = PreferenceManager.getDefaultSharedPreferences(appContext)

    private fun autoSoundEnabled(): Boolean = prefs().getBoolean(SOUND_KEY, true)

    /** 音效开关状态：答对复读要不要出声，得先问这里，不能靠猜 */
    fun autoSoundOn(): Boolean = autoSoundEnabled()

    private fun accent(): String = prefs().getString(ACCENT_KEY, DEFAULT_ACCENT) ?: DEFAULT_ACCENT

    private fun rate(): Float {
        val raw = prefs().getString(RATE_KEY, DEFAULT_RATE) ?: DEFAULT_RATE
        return raw.toFloatOrNull()?.coerceIn(0.5f, 1.5f) ?: 1.0f
    }

    /** 设置页播放速度 × 基准倍速；下限留 0.3，避免 0.5 × 0.9 调得几乎听不清。 */
    private fun effectiveRate(baseRate: Float): Float = (rate() * baseRate).coerceIn(0.3f, 1.6f)

    /** 停掉本实例的朗读通道，但保留 SoundPool 里正在响的字母（打字连按字母时用） */
    private fun stopLocalSpeechOnly() {
        kokoroSeq++
        mainHandler.removeCallbacksAndMessages(null)
        seqReplayWord = null
        seqUtterance = null
        pending = null
        stopKokoro()
        runCatching { tts?.stop() }
        runCatching {
            player?.let { mp ->
                runCatching { mp.setOnCompletionListener(null) }
                runCatching { mp.stop() }
            }
        }
        slotPlayers.forEachIndexed { i, mp ->
            runCatching {
                mp?.setOnCompletionListener(null)
                mp?.stop()
            }
            slotPath[i] = null
        }
    }

    /** 停掉本实例的所有声音（含字母音） */
    private fun stopLocalChannels() {
        stopLocalSpeechOnly()
        stopLetterStreams()
    }

    private fun nextGeneration(): Long = generationSeq.incrementAndGet().also { generation = it }

    /** 停掉本实例所有声音并把代次推进：旧回调（延迟/合成/completion）全部作废 */
    private fun stopLocal() {
        synchronized(audioLock) {
            nextGeneration()
            stopLocalChannels()
        }
    }

    /**
     * 立刻中断当前所有朗读：TTS、内置 PCM、整词/音节 MediaPlayer、字母 SoundPool，
     * 以及排队中的回调和待播请求。只停本实例；新页面自己的 speaker 开口时会通过 [beginPlayback] 停掉别的实例。
     */
    fun stop() {
        if (closed) return
        stopLocal()
    }

    fun shutdown() {
        closed = true
        liveSpeakers.remove(this)
        stopLocal()
        ready = false
        runCatching { tts?.shutdown() }
        tts = null
        runCatching {
            player?.setOnCompletionListener(null)
            player?.release()
        }
        player = null
        slotPlayers.forEachIndexed { i, mp ->
            runCatching { mp?.release() }
            slotPlayers[i] = null
            slotPath[i] = null
        }
        letterPoolRef?.let { pool ->
            stopLetterStreams()
            runCatching { pool.release() }
        }
        letterPoolRef = null
    }
}

@Composable
fun rememberVikiSpeaker(): VikiSpeaker {
    val ctx = LocalContext.current
    val speaker = remember { VikiSpeaker(ctx) }
    DisposableEffect(speaker) { onDispose { speaker.shutdown() } }
    return speaker
}
