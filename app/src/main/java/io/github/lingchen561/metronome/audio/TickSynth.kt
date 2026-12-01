package io.github.lingchen561.metronome.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * 音色风格。
 * 每种音色在合成时用不同的基频、衰减速度和谐波比例，形成听感差异。
 */
enum class Timbre(val label: String, val hint: String) {
    /** 木质：低频、慢衰减、谐波丰富 → 温暖厚实，接近传统机械节拍器的木槌声 */
    WOOD("木质", "温暖厚实，像传统木制节拍器"),

    /** 电子：标准频率、中等衰减、谐波少 → 干净、穿透力强，嘈杂环境下最清楚 */
    ELECTRONIC("电子", "干脆利落，穿透力强"),

    /** 机械：高频、极快衰减 → 短促的金属"咔嗒"声 */
    MECHANICAL("机械", "短促金属感，像上发条的咔嗒声");

    companion object {
        fun fromIndex(index: Int): Timbre = entries.getOrElse(index) { ELECTRONIC }
    }
}

/**
 * 节拍音合成器。
 *
 * 全部在内存里算，不读任何音频文件 —— 安装包小、完全离线、参数可调。
 *
 * 三种强度对应节拍器的三个层次：
 *  · [accent] 每小节第一拍（重音）
 *  · [normal] 每拍的拍点
 *  · [weak]   细分拍（八分/三连音的中间那一下），音量明显轻一档
 */
object TickSynth {

    const val SAMPLE_RATE = 44100

    /** 常规音长。BPM 250 + 三连音的间隔是 80ms，45ms 不会糊到一起 */
    private const val DURATION_MS = 45

    /** 机械音要更短才"脆"，长了会变成"嗡" */
    private const val MECHANICAL_DURATION_MS = 28

    // 三种强度共用的振幅
    private const val AMP_ACCENT = 0.90
    private const val AMP_NORMAL = 0.58
    private const val AMP_WEAK = 0.22

    fun accent(timbre: Timbre): ShortArray = build(timbre, Strength.ACCENT)
    fun normal(timbre: Timbre): ShortArray = build(timbre, Strength.NORMAL)
    fun weak(timbre: Timbre): ShortArray = build(timbre, Strength.WEAK)

    private enum class Strength { ACCENT, NORMAL, WEAK }

    private fun build(timbre: Timbre, strength: Strength): ShortArray {
        val isAccent = strength == Strength.ACCENT
        val amp = when (strength) {
            Strength.ACCENT -> AMP_ACCENT
            Strength.NORMAL -> AMP_NORMAL
            Strength.WEAK -> AMP_WEAK
        }

        return when (timbre) {
            Timbre.WOOD -> synth(
                freq = if (isAccent) 760.0 else 560.0,
                amp = amp,
                decay = if (isAccent) 95.0 else 130.0,
                harmonicMix = 0.55,     // 谐波多 → 木质感
                durationMs = DURATION_MS
            )

            Timbre.ELECTRONIC -> synth(
                freq = if (isAccent) 1760.0 else 1174.0,
                amp = amp,
                decay = if (isAccent) 70.0 else 95.0,
                harmonicMix = 0.28,     // 谐波少 → 干净
                durationMs = DURATION_MS
            )

            Timbre.MECHANICAL -> synth(
                freq = if (isAccent) 2400.0 else 1900.0,
                amp = amp,
                decay = if (isAccent) 300.0 else 380.0,   // 极快衰减
                harmonicMix = 0.70,
                durationMs = MECHANICAL_DURATION_MS
            )
        }
    }

    /**
     * 合成一段短音：基频 + 二次谐波，乘指数衰减包络。
     *
     * @param freq        基频 Hz
     * @param amp         振幅 0~1
     * @param decay       衰减速度，越大越"干"
     * @param harmonicMix 二次谐波占比，越大越"木头"，越小越"电子"
     * @param durationMs  音长
     */
    private fun synth(
        freq: Double,
        amp: Double,
        decay: Double,
        harmonicMix: Double,
        durationMs: Int
    ): ShortArray {
        val totalFrames = SAMPLE_RATE * durationMs / 1000
        val data = ShortArray(totalFrames)

        val attackFrames = (SAMPLE_RATE * 0.0015).toInt().coerceAtLeast(1)
        val fadeFrames = (SAMPLE_RATE * 0.006).toInt().coerceAtLeast(1)

        for (i in 0 until totalFrames) {
            val t = i.toDouble() / SAMPLE_RATE

            val fundamental = sin(2.0 * PI * freq * t)
            val second = sin(2.0 * PI * freq * 2.0 * t)
            val wave = fundamental * (1.0 - harmonicMix) + second * harmonicMix

            val envelope = exp(-decay * t)
            val attack = if (i < attackFrames) i.toDouble() / attackFrames else 1.0

            val remaining = totalFrames - i
            val fade = if (remaining < fadeFrames) remaining.toDouble() / fadeFrames else 1.0

            val value = wave * envelope * attack * fade * amp
            data[i] = (value * Short.MAX_VALUE)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return data
    }
}
