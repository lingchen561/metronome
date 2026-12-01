package io.github.lingchen561.metronome.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToLong

/**
 * 节拍器引擎（单例）。
 *
 * ============ 为什么节拍器要这么写 ============
 * 普通做法是"每隔 X 毫秒播一次音"，用 Handler / Timer。问题是：
 *   Handler 的误差在 10~50ms 之间随机漂移，听感就是"忽快忽慢"，
 *   而且误差会累积 —— 打 100 拍后可能已经偏了半拍。
 *
 * 这里的做法：自己合成 PCM 数据，直接写入 AudioTrack 的流式缓冲区。
 *   · 时间基准是【已写入的音频帧数】，也就是声卡自己的时钟；
 *   · 第 n 个音的目标帧位置 = n × (60 / BPM / 细分数) × 44100，绝对定位，误差不累积；
 *   · AudioTrack.write 是阻塞式写入，写满缓冲区就自动等待，天然与播放速率同步。
 * 结果：抖动在 1ms 以内，人耳完全听不出偏差。
 * ==============================================
 *
 * V2/V3 新增：
 *   · 节拍细分（一拍拆成 2 个或 3 个音），三个层次音量递减：重音 > 拍点 > 细分
 *   · 三种音色，全部预合成在内存里，切换零延迟
 *   · 练习模式：每 N 小节自动加 X BPM，到上限停
 */
object MetronomeEngine {

    const val MIN_BPM = 30
    const val MAX_BPM = 250

    /** 练习模式的默认目标速度。实际值可以在设置里调，范围 MIN_BPM..MAX_BPM */
    const val DEFAULT_PRACTICE_TARGET = 200

    /** 拍号可选项，与 [BEAT_LABELS] 一一对应 */
    val BEAT_OPTIONS = listOf(2, 3, 4, 6)
    val BEAT_LABELS = listOf("2/4", "3/4", "4/4", "6/8")

    /** 细分选项：1 = 一拍一响，2 = 八分音符，3 = 三连音 */
    val SUBDIVISION_OPTIONS = listOf(1, 2, 3)
    val SUBDIVISION_LABELS = listOf("四分", "八分", "三连音")

    /** 练习模式每次加多少（可选值） */
    val PRACTICE_STEPS = listOf(3, 5, 10)

    /** 练习模式每隔几小节加一次（可选值） */
    val PRACTICE_INTERVALS = listOf(2, 4, 8)

    /**
     * 给 UI 观察的状态。
     * @param beat 当前是第几拍（0 = 小节首拍），-1 表示未开始
     */
    data class UiState(
        val playing: Boolean = false,
        val bpm: Int = 120,
        val beatsPerBar: Int = 4,
        val beat: Int = -1,
        val subdivision: Int = 1,
        val timbre: Timbre = Timbre.ELECTRONIC,
        val practiceEnabled: Boolean = false,
        val practiceStep: Int = 5,
        val practiceEveryBars: Int = 4,
        val practiceTargetBpm: Int = DEFAULT_PRACTICE_TARGET
    )

    private const val SAMPLE_RATE = TickSynth.SAMPLE_RATE

    /** 每次写入的帧数。512 帧 ≈ 11.6ms，足够小以保证响应，又不至于太碎 */
    private const val CHUNK_FRAMES = 512

    /**
     * 视觉延迟补偿（毫秒）。
     * 样本写进缓冲区后，要经过缓冲区深度 + 系统音频通路才真正从扬声器出来，
     * 大概 60~90ms。不做补偿的话，光点会比声音"早"到，看着别扭。
     */
    private const val VISUAL_LAG_MS = 70L

    private const val WAKE_LOCK_TAG = "Metronome::AudioWakeLock"

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    // ---- 以下字段会被音频线程和主线程同时访问，必须 @Volatile ----
    @Volatile private var bpm = 120
    @Volatile private var beatsPerBar = 4

    /** 当前是第几拍（0 = 小节首拍） */
    @Volatile private var beatIndex = 0

    /** 当前拍内第几个细分音（0 = 拍点本身，>0 = 细分音） */
    @Volatile private var tickInBeat = 0

    @Volatile private var subdivision = 1
    @Volatile private var timbre: Timbre = Timbre.ELECTRONIC

