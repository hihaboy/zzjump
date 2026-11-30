# zzjump · zz跳绳 (v1.0.2)

[中文](#中文) | [English](#english)

---

## 中文

基于 CameraX + ML Kit 高精度姿态识别的离线安卓 AI 跳绳计数应用，支持中英双语切换，针对 160–199 次/分竞速与中小学生体测跳绳场景优化。

### 下载安装

前往 [GitHub Releases](https://github.com/hihaboy/zzjump/releases) 下载最新版本安装包（如 `zzjump v1.0.2.apk`），在安卓手机上直接安装即可。

### 核心功能

- **中英双语**：首次安装即可选择语言（默认中文），设置页支持随时无缝切换中文 / English（界面与语音播报同步切换）。
- **白天 / 夜晚 / 跟随系统主题**：支持浅色（白天）、暗色（夜晚）与跟随手机系统自动切换。
- **在线检查更新与下载**：启动静默检测与设置页手动检查 GitHub Releases 最新版本，支持应用内带进度条下载安装或浏览器下载。
- **三种跳绳模式**：
  - **1 分钟定时**：倒计时 `01:00 → 00:00`，30 秒 / 50 秒语音提醒，满 60 秒自动停表结算
  - **固定数量**：支持 `50 / 100 / 150 / 180 / 200 / 300` 快捷档位与 `±10` 微调，达标自动停表语音播报
  - **自由跳绳**：正计时无上限，手动结束结算
- **高精度跳绳计数引擎**：
  - 双肩 + 双髋躯干刚体融合主信号，兼容并脚跳、交替跳、拳击步与高速小幅跳
  - 三态峰谷滞回状态机（`GROUND → AIR → LANDING → GROUND`）与帧率自适应滤波，防单跳重计与空中死锁
  - **垫步过滤（默认开启）**：手腕摇绳周期比 + 高低振幅交替双特征识别“跳 2 次、绳 1 次”，只算 1 次
  - 脚踝离地防深蹲 + 可选**摇绳防作弊校验**
- **站位引导与语音播报**：
  - 准备阶段全身四角站位引导框与距离/居中提示，倒计时期间自动预校准基线
  - 倒计时 `3 / 2 / 1 / 开始` 人声提示，以及 `100 / 150 / 170 / 180` 个节点语音提醒
- **训练记录与统计**：Room 本地持久化、历史记录与近 7 日柱状图

### 本地构建

环境要求：JDK 17+、Android SDK（`compileSdk = 35`、`minSdk = 24`）。

```powershell
# 运行单元测试并构建 Debug APK
.\gradlew.bat testDebugUnitTest assembleDebug

# 输出产物（版本号自动联动 app/build.gradle.kts 中的 versionName）
# app\build\outputs\apk\debug\zzjump v1.0.2.apk

# 安装到已连接真机
adb install -r "app\build\outputs\apk\debug\zzjump v1.0.2.apk"
```

---

## English

An offline Android AI jump-rope counter powered by CameraX and ML Kit Accurate Pose Detection. Built with Chinese/English bilingual UI & voice prompts and tuned for 160–199 jumps/min speed skipping and school PE tests.

### Download

Download the latest APK from [GitHub Releases](https://github.com/hihaboy/zzjump/releases) (e.g. `zzjump v1.0.2.apk`) and install it directly on your Android device.

### Key Features

- **Bilingual (Chinese / English)**: Choose your language on first launch (defaults to Chinese) and switch anytime in Settings with instant UI + TTS voice sync.
- **Light / Dark / System Theme**: Switch between Light (day), Dark (night), or follow your phone's system theme.
- **In-App Update Check & Download**: Automatically checks GitHub Releases on launch (plus manual check in Settings) with in-app APK download progress & installer launch.
- **Three Workout Modes**:
  - **1-Min Timer**: `01:00 → 00:00` countdown with voice cues at 30s & 50s and automatic stop at 60s
  - **Target Count**: Quick presets (`50 / 100 / 150 / 180 / 200 / 300`) plus `±10` fine-tuning, with auto-stop on goal completion
  - **Free Jump**: Open-ended stopwatch session with manual finish
- **High-Precision Counting Engine**:
  - Rigid torso signal fusion (shoulders + hips) supporting two-foot bounce, alternating-foot / boxer step, and fast low-amplitude skipping
  - 3-state peak-valley hysteresis FSM (`GROUND → AIR → LANDING → GROUND`) with frame-rate adaptive smoothing to eliminate double-counting and mid-air deadlocks
  - **Double-Bounce Filter (ON by default)**: Detects 2-hops-per-1-rope-turn patterns via wrist-to-hop cycle ratio and high-low amplitude alternation so rebound hops are excluded
  - Ankle-lift squat rejection + optional **Strict Rope Check**
- **Framing Guide & Voice Prompts**:
  - Corner-bracket full-body guide box with distance/centering prompts and baseline pre-calibration during countdown
  - Spoken `3 / 2 / 1 / Go!` countdown plus milestone reminders at `100 / 150 / 170 / 180` jumps
- **Workout History & Stats**: Local Room database storage, recent sessions, and 7-day bar chart

### Build from Source

Requirements: JDK 17+, Android SDK (`compileSdk = 35`, `minSdk = 24`).

```bash
# Run unit tests and build Debug APK
./gradlew testDebugUnitTest assembleDebug

# Output APK (automatically matches versionName in app/build.gradle.kts)
# app/build/outputs/apk/debug/zzjump v1.0.2.apk
```

### Project Structure

```text
app/src/main/java/com/jumptool/
  MainActivity.kt               # Main navigation, 3 workout modes & lifecycle
  camera/CameraBind.kt          # CameraX 30 FPS + 4:3 framing setup
  pose/PoseAnalyzer.kt          # ML Kit Accurate pose extraction & framing status
  counter/JumpCounterEngine.kt  # 3-state jump counter & double-bounce filter
  tts/JumpTts.kt                # Bilingual TTS voice prompts & milestones
  data/                         # Room local workout history database
  ui/i18n/AppStrings.kt         # Bilingual Chinese / English string catalog
  ui/                           # Compose screens (Onboarding/Workout/Result/History/Stats/Settings)
```
