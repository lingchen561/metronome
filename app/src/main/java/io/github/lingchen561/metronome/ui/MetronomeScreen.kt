package io.github.lingchen561.metronome.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import io.github.lingchen561.metronome.audio.MetronomeEngine
import io.github.lingchen561.metronome.data.Preset
import io.github.lingchen561.metronome.data.PresetStore
import io.github.lingchen561.metronome.service.MetronomeService
import io.github.lingchen561.metronome.ui.theme.AccentRed
import io.github.lingchen561.metronome.ui.theme.Ink
import io.github.lingchen561.metronome.ui.theme.Muted
import io.github.lingchen561.metronome.ui.theme.Paper
import io.github.lingchen561.metronome.ui.theme.Surface1
import io.github.lingchen561.metronome.ui.theme.Surface2
import kotlin.math.roundToInt

/**
 * 主界面 —— 全 App 只有这一个页面，设置类功能收在右上角齿轮里。
 *
 * 从上到下：标题+齿轮 / 光圈+BPM / TAP / 速度滑块 / 拍号 / 预设 / 开始停止
 */
@Composable
fun MetronomeScreen() {
    val context = LocalContext.current
    val state by MetronomeEngine.state.collectAsState()

    var showSettings by remember { mutableStateOf(false) }
    var presets by remember { mutableStateOf(PresetStore.load(context)) }

    // Android 13+ 需要用户授权才显示通知。不授权也能正常打拍，
    // 只是锁屏时看不到通知栏控制条，所以这里是"请求但不强求"。
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* 拒绝就算了，不影响核心功能 */ }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // 光圈脉冲：每来一拍，从最亮衰减到熄灭
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(state.beat, state.playing) {
        if (state.playing && state.beat >= 0) {
            pulse.snapTo(1f)
            pulse.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 180, easing = LinearOutSlowInEasing)
            )
        } else {
            pulse.snapTo(0f)
        }
    }

    // 首拍用红色，其余拍用白色
    val isAccentBeat = state.playing && state.beat == 0
    val ringColor = if (isAccentBeat) AccentRed else Paper
    val glow = pulse.value
    val isPractice = state.practiceEnabled && state.playing

    // ---------------- Tap Tempo ----------------
    // 记录最近几次点击时刻，取间隔中位数换算成 BPM。
    // 用中位数而不是平均值，是为了抗"手抖多点了一下"的误触。
    val tapTimes = remember { mutableListOf<Long>() }
    val onTap: () -> Unit = {
        val now = SystemClock.elapsedRealtime()
        // 超过 3 秒没点，说明是新一轮，清空重来
        if (tapTimes.isNotEmpty() && now - tapTimes.last() > 3000L) {
            tapTimes.clear()
        }
        tapTimes.add(now)
        while (tapTimes.size > 6) tapTimes.removeAt(0)

        if (tapTimes.size >= 2) {
            val intervals = tapTimes.zipWithNext { a, b -> b - a }
                .filter { it in 200L..2000L }   // 30~300 BPM 之外的点直接丢弃
            if (intervals.isNotEmpty()) {
                val sorted = intervals.sorted()
                val median = sorted[sorted.size / 2]
                MetronomeEngine.setBpm((60_000.0 / median).roundToInt())
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Ink)
            .systemBarsPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // ---------------- 顶栏 ----------------
        Box(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "节拍器",
                color = Muted,
                fontSize = 13.sp,
                letterSpacing = 4.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.Center)
            )
            IconButton(
                onClick = { showSettings = true },
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "设置",
                    tint = Muted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(Modifier.weight(0.5f))

        // ---------------- 光圈 + BPM ----------------
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(172.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(172.dp)
                    .clip(CircleShape)
                    .background(ringColor.copy(alpha = 0.04f + 0.16f * glow))
                    .border(
                        width = 2.dp,
                        color = ringColor.copy(alpha = 0.22f + 0.78f * glow),
                        shape = CircleShape
                    )
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = state.bpm.toString(),
                    color = Paper,
                    style = LocalTextStyle.current.copy(
                        fontSize = 60.sp,
                        fontWeight = FontWeight.Bold,
                        // tnum = 等宽数字，数值跳动时不会左右抖
                        fontFeatureSettings = "tnum"
                    )
                )
                Text(
                    text = if (isPractice) "练习模式" else "BPM",
                    color = if (isPractice) AccentRed else Muted,
                    fontSize = 11.sp,
                    letterSpacing = if (isPractice) 1.sp else 3.sp
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // ---------------- TAP 测速 ----------------
        OutlinedButton(
            onClick = onTap,
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, Surface2),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Muted),
            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 0.dp),
            modifier = Modifier.height(34.dp)
        ) {
            Text("TAP 测速", fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }

        Spacer(Modifier.weight(0.45f))

        // ---------------- 速度调节 ----------------
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            StepperButton(text = "－") { MetronomeEngine.setBpm(state.bpm - 1) }

            Slider(
                value = state.bpm.toFloat(),
                onValueChange = { MetronomeEngine.setBpm(it.roundToInt()) },
                valueRange = MetronomeEngine.MIN_BPM.toFloat()..MetronomeEngine.MAX_BPM.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = AccentRed,
                    activeTrackColor = AccentRed,
                    inactiveTrackColor = Surface2
                ),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
            )

            StepperButton(text = "＋") { MetronomeEngine.setBpm(state.bpm + 1) }
        }

        Text(
            text = "${MetronomeEngine.MIN_BPM} — ${MetronomeEngine.MAX_BPM}",
            color = Muted.copy(alpha = 0.5f),
            fontSize = 10.sp
        )

        Spacer(Modifier.height(12.dp))

        // ---------------- 拍号 ----------------
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetronomeEngine.BEAT_OPTIONS.forEachIndexed { index, beats ->
                val selected = state.beatsPerBar == beats
                FilterChip(
                    selected = selected,
                    onClick = { MetronomeEngine.setBeatsPerBar(beats) },
                    label = {
                        Text(
                            text = MetronomeEngine.BEAT_LABELS[index],
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    shape = RoundedCornerShape(50),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Surface1,
                        labelColor = Muted,
                        selectedContainerColor = AccentRed.copy(alpha = 0.16f),
                        selectedLabelColor = AccentRed
                    )
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // ---------------- 速度预设 ----------------
        PresetRow(
            presets = presets,
            currentBpm = state.bpm,
            onApply = { preset ->
                MetronomeEngine.setBpm(preset.bpm)
                MetronomeEngine.setBeatsPerBar(preset.beatsPerBar)
            },
            onDelete = { preset ->
                val updated = presets.filterNot {
                    it.bpm == preset.bpm && it.beatsPerBar == preset.beatsPerBar
                }
                presets = updated
                PresetStore.save(context, updated)
            },
            onAdd = {
                val candidate = Preset(state.bpm, state.beatsPerBar)
                val exists = presets.any {
                    it.bpm == candidate.bpm && it.beatsPerBar == candidate.beatsPerBar
                }
                if (!exists) {
                    val updated = presets + candidate
                    presets = updated
                    PresetStore.save(context, updated)
                }
            }
        )

        Spacer(Modifier.weight(0.8f))

        // ---------------- 开始 / 停止 ----------------
        Button(
            onClick = {
                if (state.playing) {
                    // 先停引擎，再停服务（顺序反了会在关服务时又响一下）
                    MetronomeEngine.stop()
                    context.stopService(Intent(context, MetronomeService::class.java))
                } else {
                    ContextCompat.startForegroundService(
                        context,
                        Intent(context, MetronomeService::class.java)
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp),
            shape = RoundedCornerShape(29.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (state.playing) Surface2 else AccentRed,
                contentColor = if (state.playing) Paper else Color.White
            )
        ) {
            Text(
                text = if (state.playing) "■    停止" else "▶    开始",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(Modifier.height(10.dp))

        Text(
            text = when {
                isPractice ->
                    "每 ${state.practiceEveryBars} 小节 +${state.practiceStep} BPM · 到 ${state.practiceTargetBpm} 保持"
                state.playing -> "锁屏后仍会继续 · 可在通知栏停止"
                else -> "全部离线运行 · 无需联网"
            },
            color = Muted.copy(alpha = 0.7f),
            fontSize = 11.sp,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(14.dp))
    }

    // ---------------- 设置面板 ----------------
    if (showSettings) {
        SettingsSheet(
            state = state,
            onDismiss = { showSettings = false }
        )
    }
}

/**
 * 预设横向列表。
 * 点一下套用，长按删除，末尾的「＋ 存当前」把当前速度和拍号存成新预设。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PresetRow(
    presets: List<Preset>,
    currentBpm: Int,
    onApply: (Preset) -> Unit,
    onDelete: (Preset) -> Unit,
    onAdd: () -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        modifier = Modifier.fillMaxWidth()
    ) {
        items(presets, key = { "${it.bpm}-${it.beatsPerBar}" }) { preset ->
            val active = preset.bpm == currentBpm
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (active) AccentRed.copy(alpha = 0.16f) else Surface1)
                    .border(
                        width = 1.dp,
                        color = if (active) AccentRed.copy(alpha = 0.5f) else Color.Transparent,
                        shape = RoundedCornerShape(50)
                    )
                    .combinedClickable(
                        onClick = { onApply(preset) },
                        onLongClick = { onDelete(preset) }
                    )
                    .padding(horizontal = 16.dp, vertical = 7.dp)
            ) {
                Text(
                    text = preset.label,
                    color = if (active) AccentRed else Muted,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                )
            }
        }

        item {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Surface1.copy(alpha = 0.5f))
                    .clickable(onClick = onAdd)
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    text = "＋ 存当前",
                    color = Muted.copy(alpha = 0.7f),
                    fontSize = 12.sp
                )
            }
        }
    }
}

/**
 * 圆形加减按钮。
 * 点一下 ±1 BPM —— 滑块负责粗调，这个负责微调到位。
 */
@Composable
private fun StepperButton(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(Surface1)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = Paper,
            fontSize = 19.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
