package io.github.lingchen561.metronome.data

import android.content.Context

/**
 * 一个速度预设：存速度 + 拍号。
 * 例如「练习曲 88」= 88 BPM 4/4。
 */
data class Preset(
    val bpm: Int,
    val beatsPerBar: Int
) {
    /** 列表上显示的短标签 */
    val label: String get() = bpm.toString()

    /** 长按删除时显示的完整描述 */
    val detail: String get() = "$bpm BPM · $beatsPerBar/4"
}

/**
 * 预设的本地存储。
 *
 * 用 SharedPreferences 而不是数据库或 DataStore：
 * 数据就十几个短字符串，SharedPreferences 够用、零依赖、读写都在微秒级。
 * 格式是 `88|4;120|4;144|4`，简单到不需要 JSON 库。
 */
object PresetStore {

    private const val PREFS_NAME = "metronome"
    private const val KEY_PRESETS = "presets_v1"
    private const val ITEM_SEP = ";"
    private const val FIELD_SEP = "|"

    /** 第一次打开时给的默认预设，避免空列表 */
    private val DEFAULTS = listOf(
        Preset(88, 4),
        Preset(120, 4),
        Preset(144, 4)
    )

    fun load(context: Context): List<Preset> {
        val raw = prefs(context).getString(KEY_PRESETS, null)
        if (raw == null) {
            save(context, DEFAULTS)
            return DEFAULTS
        }
        if (raw.isBlank()) return emptyList()

        return raw.split(ITEM_SEP).mapNotNull { item ->
            val parts = item.split(FIELD_SEP)
            if (parts.size != 2) return@mapNotNull null
            val bpm = parts[0].toIntOrNull() ?: return@mapNotNull null
            val beats = parts[1].toIntOrNull() ?: return@mapNotNull null
            Preset(bpm, beats)
        }
    }

    fun save(context: Context, presets: List<Preset>) {
        val raw = presets.joinToString(ITEM_SEP) { "${it.bpm}$FIELD_SEP${it.beatsPerBar}" }
        prefs(context).edit().putString(KEY_PRESETS, raw).apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