    @Volatile private var practiceEnabled = false
    @Volatile private var practiceStep = 5
    @Volatile private var practiceEveryBars = 4
    @Volatile private var practiceTargetBpm = DEFAULT_PRACTICE_TARGET

    @Volatile private var running = false

    /** 标记"速度被改过"，让音频线程决定要不要把下一拍拉近 */
    @Volatile private var bpmDirty = false
    // ------------------------------------------------------------

    private var worker: Thread? = null
    private var appContext: Context? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var focusRequest: AudioFocusRequest? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private val audioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    // ==================== 对外接口 ====================

    /** 设置速度。播放中调用会立即生效，不需要重新开始 */
    fun setBpm(value: Int) {
        val clamped = value.coerceIn(MIN_BPM, MAX_BPM)
        if (clamped == bpm) return
        bpm = clamped
        bpmDirty = true
        _state.value = _state.value.copy(bpm = clamped)
    }

    /** 设置拍号。切换后下一拍即为重音 */
    fun setBeatsPerBar(value: Int) {
        beatsPerBar = value
        beatIndex = 0
        tickInBeat = 0
        _state.value = _state.value.copy(beatsPerBar = value, beat = -1)
    }

    /** 设置细分。切换后立即从拍点重新开始，不会卡在半拍中间 */
    fun setSubdivision(value: Int) {
        val clamped = value.coerceIn(1, 3)
        subdivision = clamped
        tickInBeat = 0
        _state.value = _state.value.copy(subdivision = clamped)
    }

    /** 切换音色。三种音色都已在内存里合成好，切换零延迟、不中断节拍 */
    fun setTimbre(value: Timbre) {
        timbre = value
        _state.value = _state.value.copy(timbre = value)
    }

    fun setPracticeEnabled(enabled: Boolean) {
        practiceEnabled = enabled
        _state.value = _state.value.copy(practiceEnabled = enabled)
    }

    fun setPracticeStep(value: Int) {
        val clamped = value.coerceIn(1, 20)
        practiceStep = clamped
        _state.value = _state.value.copy(practiceStep = clamped)
    }

    fun setPracticeEveryBars(value: Int) {
        val clamped = value.coerceIn(1, 16)
        practiceEveryBars = clamped
        _state.value = _state.value.copy(practiceEveryBars = clamped)
    }

    /**
     * 设置练习模式的目标速度（加速到多少就停）。
     * 范围跟正常速度一致，30~250 任意取值。
     */
    fun setPracticeTargetBpm(value: Int) {
        val clamped = value.coerceIn(MIN_BPM, MAX_BPM)
        practiceTargetBpm = clamped
        _state.value = _state.value.copy(practiceTargetBpm = clamped)
    }

