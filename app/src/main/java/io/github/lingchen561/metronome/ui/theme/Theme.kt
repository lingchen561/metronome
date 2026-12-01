package io.github.lingchen561.metronome.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// ============ 深色专业风配色 ============
// 暗光环境（舞台、琴房、晚上练琴）不刺眼，BPM 数字看得最清。

/** 页面背景：近黑，不是纯黑，避免 OLED 上出现"抹布屏"脏感 */
val Ink = Color(0xFF0B0B0F)

/** 卡片 / 按钮底色 */
val Surface1 = Color(0xFF16161C)

/** 轨道、未选中态 */
val Surface2 = Color(0xFF22222A)

/** 主文字：大白 */
val Paper = Color(0xFFF5F5F7)

/** 次要文字：灰 */
val Muted = Color(0xFF9A9AA8)

/** 强调色：首拍、播放按钮、滑块 */
val AccentRed = Color(0xFFFF3B30)

private val MetronomeColorScheme = darkColorScheme(
    primary = AccentRed,
    onPrimary = Color.White,
    secondary = Paper,
    onSecondary = Ink,
    background = Ink,
    onBackground = Paper,
    surface = Surface1,
    onSurface = Paper,
    surfaceVariant = Surface2,
    onSurfaceVariant = Muted,
    outline = Color(0xFF3A3A46)
)

/**
 * 固定深色主题，不跟随系统浅色模式。
 * 理由：这是个工具类 App，界面风格一致性比"尊重系统设置"更重要。
 */
@Composable
fun MetronomeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MetronomeColorScheme,
        content = content
    )
}
