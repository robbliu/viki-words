// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：把「设置页」的三档预设 + 每日新词写进 Anki 牌组选项（UI_SPEC §6.1 B）
// 设计：设置页只改 pref，真正写牌组选项发生在下次进入复习页时（那时集合一定已打开）
package com.ichi2.anki.viki

import android.content.Context
import android.util.Log
import androidx.preference.PreferenceManager
import com.ichi2.anki.CollectionManager.withCol
import org.json.JSONArray
import org.json.JSONObject

object VikiDeckPreset {
    private const val TAG = "VikiDeckPreset"

    const val PREF_PRESET = "viki_deck_preset"
    const val PREF_NEW_PER_DAY = "viki_new_per_day"

    /**
     * 「每天学几个新词」目标键（与 ui/VikiGoal.kt 的 viki_goal_new 同一设置项）。
     * 这里直接读键是为了避免下层反向依赖 ui 包；两边缺省必须保持一致（默认 7）。
     */
    private const val PREF_GOAL_NEW = "viki_goal_new"
    private const val GOAL_NEW_DEFAULT = 7

    /** 每天新学几个词：只由「每天学几个新词」这一项决定，不再跟节奏预设绑定 */
    const val DEFAULT_NEW_PER_DAY = 20

    fun newPerDay(ctx: Context): Int {
        val prefs = PreferenceManager.getDefaultSharedPreferences(ctx)
        // 优先显式的 new_per_day；缺键时回落目标键（出厂未进过设置页时两键都不在，
        // 不能用硬上限 20 当目标，否则「目标 7、预收 20」两套数脱节，#42）。
        prefs.getString(PREF_NEW_PER_DAY, null)?.toIntOrNull()?.let { return it }
        return prefs.getInt(PREF_GOAL_NEW, GOAL_NEW_DEFAULT)
    }

    private const val PREF_APPLIED = "viki_deck_preset_applied"

    const val PRESET_LIGHT = "light"
    const val PRESET_STANDARD = "standard"
    const val PRESET_STRICT = "strict"

    /**
     * @param stepsSec 学习步骤，单位秒（1m → 10m → 1d 即 60/600/86400）
     * @param intervalFactor 间隔系数（后端 `rev.ivlFct`），小于 1 会让复习间隔变短
     *
     * 注意：三档在「复习日上限」上不再有差别——复习当天硬上限统一封到
     * [VikiPlan.HARD_CAP_REVIEW]（100），档位只影响学习步骤 / 间隔系数 / 错词重学步长。
     *
     * 注意：规范里的「Easy 间隔（4/4/3 天）」**尚未写入**。旧版 Anki 对应 `new.ints[1]`，
     * 但当前 anki-backend 0.1.77 的配置字段里检索不到 `ints`（.so 里只剩
     * `delays / initialFactor / perDay / ease4 / ivlFct / maxIvl / hardFactor ...`），
     * 盲写会被后端忽略，等于假开关。待真机 dump 一份 deck config JSON 确认键名后再补。
     */
    data class Spec(
        val stepsSec: List<Int>,
        val intervalFactor: Double,
        /**
         * 复习卡答错（按 AGAIN）后的「重学步长」（后端 `lapse.delays`）。
         * 这是「错词当天还会不会被拉回来、隔多久回来」的真正开关——
         * 之前没写，三档节奏在错词处理上是完全一样的（走后端默认 10 分钟）。
         */
        val lapseStepsSec: List<Int>,
    )

    fun spec(preset: String): Spec? =
        when (preset) {
            // 轻：错词 10 分钟后再来一次，就按正常间隔走（不额外拖到明天）
            PRESET_LIGHT ->
                Spec(
                    stepsSec = listOf(60, 600),
                    intervalFactor = 0.85,
                    lapseStepsSec = listOf(600),
                )
            // 标准：10 分钟 → 明天，错词当天一次 + 次日一次
            PRESET_STANDARD ->
                Spec(
                    stepsSec = listOf(60, 600, 86_400),
                    intervalFactor = 1.0,
                    lapseStepsSec = listOf(600, 86_400),
                )
            // 严：1 分钟 → 10 分钟 → 明天，错词当天两次 + 次日一次
            PRESET_STRICT ->
                Spec(
                    stepsSec = listOf(600, 3600, 86_400),
                    intervalFactor = 1.1,
                    lapseStepsSec = listOf(60, 600, 86_400),
                )
            else -> null
        }

    /**
     * 若 pref 与「已应用标记」不一致，则把新卡上限/复习上限/学习步骤写进所有牌组配置。
     * 标记记在默认 SharedPreferences 的 `viki_deck_preset_applied`，避免每次进复习都重复写库。
     */
    suspend fun applyIfNeeded(ctx: Context) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(ctx)
        val preset = prefs.getString(PREF_PRESET, PRESET_STANDARD) ?: PRESET_STANDARD
        val target = spec(preset) ?: return
        // 新卡日上限：内核只认硬上限 20（与复习 100 对称）。设置里的目标 N 是软目标，只用于达标算账，
        // 不卡内核超额——目标内保底位由取词层压，目标外只要未达 20 就可继续（2026-12-15 口径统一）。
        val goalNew = newPerDay(ctx)
        // 出厂从未进过设置页：new_per_day 缺键，把目标值落盘同步，避免两键各走各的
        if (prefs.getString(PREF_NEW_PER_DAY, null) == null) {
            prefs.edit().putString(PREF_NEW_PER_DAY, goalNew.toString()).apply()
        }
        val newLimit = VikiPlan.HARD_CAP_NEW
        // 复习日上限统一硬封顶 100，档位不提供这一项；标记与库内实际值同口径（封顶后值）
        val revLimit = VikiPlan.HARD_CAP_REVIEW
        val marker = "$preset|$newLimit|$revLimit|${target.stepsSec}|${target.intervalFactor}|${target.lapseStepsSec}"

        if (prefs.getString(PREF_APPLIED, null) == marker) return

        withCol {
            decks.allConfig().forEach { config ->
                val newObj = config.jsonObject.optJSONObject("new") ?: JSONObject().also { config.jsonObject.put("new", it) }
                newObj.put("perDay", newLimit)
                newObj.put("delays", JSONArray(target.stepsSec))

                val revObj = config.jsonObject.optJSONObject("rev") ?: JSONObject().also { config.jsonObject.put("rev", it) }
                // 复习当天硬上限 100：三档统一封顶，「不限」同样受此约束
                revObj.put("perDay", revLimit)
                // 间隔系数（后端 rev.ivlFct，默认 1.0）：0.85 更密、1.1 更疏
                revObj.put("ivlFct", target.intervalFactor)

                // 复习卡答错后的重学步长（后端 lapse.delays，字段见 libanki/DeckConfig.Lapse）
                // 只写 delays，不碰 lapse.mult：重置比例保持后端默认，不另开没人验证过的旋钮
                val lapseObj = config.jsonObject.optJSONObject("lapse") ?: JSONObject().also { config.jsonObject.put("lapse", it) }
                lapseObj.put("delays", JSONArray(target.lapseStepsSec))

                decks.save(config)
            }
        }
        prefs.edit().putString(PREF_APPLIED, marker).apply()
        Log.i(TAG, "牌组预设已写入：$marker")
    }
}
