# zzjump · zz跳绳 (v1.0.0)

基于 CameraX + ML Kit 高精度姿态识别的离线安卓 AI 跳绳计数应用，针对 160–199 次/分竞速与中小学生体测跳绳场景优化。

## 下载安装

前往 [GitHub Releases](https://github.com/hihaboy/zzjump/releases) 下载最新版本安装包（如 `zzjump v1.0.0.apk`），在安卓手机上直接安装即可。

## 核心功能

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

## 构建与打包

环境要求：JDK 17+、Android SDK（`compileSdk = 35`、`minSdk = 24`）。

```powershell
# 运行单元测试并构建 Debug APK
.\gradlew.bat testDebugUnitTest assembleDebug

# 输出产物（版本号自动联动 app/build.gradle.kts 中的 versionName）
# app\build\outputs\apk\debug\zzjump v1.0.0.apk

# 安装到已连接真机
adb install -r "app\build\outputs\apk\debug\zzjump v1.0.0.apk"
```

## 项目结构

```text
app/src/main/java/com/jumptool/
  MainActivity.kt               # 主流程、三模式计时与生命周期
  camera/CameraBind.kt          # CameraX 30 FPS + 4:3 画幅绑定
  pose/PoseAnalyzer.kt          # ML Kit 高精度姿态提取与站位引导
  counter/JumpCounterEngine.kt  # 三态峰谷计数与垫步过滤引擎
  tts/JumpTts.kt                # 系统 TTS 语音播报与节点提醒
  data/                         # Room 历史记录持久化
  ui/                           # Compose 界面（训练 / 结算 / 历史 / 统计 / 设置）
```

## 计数原理

双肩与双髋中点融合 → 平滑躯干高度归一化 → 帧率自适应滤波 → 三态峰谷滞回状态机（辅以脚踝离地防深蹲、手腕周期 + 振幅交替垫步过滤及可选严格摇绳校验，`minInterval = 210ms`，重点适配 160–199 次/分快跳；灵敏度、垫步过滤与防作弊模式均可在设置页调节）。
