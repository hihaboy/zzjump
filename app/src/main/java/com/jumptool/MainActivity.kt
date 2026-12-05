package com.jumptool

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jumptool.camera.CameraBind
import com.jumptool.counter.JumpCounterEngine
import com.jumptool.data.SessionRepository
import com.jumptool.data.estimateAvgSpeed
import com.jumptool.data.estimateCalories
import com.jumptool.pose.FramingStatus
import com.jumptool.pose.PoseAnalyzer
import com.jumptool.tts.JumpTts
import com.jumptool.update.ReleaseUpdate
import com.jumptool.update.UpdateCheckResult
import com.jumptool.update.UpdateChecker
import com.jumptool.ui.components.BottomTab
import com.jumptool.ui.components.FlowBottomBar
import com.jumptool.ui.history.HistoryScreen
import com.jumptool.ui.i18n.AppLanguage
import com.jumptool.ui.i18n.LocalAppStrings
import com.jumptool.ui.i18n.stringsFor
import com.jumptool.ui.onboarding.OnboardingScreen
import com.jumptool.ui.result.ResultScreen
import com.jumptool.ui.settings.SettingsScreen
import com.jumptool.ui.settings.UserSettings
import com.jumptool.ui.stats.StatsScreen
import com.jumptool.ui.theme.AppThemeMode
import com.jumptool.ui.theme.FlowStateTheme
import com.jumptool.ui.theme.LocalFlowColors
import com.jumptool.ui.workout.ONE_MINUTE_MS
import com.jumptool.ui.workout.WorkoutMode
import com.jumptool.ui.workout.WorkoutPhase
import com.jumptool.ui.workout.WorkoutScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicReference

class MainActivity : ComponentActivity() {

