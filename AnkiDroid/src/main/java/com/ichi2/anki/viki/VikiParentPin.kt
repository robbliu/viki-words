// Viki Words：家长密码的存取（密码 / 位数 / 3 个密保问题与答案）。
//
// 口径（2026-12-09 用户定）：
// - 密码只收纯数字，4 位或 6 位；设置时自选位数，验证时按已存位数出格子。
// - 密保问题固定 3 个（参考 Windows 的「安全问题」列表），答题找回后可以重设密码。
// - 这些 key 都不进备份（本机门禁，跨机无效），见 VikiBackup.SKIP_KEYS。

package com.ichi2.anki.viki

import android.content.Context
import androidx.preference.PreferenceManager

object VikiParentPin {
    const val KEY_PIN = "viki_parent_pin"
    private const val KEY_LEN = "viki_parent_pin_len"
    private const val KEY_Q = "viki_parent_q"
    private const val KEY_A = "viki_parent_a"
    private const val SEP = "\u0001"

    /** 可选位数：4 / 6 */
    val LENGTHS = listOf(4, 6)

    /** Windows「安全问题」风格的可选问题 */
    val QUESTION_BANK =
        listOf(
            "你童年时最好的朋友叫什么名字？",
            "你上学的第一天发生了什么难忘的事？",
            "你小时候最喜欢的玩具是什么？",
            "你最喜欢的一位老师姓什么？",
            "你第一次独自出门是去了哪里？",
            "你小时候家里的宠物叫什么名字？",
            "你最喜欢的一部动画片是什么？",
        )

    private fun prefs(ctx: Context) = PreferenceManager.getDefaultSharedPreferences(ctx)

    fun pin(ctx: Context): String? = prefs(ctx).getString(KEY_PIN, null)?.takeIf { it.isNotBlank() }

    fun hasPin(ctx: Context): Boolean = pin(ctx) != null

    /** 已存密码的位数（老数据只有 4 位、没写长度时按长度推） */
    fun length(ctx: Context): Int {
        val stored = prefs(ctx).getInt(KEY_LEN, 0)
        if (stored in LENGTHS) return stored
        return pin(ctx)?.length?.takeIf { it in LENGTHS } ?: 4
    }

    fun setPin(
        ctx: Context,
        pin: String,
    ) {
        prefs(ctx)
            .edit()
            .putString(KEY_PIN, pin)
            .putInt(KEY_LEN, pin.length)
            .apply()
    }

    fun check(
        ctx: Context,
        input: String,
    ): Boolean = pin(ctx)?.let { it == input } ?: false

    /** 三个密保问题（没设过返回空） */
    fun questions(ctx: Context): List<String> =
        prefs(ctx)
            .getString(KEY_Q, null)
            ?.split(SEP)
            ?.filter { it.isNotBlank() }
            .orEmpty()

    fun setSecurity(
        ctx: Context,
        questions: List<String>,
        answers: List<String>,
    ) {
        prefs(ctx)
            .edit()
            .putString(KEY_Q, questions.joinToString(SEP))
            .putString(KEY_A, answers.map(::norm).joinToString(SEP))
            .apply()
    }

    fun hasSecurity(ctx: Context): Boolean = questions(ctx).size == 3 && prefs(ctx).getString(KEY_A, null)?.isNotBlank() == true

    /** 三道题全对才算找回成功（答案忽略大小写与首尾空格） */
    fun checkAnswers(
        ctx: Context,
        inputs: List<String>,
    ): Boolean {
        val stored =
            prefs(ctx)
                .getString(KEY_A, null)
                ?.split(SEP)
                ?.filter { it.isNotBlank() }
                .orEmpty()
        if (stored.size != 3 || inputs.size != 3) return false
        return inputs.indices.all { norm(inputs[it]) == stored[it] }
    }

    private fun norm(s: String): String = s.trim().lowercase().replace(" ", "")
}
