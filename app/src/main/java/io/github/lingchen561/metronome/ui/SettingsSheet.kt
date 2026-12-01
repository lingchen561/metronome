package io.github.lingchen561.metronome.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lingchen561.metronome.audio.MetronomeEngine
import io.github.lingchen561.metronome.audio.Timbre
import io.github.lingchen561.metronome.ui.theme.AccentRed
import io.github.lingchen561.metronome.ui.theme.Muted
import io.github.lingchen561.metronome.ui.theme.Paper
import io.github.lingchen561.metronome.ui.theme.Surface1
import io.github.lingchen561.metronome.ui.theme.Surface2
import kotlin.math.roundToInt

/**
 * 设置面板（从底部滑出）。
 *
 * 这里装的都是"设置一次就不常改"的东西：音色、细分、练习模式。
 * 主页只放日常操作（速度、拍号、开始停止），保证不拥挤。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    state: MetronomeEngine.UiState,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Surface1,
        contentColor = Paper,
        dragHandle = { BottomSheetDefaults.DragHandle(color = Surface2) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 36.dp)
        ) {
            Text(
                text = "设置",
                color = Paper,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )

            // ---------------- 音色 ----------------
            SectionTitle("音色")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Timbre.entries.forEach { timbre ->
                    OptionChip(
                        label = timbre.label,
                        selected = state.timbre == timbre,
                        onClick = { MetronomeEngine.setTimbre(timbre) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = state.timbre.hint,
                color = Muted.copy(alpha = 0.75f),
                fontSize = 12.sp
            )

            // ---------------- 节拍细分 ----------------
            SectionTitle("节拍细分")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetronomeEngine.SUBDIVISION_OPTIONS.forEachIndexed { index, value ->
                    OptionChip(
                        label = MetronomeEngine.SUBDIVISION_LABELS[index],
                        selected = state.subdivision == value,
                        onClick = { MetronomeEngine.setSubdivision(value) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "八分/三连音会让声音变密，适合慢速练长音和节奏型；日常练习用四分就够了",
                color = Muted.copy(alpha = 0.75f),
                fontSize = 12.sp
            )

            // ---------------- 练习模式 ----------------
            SectionTitle("练习模式")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("自动加速", color = Paper, fontSize = 14.sp)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "从当前速度开始，逐级提速到目标速度后保持",
                        color = Muted.copy(alpha = 0.75f),
                        fontSize = 12.sp
                    )
                }
                Switch(
                    checked = state.practiceEnabled,
                    onCheckedChange = { MetronomeEngine.setPracticeEnabled(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = AccentRed,
                        uncheckedThumbColor = Muted,
                        uncheckedTrackColor = Surface2
                    )
                )
            }

            if (state.practiceEnabled) {
                Spacer(Modifier.height(16.dp))
                Text("每次加速", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetronomeEngine.PRACTICE_STEPS.forEach { step ->
                        OptionChip(
                            label = "+$step",
                            selected = state.practiceStep == step,
                            onClick = { MetronomeEngine.setPracticeStep(step) }
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text("每隔几小节加速一次", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetronomeEngine.PRACTICE_INTERVALS.forEach { bars ->
                        OptionChip(
                            label = "$bars 小节",
                            selected = state.practiceEveryBars == bars,
                            onClick = { MetronomeEngine.setPracticeEveryBars(bars) }
                        )
                    }
                }

                // ---- 目标速度：任意取值，不写死 ----
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "目标速度",
                        color = Muted,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${state.practiceTargetBpm} BPM",
                        color = AccentRed,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Slider(
                    value = state.practiceTargetBpm.toFloat(),
                    onValueChange = { MetronomeEngine.setPracticeTargetBpm(it.roundToInt()) },
                    valueRange = MetronomeEngine.MIN_BPM.toFloat()..MetronomeEngine.MAX_BPM.toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = AccentRed,
                        activeTrackColor = AccentRed,
                        inactiveTrackColor = Surface2
                    )
                )
                Text(
                    text = if (state.practiceTargetBpm <= state.bpm) {
                        "目标速度不高于当前速度，不会加速"
                    } else {
                        "到达 ${state.practiceTargetBpm} BPM 后保持，不再往上加"
                    },
                    color = Muted.copy(alpha = 0.6f),
                    fontSize = 11.sp
                )

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "播放中打开开关也会立刻开始加速计数",
                    color = Muted.copy(alpha = 0.6f),
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Spacer(Modifier.height(24.dp))
    Text(
        text = text,
        color = Paper,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold
    )
    Spacer(Modifier.height(10.dp))
}

/** 通用选项胶囊，选中时红底红字 */
@Composable
private fun OptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Text(
        text = label,
        color = if (selected) AccentRed else Muted,
        fontSize = 13.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) AccentRed.copy(alpha = 0.16f) else Surface2.copy(alpha = 0.6f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp)
    )
}