    private var cameraPermissionGranted by mutableStateOf(false)
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        cameraPermissionGranted = granted
    }

    private fun refreshCameraPermission() {
        cameraPermissionGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        refreshCameraPermission()

        val app = application as FlowStateApp

        setContent {
            FlowStateRoot(
                repository = app.repository,
                cameraGranted = cameraPermissionGranted,
                onRequestCamera = {
                    permissionLauncher.launch(Manifest.permission.CAMERA)
                },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        // 从系统设置页手动开启权限返回后立即刷新状态
        refreshCameraPermission()
    }
}

private enum class AppRoute {
    Onboarding,
    Main,
    Result,
}

private enum class FinishReason {
    Manual,
    TimeUp,
    TargetReached,
}

@Composable
private fun FlowStateRoot(
    repository: SessionRepository,
    cameraGranted: Boolean,
    onRequestCamera: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("flow", 0) }

    var settings by remember {
        mutableStateOf(
            UserSettings(
                language = AppLanguage.fromCode(prefs.getString("app_language", AppLanguage.ZH.code)),
                themeMode = AppThemeMode.fromCode(prefs.getString("theme_mode", AppThemeMode.System.code)),
                onboardingDone = prefs.getBoolean("onboarding_done", false),
                useFrontCamera = prefs.getBoolean("use_front", true),
                ttsEnabled = prefs.getBoolean("tts", true),
                sensitivity = prefs.getFloat("sensitivity", 0.65f),
                strictRopeCheck = prefs.getBoolean("strict_rope_check", false),
                filterDoubleBounce = prefs.getBoolean("filter_double_bounce", true),
                bodyWeightKg = prefs.getFloat("weight", 60f),
            ),
        )
    }

    fun persistSettings(s: UserSettings) {
        prefs.edit()
            .putString("app_language", s.language.code)
            .putString("theme_mode", s.themeMode.code)
            .putBoolean("onboarding_done", s.onboardingDone)
            .putBoolean("use_front", s.useFrontCamera)
            .putBoolean("tts", s.ttsEnabled)
            .putFloat("sensitivity", s.sensitivity)
            .putBoolean("strict_rope_check", s.strictRopeCheck)
            .putBoolean("filter_double_bounce", s.filterDoubleBounce)
            .putFloat("weight", s.bodyWeightKg)
            .apply()
    }

    var route by remember {
        mutableStateOf(if (settings.onboardingDone) AppRoute.Main else AppRoute.Onboarding)
    }
    var tab by remember { mutableStateOf(BottomTab.Workout) }

    var jumpCount by remember { mutableIntStateOf(0) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var liveJumpsPerMin by remember { mutableIntStateOf(0) }
    var isRunning by remember { mutableStateOf(true) }
    var sessionStartedAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var sessionEndedAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var isSavingSession by remember { mutableStateOf(false) }

    // 训练阶段 + 计时/计数模式 + 倒计时 + 全身入镜校验
    var workoutPhase by remember { mutableStateOf(WorkoutPhase.Idle) }
    var workoutMode by remember {
        mutableStateOf(
            when (prefs.getString("workout_mode", "one_minute")) {
                "free" -> WorkoutMode.Free
                "fixed_count" -> WorkoutMode.FixedCount
                else -> WorkoutMode.OneMinute
            },
        )
    }
    var targetCount by remember {
        mutableIntStateOf(prefs.getInt("target_count", 180).coerceIn(10, 990))
    }
    var countdownValue by remember { mutableIntStateOf(3) }
    var framingStatus by remember { mutableStateOf(FramingStatus.NO_PERSON) }
    val fullBodyInFrame = framingStatus == FramingStatus.READY
    var cameraError by remember { mutableStateOf(false) }
    var cameraBindAttempt by remember { mutableIntStateOf(0) }
    var announced30s by remember { mutableStateOf(false) }
    var announced50s by remember { mutableStateOf(false) }

    var resultJumps by remember { mutableIntStateOf(0) }
    var resultDuration by remember { mutableLongStateOf(0L) }
    var resultCalories by remember { mutableIntStateOf(0) }
    var resultSpeed by remember { mutableIntStateOf(0) }

    // 在线更新状态
    var availableUpdate by remember { mutableStateOf<ReleaseUpdate?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateStatusText by remember { mutableStateOf<String?>(null) }
    var isDownloadingUpdate by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var downloadDetail by remember { mutableStateOf("") }
    var downloadErrorMsg by remember { mutableStateOf<String?>(null) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var pendingInstallFile by remember { mutableStateOf<File?>(null) }
    var needInstallPermissionHint by remember { mutableStateOf(false) }

    // 下载安装包期间保持屏幕常亮，避免在设置页息屏后被系统冻结后台网络
    DisposableEffect(isDownloadingUpdate) {
        val window = (context as? Activity)?.window
        if (isDownloadingUpdate) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            if (isDownloadingUpdate) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    fun triggerUpdateCheck(manual: Boolean) {
        if (isCheckingUpdate) return
        scope.launch {
            isCheckingUpdate = true
            if (manual) updateStatusText = null
            when (val res = UpdateChecker.checkLatestRelease(BuildConfig.VERSION_NAME)) {
                is UpdateCheckResult.Available -> {
                    availableUpdate = res.update
                    updateStatusText = stringsFor(settings.language).formatFoundNewVersion(res.update.tagName)
                    showUpdateDialog = true
                }
                UpdateCheckResult.UpToDate -> {
                    if (manual) {
                        updateStatusText = stringsFor(settings.language).alreadyUpToDate
                    }
                }
                is UpdateCheckResult.Error -> {
                    if (manual) {
                        updateStatusText = stringsFor(settings.language).updateCheckFailed
                    }
                }
            }
            isCheckingUpdate = false
        }
    }

    // 启动时静默检查一次新版本
    LaunchedEffect(Unit) {
        triggerUpdateCheck(manual = false)
    }

    val counter = remember {
        JumpCounterEngine(
            sensitivity = settings.sensitivity,
            strictRopeCheck = settings.strictRopeCheck,
            filterDoubleBounce = settings.filterDoubleBounce,
        )
    }
    val tts = remember {
        JumpTts(context, settings.language).also { it.enabled = settings.ttsEnabled }
    }
    LaunchedEffect(settings.language) {
        tts.updateLanguage(settings.language)
    }
    DisposableEffect(Unit) {
        onDispose { tts.shutdown() }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                // 切后台或来电时自动中止倒计时/暂停训练，避免后台空走计时器
                if (workoutPhase == WorkoutPhase.Countdown) {
                    workoutPhase = WorkoutPhase.Idle
                } else if (workoutPhase == WorkoutPhase.Running && isRunning) {
                    isRunning = false
                    liveJumpsPerMin = 0
                    counter.onPause()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun finishSession(reason: FinishReason) {
        // 幂等守卫：防止定时器到点、计数达标与手动结束在临界时刻并发触发两次结算
        if (route == AppRoute.Result || workoutPhase == WorkoutPhase.Idle) return
        val finalJumps = counter.count
        val finalDuration = if (reason == FinishReason.TimeUp) ONE_MINUTE_MS else durationMs
        jumpCount = finalJumps
        resultJumps = finalJumps
        resultDuration = finalDuration
        resultCalories = estimateCalories(finalDuration, settings.bodyWeightKg)
        resultSpeed = estimateAvgSpeed(finalJumps, finalDuration)
        sessionEndedAt = System.currentTimeMillis()
        isSavingSession = false
        isRunning = false
        liveJumpsPerMin = 0
        announced30s = false
        announced50s = false
        workoutPhase = WorkoutPhase.Idle
        when (reason) {
            FinishReason.TimeUp -> tts.speakTimeUp(finalJumps)
            FinishReason.TargetReached -> tts.speakTargetReached(finalJumps)
            FinishReason.Manual -> tts.speakSessionComplete(finalJumps)
        }
        route = AppRoute.Result
    }

    // 会话计时：仅在 Running 且未暂停时走表；1 分钟模式下触发 30秒/50秒提醒与 60秒自动停止
    LaunchedEffect(isRunning, workoutPhase, route, tab, workoutMode) {
        if (route == AppRoute.Main && tab == BottomTab.Workout &&
            workoutPhase == WorkoutPhase.Running && isRunning
        ) {
            val anchor = System.currentTimeMillis() - durationMs
            while (true) {
                val elapsed = System.currentTimeMillis() - anchor
                if (workoutMode == WorkoutMode.OneMinute) {
                    if (!announced30s && elapsed >= 30_000L && elapsed < ONE_MINUTE_MS) {
                        announced30s = true
                        tts.speakTimeMark(30)
                    }
                    if (!announced50s && elapsed >= 50_000L && elapsed < ONE_MINUTE_MS) {
                        announced50s = true
                        tts.speakTimeMark(50)
                    }
                    if (elapsed >= ONE_MINUTE_MS) {
                        durationMs = ONE_MINUTE_MS
                        finishSession(FinishReason.TimeUp)
                        break
                    }
                }
                durationMs = elapsed
                delay(100)
            }
        }
    }

    // 倒计时：绑定 route 与 tab，若中途离开训练页立即取消倒计时避免后台误启动
    LaunchedEffect(workoutPhase, route, tab) {
        if (workoutPhase == WorkoutPhase.Countdown &&
            route == AppRoute.Main && tab == BottomTab.Workout
        ) {
            jumpCount = 0
            durationMs = 0
            liveJumpsPerMin = 0
            announced30s = false
            announced50s = false
            counter.reset()
            tts.reset()
            for (n in 3 downTo 1) {
                countdownValue = n
                tts.speakCountdown(n)
                delay(1000)
            }
            countdownValue = 0
            tts.speakGo()
            sessionStartedAt = System.currentTimeMillis()
            isRunning = true
            workoutPhase = WorkoutPhase.Running
        }
    }

    val sessions by repository.observeSessions().collectAsState(initial = emptyList())
    val totalJumps by repository.observeTotalJumps().collectAsState(initial = 0)
    val totalDuration by repository.observeTotalDuration().collectAsState(initial = 0L)
    val sessionCount by repository.observeSessionCount().collectAsState(initial = 0)
    val bestJumps by repository.observeBestJumps().collectAsState(initial = 0)
    var last7 by remember { mutableStateOf(List(7) { "·" to 0 }) }

    LaunchedEffect(sessions, settings.language) {
        last7 = repository.last7DaysJumps(english = settings.language == AppLanguage.EN)
    }

    FlowStateTheme(themeMode = settings.themeMode) {
        CompositionLocalProvider(LocalAppStrings provides stringsFor(settings.language)) {
            when (route) {
            AppRoute.Onboarding -> {
                OnboardingScreen(
                    onReady = {
                        val next = settings.copy(onboardingDone = true)
                        settings = next
                        persistSettings(next)
                        jumpCount = 0
                        durationMs = 0
                        isRunning = true
                        workoutPhase = WorkoutPhase.Idle
                        sessionStartedAt = System.currentTimeMillis()
                        counter.reset()
                        tts.reset()
                        route = AppRoute.Main
                        tab = BottomTab.Workout
                        if (!cameraGranted) onRequestCamera()
                    },
                    language = settings.language,
                    onLanguageChange = { lang ->
                        val next = settings.copy(language = lang)
                        settings = next
                        tts.updateLanguage(lang)
                        persistSettings(next)
                    },
                    cameraGranted = cameraGranted,
                    onRequestCamera = onRequestCamera,
                    soundEnabled = settings.ttsEnabled,
                    onSoundChange = {
                        val next = settings.copy(ttsEnabled = it)
                        settings = next
                        tts.enabled = it
                        persistSettings(next)
                    },
                )
            }

        AppRoute.Result -> {
            val exitResultToWorkout = {
                jumpCount = 0
                durationMs = 0
                counter.reset()
                tts.reset()
                isRunning = true
                workoutPhase = WorkoutPhase.Idle
                sessionStartedAt = System.currentTimeMillis()
                route = AppRoute.Main
                tab = BottomTab.Workout
            }
            BackHandler(onBack = exitResultToWorkout)
            ResultScreen(
                jumpCount = resultJumps,
                durationMs = resultDuration,
                calories = resultCalories,
                avgSpeed = resultSpeed,
                onSave = {
                    if (isSavingSession) return@ResultScreen
                    isSavingSession = true
                    scope.launch {
                        try {
                            repository.save(
                                jumpCount = resultJumps,
                                durationMs = resultDuration,
                                calories = resultCalories,
                                avgSpeed = resultSpeed,
                                startedAt = sessionStartedAt,
                                endedAt = sessionEndedAt,
                            )
                            jumpCount = 0
                            durationMs = 0
                            counter.reset()
                            tts.reset()
                            isRunning = true
                            workoutPhase = WorkoutPhase.Idle
                            sessionStartedAt = System.currentTimeMillis()
                            route = AppRoute.Main
                            tab = BottomTab.History
                        } finally {
                            isSavingSession = false
                        }
                    }
                },
                onDone = exitResultToWorkout,
            )
        }

        AppRoute.Main -> {
            Scaffold(
                containerColor = LocalFlowColors.current.background,
                bottomBar = {
                    FlowBottomBar(
                        selected = tab,
                        onSelect = { nextTab ->
                            if (tab == BottomTab.Workout && nextTab != BottomTab.Workout) {
                                // 离开训练页时自动取消倒计时或暂停训练，防止后台状态失步
                                if (workoutPhase == WorkoutPhase.Countdown) {
                                    workoutPhase = WorkoutPhase.Idle
                                } else if (workoutPhase == WorkoutPhase.Running && isRunning) {
                                    isRunning = false
                                    liveJumpsPerMin = 0
                                    counter.onPause()
                                }
                            }
                            tab = nextTab
                        },
                    )
                },
            ) { padding ->
                Box(modifier = Modifier.padding(padding)) {
                    when (tab) {
                        BottomTab.Workout -> {
                            WorkoutScreen(
                                phase = workoutPhase,
                                mode = workoutMode,
                                targetCount = targetCount,
                                jumpCount = jumpCount,
                                durationMs = durationMs,
                                jumpsPerMin = if (workoutPhase == WorkoutPhase.Running && isRunning) {
                                    liveJumpsPerMin
                                } else {
                                    0
                                },
                                countdownValue = countdownValue,
                                fullBodyInFrame = fullBodyInFrame,
                                cameraGranted = cameraGranted,
                                cameraError = cameraError,
                                framingStatus = framingStatus,
                                isRunningActive = isRunning,
                                onSelectMode = { m ->
                                    workoutMode = m
                                    val key = when (m) {
                                        WorkoutMode.OneMinute -> "one_minute"
                                        WorkoutMode.FixedCount -> "fixed_count"
                                        WorkoutMode.Free -> "free"
                                    }
                                    prefs.edit().putString("workout_mode", key).apply()
                                },
                                onTargetCountChange = { v ->
                                    val clamped = v.coerceIn(10, 990)
                                    targetCount = clamped
                                    prefs.edit().putInt("target_count", clamped).apply()
                                },
                                onStart = {
                                    if (cameraGranted && !cameraError && fullBodyInFrame) {
                                        workoutPhase = WorkoutPhase.Countdown
                                    }
                                },
                                onRequestCamera = onRequestCamera,
                                onRetryCamera = {
                                    cameraError = false
                                    cameraBindAttempt += 1
                                },
                                onOpenSettings = {
                                    val intent = Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:${context.packageName}"),
                                    ).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    runCatching { context.startActivity(intent) }
                                },
                                onTogglePause = {
                                    val nextRunning = !isRunning
                                    isRunning = nextRunning
                                    if (!nextRunning) {
                                        // 仅在进入暂停时清理空中态；暂停期持续预校准，继续时保留已校准基线
                                        counter.onPause()
                                        liveJumpsPerMin = 0
                                    }
                                },
                                onReset = {
                                    jumpCount = 0
                                    durationMs = 0
                                    liveJumpsPerMin = 0
                                    announced30s = false
                                    announced50s = false
                                    sessionStartedAt = System.currentTimeMillis()
                                    counter.reset()
                                    tts.reset()
                                    isRunning = true
                                    workoutPhase = WorkoutPhase.Idle
                                },
                                onStop = { finishSession(FinishReason.Manual) },
                                onSwitchCamera = {
                                    counter.onPause()
                                    framingStatus = FramingStatus.NO_PERSON
                                    val next = settings.copy(useFrontCamera = !settings.useFrontCamera)
                                    settings = next
                                    persistSettings(next)
                                },
                                cameraSlot = {
                                    if (cameraGranted) {
                                        CameraWithPose(
                                            useFront = settings.useFrontCamera,
                                            bindAttempt = cameraBindAttempt,
                                            counter = counter,
                                            countingEnabled = workoutPhase == WorkoutPhase.Running && isRunning,
                                            sensitivity = settings.sensitivity,
                                            strictRopeCheck = settings.strictRopeCheck,
                                            filterDoubleBounce = settings.filterDoubleBounce,
                                            onJump = { c ->
                                                jumpCount = c
                                                if (workoutMode == WorkoutMode.FixedCount &&
                                                    workoutPhase == WorkoutPhase.Running &&
                                                    isRunning &&
                                                    c >= targetCount
                                                ) {
                                                    finishSession(FinishReason.TargetReached)
                                                } else {
                                                    tts.onCount(c)
                                                }
                                            },
                                            onFraming = { status -> framingStatus = status },
                                            onLiveSpeed = { speed -> liveJumpsPerMin = speed },
                                            onBindResult = { err -> cameraError = err != null },
                                        )
                                    }
                                },
                            )
                        }

                        BottomTab.History -> {
                            HistoryScreen(
                                sessions = sessions,
                                totalJumps = totalJumps,
                                totalDurationMs = totalDuration,
                                last7Days = last7,
                            )
                        }

                        BottomTab.Stats -> {
                            val avg = if (sessionCount > 0) totalJumps / sessionCount else 0
                            StatsScreen(
                                totalJumps = totalJumps,
                                sessionCount = sessionCount,
                                bestSessionJumps = bestJumps,
                                avgJumpsPerSession = avg,
                            )
                        }

                        BottomTab.Profile -> {
                            SettingsScreen(
                                settings = settings,
                                onChange = { next ->
                                    settings = next
                                    tts.enabled = next.ttsEnabled
                                    tts.updateLanguage(next.language)
                                    counter.updateSensitivity(next.sensitivity)
                                    counter.updateStrictRopeCheck(next.strictRopeCheck)
                                    counter.updateFilterDoubleBounce(next.filterDoubleBounce)
                                    persistSettings(next)
                                },
                                updateStatusText = updateStatusText,
                                isCheckingUpdate = isCheckingUpdate,
                                onCheckUpdate = { triggerUpdateCheck(manual = true) },
                            )
                        }
                    }
                }
            }
        }
        }

        // 在线更新弹窗（发现新版本时展示，支持滚动说明、可取消下载、未知来源权限引导与浏览器兜底）
        val update = availableUpdate
        if (showUpdateDialog && update != null) {
            val s = LocalAppStrings.current
            val c = LocalFlowColors.current
            val sizeMb = if (update.apkSizeBytes > 0L) {
                " · %.1f MB".format(update.apkSizeBytes / (1024f * 1024f))
            } else {
                ""
            }
            AlertDialog(
                onDismissRequest = {
                    if (!isDownloadingUpdate) {
                        showUpdateDialog = false
                        needInstallPermissionHint = false
                    }
                },
                containerColor = c.surfaceContainer,
                titleContentColor = c.onSurface,
                textContentColor = c.onSurfaceVariant,
                title = {
                    Text(
                        text = "${s.updateAvailableTitle} ${update.tagName}$sizeMb",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                    )
                },
                text = {
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            Text(
                                text = update.notes.ifBlank { s.updateDefaultNotes },
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                            )
                        }
                        if (isDownloadingUpdate) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = if (downloadDetail.isNotBlank()) downloadDetail else s.updateDownloading,
                                color = c.accentText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { downloadProgress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                                color = c.accentText,
                                trackColor = c.surfaceContainerHigh,
                            )
                        } else if (needInstallPermissionHint) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = s.updateNeedInstallPerm,
                                color = c.accentText,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                            )
                        } else if (downloadErrorMsg != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "${s.updateDownloadFailed}（$downloadErrorMsg）",
                                color = androidx.compose.ui.graphics.Color(0xFFE53935),
                                fontSize = 12.sp,
                            )
                        }
                    }
                },
                confirmButton = {
                    val readyFile = pendingInstallFile?.takeIf { it.exists() }
                    TextButton(
                        enabled = !isDownloadingUpdate,
                        onClick = {
                            // 若已下载完成（如刚从未知来源授权页返回），直接尝试安装免重复下载
                            if (readyFile != null) {
                                if (!UpdateChecker.canInstallApk(context)) {
                                    needInstallPermissionHint = true
                                    UpdateChecker.openUnknownSourcesSettings(context)
                                } else {
                                    needInstallPermissionHint = false
                                    showUpdateDialog = false
                                    if (!UpdateChecker.installApk(context, readyFile)) {
                                        UpdateChecker.openInBrowser(context, update.releaseUrl)
                                    }
                                }
                                return@TextButton
                            }
                            val apkUrl = update.apkUrl
                            if (apkUrl.isNullOrBlank()) {
                                UpdateChecker.openInBrowser(context, update.releaseUrl)
                                showUpdateDialog = false
                                return@TextButton
                            }
                            downloadJob = scope.launch {
                                isDownloadingUpdate = true
                                downloadErrorMsg = null
                                needInstallPermissionHint = false
                                downloadProgress = 0f
                                downloadDetail = s.updateDownloading
                                try {
                                    val res = UpdateChecker.downloadApk(
                                        context = context,
                                        url = apkUrl,
                                        fileName = update.apkName,
                                        expectedSizeBytes = update.apkSizeBytes,
                                        expectedSha256 = update.apkSha256,
                                    ) { done, total ->
                                        val mbDone = done / (1024f * 1024f)
                                        if (total > 0L) {
                                            val pct = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                            val mbTotal = total / (1024f * 1024f)
                                            downloadProgress = pct
                                            downloadDetail = "${(pct * 100).toInt()}% · %.1f / %.1f MB".format(mbDone, mbTotal)
                                        } else {
                                            downloadDetail = "%.1f MB".format(mbDone)
                                        }
                                    }
                                    res.onSuccess { file ->
                                        pendingInstallFile = file
                                        if (!UpdateChecker.canInstallApk(context)) {
                                            needInstallPermissionHint = true
                                            UpdateChecker.openUnknownSourcesSettings(context)
                                        } else {
                                            showUpdateDialog = false
                                            if (!UpdateChecker.installApk(context, file)) {
                                                UpdateChecker.openInBrowser(context, update.releaseUrl)
                                            }
                                        }
                                    }.onFailure { err ->
                                        downloadErrorMsg = err.message?.takeIf { it.isNotBlank() }
                                            ?: err::class.java.simpleName
                                    }
                                } catch (_: CancellationException) {
                                    downloadDetail = ""
                                    downloadProgress = 0f
                                } finally {
                                    isDownloadingUpdate = false
                                    downloadJob = null
                                }
                            }
                        },
                    ) {
                        Text(
                            text = if (readyFile != null) s.updateInstallNow else s.updateDownloadNow,
                            color = c.accentText,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                },
                dismissButton = {
                    if (isDownloadingUpdate) {
                        TextButton(
                            onClick = {
                                downloadJob?.cancel()
                                downloadJob = null
                                isDownloadingUpdate = false
                            },
                        ) {
                            Text(s.updateCancel, color = c.onSurfaceVariant)
                        }
                    } else {
                        Row {
                            TextButton(
                                onClick = {
                                    UpdateChecker.openInBrowser(context, update.apkUrl ?: update.releaseUrl)
                                    showUpdateDialog = false
                                },
                            ) {
                                Text(s.updateOpenBrowser, color = c.onSurfaceVariant)
                            }
                            TextButton(
                                onClick = {
                                    showUpdateDialog = false
                                    needInstallPermissionHint = false
                                },
                            ) {
                                Text(s.updateLater, color = c.onSurfaceMuted)
                            }
                        }
                    }
                },
            )
        }
        }
    }
}

@Composable
private fun CameraWithPose(
    useFront: Boolean,
    bindAttempt: Int,
    counter: JumpCounterEngine,
    countingEnabled: Boolean,
    sensitivity: Float,
    strictRopeCheck: Boolean,
    filterDoubleBounce: Boolean,
    onJump: (Int) -> Unit,
    onFraming: (FramingStatus) -> Unit,
    onLiveSpeed: (Int) -> Unit,
    onBindResult: (Throwable?) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraBind = remember { CameraBind(context) }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            keepScreenOn = true
        }
    }

    val jumpCb = remember { AtomicReference(onJump) }
    val framingCb = remember { AtomicReference(onFraming) }
    val speedCb = remember { AtomicReference(onLiveSpeed) }
    val countingRef = remember { AtomicReference(countingEnabled) }
    val bindResultCb = remember { AtomicReference(onBindResult) }
    jumpCb.set(onJump)
    framingCb.set(onFraming)
    speedCb.set(onLiveSpeed)
    countingRef.set(countingEnabled)
    bindResultCb.set(onBindResult)

    val analyzer = remember {
        PoseAnalyzer(
            counter = counter,
            onPose = { result ->
                framingCb.get().invoke(result?.framingStatus ?: FramingStatus.NO_PERSON)
                speedCb.get().invoke(if (countingRef.get()) counter.currentJumpsPerMin() else 0)
            },
            onJump = { c -> jumpCb.get().invoke(c) },
        )
    }

    LaunchedEffect(sensitivity) {
        counter.updateSensitivity(sensitivity)
    }
    LaunchedEffect(strictRopeCheck) {
        counter.updateStrictRopeCheck(strictRopeCheck)
    }
    LaunchedEffect(filterDoubleBounce) {
        counter.updateFilterDoubleBounce(filterDoubleBounce)
    }
    LaunchedEffect(countingEnabled) {
        analyzer.countingEnabled = countingEnabled
    }

    DisposableEffect(useFront, lifecycleOwner, bindAttempt) {
        analyzer.isFrontCamera = useFront
        analyzer.countingEnabled = countingEnabled
        cameraBind.bind(lifecycleOwner, previewView, useFront, analyzer) { err ->
            bindResultCb.get().invoke(err)
        }
        onDispose {
            cameraBind.unbind()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            counter.onPause()
            framingCb.get().invoke(FramingStatus.NO_PERSON)
            speedCb.get().invoke(0)
            cameraBind.shutdown()
            analyzer.close()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