    /** 开始打拍。重复调用无副作用 */
    fun start(context: Context) {
        if (running) return

        val app = context.applicationContext
        appContext = app
        running = true
        beatIndex = 0
        tickInBeat = 0
        bpmDirty = false
        _state.value = _state.value.copy(playing = true, beat = -1)

        requestAudioFocus(app)
        acquireWakeLock(app)

        worker = Thread({ audioLoop() }, "metronome-audio").apply {
            // 音频线程优先级拉满，避免被后台任务抢占导致卡顿
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    /** 停止打拍并释放所有资源。重复调用无副作用 */
    fun stop() {
        if (!running) {
            _state.value = _state.value.copy(playing = false, beat = -1)
            return
        }
        running = false

        // 等音频线程收尾，最多 300ms。正常情况下它 10~40ms 内就会退出
        val t = worker
        worker = null
        try {
            t?.join(300)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }

        // 兜底：万一音频线程还卡在 write 里，这里也把资源收回来
        releaseWakeLock()
        abandonAudioFocus()
        _state.value = _state.value.copy(playing = false, beat = -1)
    }

    // ==================== 音频线程 ====================

    private fun audioLoop() {
        // 预生成 3 种音色 × 3 种强度 = 9 个采样，总共不到 40KB 内存。
        // 全部提前算好，切换音色时只改索引，不需要重算，也不会卡顿。
        val accents = HashMap<Timbre, ShortArray>(3)
        val normals = HashMap<Timbre, ShortArray>(3)
        val weaks = HashMap<Timbre, ShortArray>(3)
        for (t in Timbre.entries) {
            accents[t] = TickSynth.accent(t)
            normals[t] = TickSynth.normal(t)
            weaks[t] = TickSynth.weak(t)
        }

        var track: AudioTrack? = null
        try {
            val minBufferBytes = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            // 缓冲区取 3 个 chunk 和系统最小值里较大的那个。
            // 太小会爆音卡顿，太大会让"按开始"到"听到声"的延迟变长。
            val bufferBytes = maxOf(minBufferBytes, CHUNK_FRAMES * 2 * 3)

            val audioTrack = AudioTrack.Builder()
                .setAudioAttributes(audioAttributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            // 交给 finally 统一释放
            track = audioTrack

            if (audioTrack.state != AudioTrack.STATE_INITIALIZED) {
                throw IllegalStateException("AudioTrack 初始化失败，state=${audioTrack.state}")
            }
            audioTrack.play()

            val outBuffer = ShortArray(CHUNK_FRAMES)
            val mixBuffer = FloatArray(CHUNK_FRAMES)

            var frameCursor = 0L            // 已写入的总帧数，这就是本引擎的"时钟"
            var nextTickFrame = 0L          // 下一个音的目标帧位置
            var pending: ShortArray? = null // 上一块没放完的尾巴
            var pendingPos = 0
            var barsDone = 0                // 已打完的小节数（练习模式用）

            while (running) {
                // 0) 速度刚被改过？如果新的间隔比"离下一拍还剩多少"更短，就把下一拍拉近。
                //    这样播放中从 60 调到 200 会立刻变快，而不是干等旧的长间隔走完。
                //    注意只在"要变快"时才拉，否则拖动滑块会让拍点永远排不到。
                if (bpmDirty) {
                    bpmDirty = false
                    val interval = framesPerTick()
                    if (nextTickFrame - frameCursor > interval) {
                        nextTickFrame = frameCursor + interval
                    }
                }

                // 1) 清空混音缓冲
                java.util.Arrays.fill(mixBuffer, 0f)

                // 2) 先续接上一块没放完的音
                val carried = pending
                if (carried != null) {
                    val count = minOf(carried.size - pendingPos, CHUNK_FRAMES)
                    for (i in 0 until count) {
                        mixBuffer[i] += carried[pendingPos + i] / 32768f
                    }
                    pendingPos += count
                    if (pendingPos >= carried.size) {
                        pending = null
                        pendingPos = 0
                    }
                }

                // 3) 处理落在本块时间窗内的音
                while (nextTickFrame < frameCursor + CHUNK_FRAMES) {
                    val offset = (nextTickFrame - frameCursor)
                        .toInt()
                        .coerceIn(0, CHUNK_FRAMES - 1)

                    val isBeatStart = tickInBeat == 0             // 是拍点本身，不是细分音
                    val isAccent = isBeatStart && beatIndex == 0   // 小节首拍的拍点 = 重音
                    val t = timbre

                    val tick = when {
                        isAccent -> accents[t] ?: normals[t] ?: ShortArray(0)
                        isBeatStart -> normals[t] ?: ShortArray(0)
                        else -> weaks[t] ?: ShortArray(0)
                    }

                    // 只在拍点（不是细分音）通知 UI 闪一下，否则三连音时视觉会乱闪
                    if (isBeatStart) emitBeat(beatIndex)

                    val count = minOf(tick.size, CHUNK_FRAMES - offset)
                    for (i in 0 until count) {
                        mixBuffer[offset + i] += tick[i] / 32768f
                    }
                    // 放不下的部分留到下一块继续
                    if (count < tick.size) {
                        pending = tick
                        pendingPos = count
                    }

                    // 推进到下一个音：目标帧绝对定位，误差不累积
                    nextTickFrame += framesPerTick()
                    tickInBeat++

                    if (tickInBeat >= subdivision) {
                        tickInBeat = 0
                        beatIndex = (beatIndex + 1) % beatsPerBar

                        // 回到小节第一拍 = 刚打完一个小节
                        if (beatIndex == 0) {
                            barsDone++
                            applyPracticeIfNeeded(barsDone)
                        }
                    }
                }

                // 4) 混音结果钳位后转成 16bit PCM
                for (i in 0 until CHUNK_FRAMES) {
                    outBuffer[i] = (mixBuffer[i].coerceIn(-1f, 1f) * 32767f)
                        .toInt()
                        .toShort()
                }

                // 5) 阻塞式写入。写满缓冲区会自动等待，天然按播放速度节流
                val written = audioTrack.write(outBuffer, 0, CHUNK_FRAMES)
                if (written < 0) break
                frameCursor += CHUNK_FRAMES
            }

            // 如果是写入失败（音频设备被别的 App 抢走）导致的意外退出，
            // 必须把状态复位，否则界面会一直显示"播放中"却没有声音
            if (running) {
                running = false
                mainHandler.post {
                    _state.value = _state.value.copy(playing = false, beat = -1)
                }
            }
        } catch (t: Throwable) {
            // 音频设备被占用 / 不支持该格式等异常：安静停下，不要让 App 崩溃
            running = false
            mainHandler.post {
                _state.value = _state.value.copy(playing = false, beat = -1)
            }
        } finally {
            try { track?.pause() } catch (_: Throwable) { }
            try { track?.flush() } catch (_: Throwable) { }
            try { track?.release() } catch (_: Throwable) { }
            releaseWakeLock()
            abandonAudioFocus()
        }
    }

    /**
     * 练习模式：每打完 [practiceEveryBars] 个小节，就把速度加上 [practiceStep]，
     * 直到达到 [practiceTargetBpm] 封顶（目标速度用户可以在设置里改）。
     *
     * 注意：这里是在音频线程里改速度，改完置 bpmDirty 让下一块把拍点拉近，
     * 所以加速是"立刻听出来"的，不用等旧间隔走完。
     */
    private fun applyPracticeIfNeeded(barsDone: Int) {
        if (!practiceEnabled) return
        if (practiceEveryBars <= 0) return
        if (barsDone % practiceEveryBars != 0) return
        if (bpm >= practiceTargetBpm) return

        val next = minOf(bpm + practiceStep, practiceTargetBpm)
        bpm = next
        bpmDirty = true
        _state.value = _state.value.copy(bpm = next)
    }

    /**
     * 一个音的帧数。
     * 一拍 = 60/BPM 秒，一拍再按细分数切开。
     * 每次都重新读 bpm / subdivision，所以播放中调速、切细分都立刻生效。
     */
    private fun framesPerTick(): Long {
        val sub = subdivision.coerceIn(1, 3)
        val beatFrames = (60.0 / bpm.coerceIn(MIN_BPM, MAX_BPM)) * SAMPLE_RATE
        return (beatFrames / sub).roundToLong().coerceAtLeast(1L)
    }

    /** 通知 UI"第 index 拍响了"。音频线程不能直接改 UI 状态，抛回主线程并补偿延迟 */
    private fun emitBeat(index: Int) {
        mainHandler.postDelayed({
            if (running) {
                _state.value = _state.value.copy(beat = index)
            }
        }, VISUAL_LAG_MS)
    }

    // ==================== 音频焦点 ====================

    /**
     * 申请音频焦点：告诉系统"我要用扬声器放东西"。
     * 有人打电话进来时系统会收回焦点，我们就自动停 —— 避免通话时突然哒哒响。
     * 通话结束后【不会】自动恢复，必须手动再点开始，这是故意的。
     */
    private fun requestAudioFocus(context: Context) {
        if (focusRequest != null) return
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return

        val listener = AudioManager.OnAudioFocusChangeListener { change ->
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> stop()
                else -> Unit // GAIN / DUCK 都不用处理
            }
        }

        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(audioAttributes)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(listener, mainHandler)
            .build()

        focusRequest = request
        am.requestAudioFocus(request)
    }

    private fun abandonAudioFocus() {
        val request = focusRequest ?: return
        focusRequest = null
        val am = appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        try {
            am.abandonAudioFocusRequest(request)
        } catch (_: Throwable) {
        }
    }

    // ==================== 唤醒锁 ====================

    /**
     * 前台服务能保证进程不被杀，但 CPU 仍可能在深度休眠时被降频/挂起，
     * 导致音频线程喂数据不及时、听到卡顿。加个 PARTIAL_WAKE_LOCK 兜住。
     * 设了 6 小时上限，防止异常情况下永久持锁耗电。
     */
    private fun acquireWakeLock(context: Context) {
        if (wakeLock?.isHeld == true) return
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
            setReferenceCounted(false)
            acquire(6 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Throwable) {
        }
        wakeLock = null
    }
}
