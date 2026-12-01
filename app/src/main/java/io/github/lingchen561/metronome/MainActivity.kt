package io.github.lingchen561.metronome

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.lingchen561.metronome.ui.MetronomeScreen
import io.github.lingchen561.metronome.ui.theme.MetronomeTheme

/**
 * 唯一的 Activity，承载唯一的页面。
 * 全屏沉浸式：状态栏/导航栏透明，内容延伸到屏幕边缘，
 * 深色背景下看起来像一整块玻璃。
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 系统栏透明 + 使用浅色图标（深色背景上才看得见）
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        setContent {
            MetronomeTheme {
                MetronomeScreen()
            }
        }
    }
}
