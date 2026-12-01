# 节拍器 · Metronome

一个只有节拍器功能的 Android App。原生 Kotlin + Jetpack Compose，**无广告、无联网权限、完全离线**。

[![Build APK](https://github.com/lingchen561/metronome/actions/workflows/build-apk.yml/badge.svg)](https://github.com/lingchen561/metronome/actions/workflows/build-apk.yml)
![platform](https://img.shields.io/badge/Android-8.0%2B-green)
![kotlin](https://img.shields.io/badge/Kotlin-2.0.21-blue)
![compose](https://img.shields.io/badge/Compose-Material%203-4285F4)
![license](https://img.shields.io/badge/license-MIT-blue)

## 下载

**[⬇ 下载最新版 APK](https://github.com/lingchen561/metronome/releases/latest)**

- 要求 Android 8.0 及以上
- 首次安装需在系统设置里允许「安装未知来源应用」
- 未上架应用商店，不会自动更新；新版请回本页下载，覆盖安装即可

<p align="center">
  <img src="docs/screenshots/main.jpg" width="44%" alt="主界面" />
  &nbsp;&nbsp;&nbsp;
  <img src="docs/screenshots/settings.jpg" width="44%" alt="设置面板" />
</p>

## 功能

**节拍控制**
- BPM 30–250，滑杆 + 加减微调，播放中调速立即生效
- 拍号 2/4、3/4、4/4、6/8，每小节第一拍重音
- 节拍细分：四分 / 八分 / 三连音，细分拍音量自动降低
- 三种音色：木质、电子、机械

**辅助**
- Tap Tempo：跟着音乐点几下自动测速
- 速度预设：常用速度一键调用，支持保存当前设置
- 练习模式：每 N 小节自动提速 X BPM，目标速度可自定义
- 视觉光圈随拍闪烁，与声音同步

**运行**
- 锁屏或切到后台继续打拍
- 通知栏可直接停止
- 来电或语音通话自动暂停
- 没有 `INTERNET` 权限，飞行模式功能完全一致

## 技术实现

节拍器最怕「节奏不稳」。常见做法是用 `Timer` 或 `Handler` 每隔一段时间播一次音，但这类定时器的误差在 10–50ms 之间随机漂移，而且误差会累积——打一百拍可能已经偏了半拍。

这个项目换了思路：

1. **自己合成 PCM**，不加载任何音频文件（省体积，参数也好调）
2. **直接写入 `AudioTrack` 的流式缓冲区**，阻塞式写入天然与声卡播放速度同步
3. 以**已写入的音频帧数**作为主时钟，第 n 个音的位置绝对计算：

   ```
   frame(n) = n × (60 / BPM / subdivision) × 44100
   ```

   误差不累积，抖动小于 1 毫秒。

其他几个实现要点：

- 三种音色 × 三种强度共 9 个采样在启动时一次合成，切换零延迟、不中断
- 前台服务 + 常驻通知 + 唤醒锁，保证锁屏后不被系统回收
- 音频焦点管理：来电时自动让出，且不自动恢复（避免突然出声）

## 自己构建

```bash
git clone https://github.com/lingchen561/metronome.git
cd metronome
gradle assembleDebug
```

或用 Android Studio 打开本目录直接运行。

环境：JDK 17、Android SDK Platform 34、Gradle 8.7、AGP 8.5.2、Kotlin 2.0.21。

推到 GitHub 后仓库自带的 Actions 会自动编译，产物在 Actions 页面的 Artifacts 里。

## 项目结构

```
app/src/main/java/io/github/lingchen561/metronome/
├── MainActivity.kt                入口
├── audio/
│   ├── TickSynth.kt               音色合成（正弦 + 谐波 + 衰减包络）
│   └── MetronomeEngine.kt         核心：帧级时钟、混音、音频焦点
├── data/PresetStore.kt            速度预设的本地存储
├── service/MetronomeService.kt    前台服务与通知栏
└── ui/
    ├── MetronomeScreen.kt         主界面
    ├── SettingsSheet.kt           设置面板
    └── theme/Theme.kt             深色配色
```

## 关于签名

发布的是 **debug 签名**的安装包，证书固定放在 `app/keystore/debug.p12`（密码 `android`）。

这么做是为了让每次构建签名一致，升级时能直接覆盖安装、不必卸载。它不是正式发行签名——如果要上架应用商店，请自行生成 release 签名，那份不要提交到仓库。

## 许可证

[MIT](LICENSE) © 2026 lingchen561
