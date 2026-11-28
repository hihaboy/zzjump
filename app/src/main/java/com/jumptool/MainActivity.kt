package com.jumptool

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jumptool.camera.CameraBind
import com.jumptool.counter.JumpCounterEngine
import com.jumptool.data.SessionRepository
import com.jumptool.data.estimateAvgSpeed
import com.jumptool.data.estimateCalories
import com.jumptool.pose.FramingStatus
import com.jumptool.pose.PoseAnalyzer
import com.jumptool.tts.JumpTts
import com.jumptool.ui.components.BottomTab
import com.jumptool.ui.components.FlowBottomBar
import com.jumptool.ui.history.HistoryScreen
import com.jumptool.ui.onboarding.OnboardingScreen
import com.jumptool.ui.result.ResultScreen
import com.jumptool.ui.settings.SettingsScreen
import com.jumptool.ui.settings.UserSettings
import com.jumptool.ui.stats.StatsScreen
import com.jumptool.ui.theme.Background
import com.jumptool.ui.theme.FlowStateTheme
import com.jumptool.ui.workout.ONE_MINUTE_MS
import com.jumptool.ui.workout.WorkoutMode
import com.jumptool.ui.workout.WorkoutPhase
import com.jumptool.ui.workout.WorkoutScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference

class MainActivity : ComponentActivity() {

    private var cameraPermissionGranted by mutableStateOf(false)
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        cameraPermissionGranted = granted
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        cameraPermissionGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED

        val app = application as FlowStateApp

        setContent {
            FlowStateTheme {
                FlowStateRoot(
                    repository = app.repository,
                    cameraGranted = cameraPermissionGranted,
                    onRequestCamera = {
                        permissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                )
            }
        }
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
    var isDetecting by remember { mutableStateOf(false) }
    var sessionStartedAt by remember { mutableLongStateOf(System.currentTimeMillis()) }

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
    var announced30s by remember { mutableStateOf(false) }
    var announced50s by remember { mutableStateOf(false) }

    var resultJumps by remember { mutableIntStateOf(0) }
    var resultDuration by remember { mutableLongStateOf(0L) }
    var resultCalories by remember { mutableIntStateOf(0) }
    var resultSpeed by remember { mutableIntStateOf(0) }

    val counter = remember {
        JumpCounterEngine(
            sensitivity = settings.sensitivity,
            strictRopeCheck = settings.strictRopeCheck,
            filterDoubleBounce = settings.filterDoubleBounce,
        )
    }
    val tts = remember {
        JumpTts(context).also { it.enabled = settings.ttsEnabled }
    }
    DisposableEffect(Unit) {
        onDispose { tts.shutdown() }
    }

    fun finishSession(reason: FinishReason) {
        val finalJumps = counter.count
        val finalDuration = if (reason == FinishReason.TimeUp) ONE_MINUTE_MS else durationMs
        jumpCount = finalJumps
        resultJumps = finalJumps
        resultDuration = finalDuration
        resultCalories = estimateCalories(finalDuration, settings.bodyWeightKg)
        resultSpeed = estimateAvgSpeed(finalJumps, finalDuration)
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

    // 倒计时：进入 Countdown 后语音 3/2/1，期间引擎持续预校准基线；播报“开始”立即开启计数不丢首跳
    LaunchedEffect(workoutPhase) {
        if (workoutPhase == WorkoutPhase.Countdown) {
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

    LaunchedEffect(sessions) {
        last7 = repository.last7DaysJumps()
    }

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
            ResultScreen(
                jumpCount = resultJumps,
                durationMs = resultDuration,
                calories = resultCalories,
                avgSpeed = resultSpeed,
                onSave = {
                    scope.launch {
                        repository.save(
                            jumpCount = resultJumps,
                            durationMs = resultDuration,
                            calories = resultCalories,
                            avgSpeed = resultSpeed,
                            startedAt = sessionStartedAt,
                            endedAt = System.currentTimeMillis(),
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
                    }
                },
                onDone = {
                    jumpCount = 0
                    durationMs = 0
                    counter.reset()
                    tts.reset()
                    isRunning = true
                    workoutPhase = WorkoutPhase.Idle
                    sessionStartedAt = System.currentTimeMillis()
                    route = AppRoute.Main
                    tab = BottomTab.Workout
                },
            )
        }

        AppRoute.Main -> {
            Scaffold(
                containerColor = Background,
                bottomBar = {
                    FlowBottomBar(selected = tab, onSelect = { tab = it })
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
                                    if (fullBodyInFrame) {
                                        workoutPhase = WorkoutPhase.Countdown
                                    }
                                },
                                onTogglePause = {
                                    isRunning = !isRunning
                                    counter.onPause()
                                    if (!isRunning) liveJumpsPerMin = 0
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
                                    val next = settings.copy(useFrontCamera = !settings.useFrontCamera)
                                    settings = next
                                    persistSettings(next)
                                },
                                cameraSlot = {
                                    if (cameraGranted) {
                                        CameraWithPose(
                                            useFront = settings.useFrontCamera,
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
                                            onDetecting = { detecting -> isDetecting = detecting },
                                            onFraming = { status -> framingStatus = status },
                                            onLiveSpeed = { speed -> liveJumpsPerMin = speed },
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
                                    counter.updateSensitivity(next.sensitivity)
                                    counter.updateStrictRopeCheck(next.strictRopeCheck)
                                    counter.updateFilterDoubleBounce(next.filterDoubleBounce)
                                    persistSettings(next)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraWithPose(
    useFront: Boolean,
    counter: JumpCounterEngine,
    countingEnabled: Boolean,
    sensitivity: Float,
    strictRopeCheck: Boolean,
    filterDoubleBounce: Boolean,
    onJump: (Int) -> Unit,
    onDetecting: (Boolean) -> Unit,
    onFraming: (FramingStatus) -> Unit,
    onLiveSpeed: (Int) -> Unit,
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
    val detectCb = remember { AtomicReference(onDetecting) }
    val framingCb = remember { AtomicReference(onFraming) }
    val speedCb = remember { AtomicReference(onLiveSpeed) }
    val countingRef = remember { AtomicReference(countingEnabled) }
    jumpCb.set(onJump)
    detectCb.set(onDetecting)
    framingCb.set(onFraming)
    speedCb.set(onLiveSpeed)
    countingRef.set(countingEnabled)

    val analyzer = remember {
        PoseAnalyzer(
            counter = counter,
            onPose = { result ->
                detectCb.get().invoke(result != null && counter.isTracking)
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

    DisposableEffect(useFront, lifecycleOwner) {
        analyzer.isFrontCamera = useFront
        analyzer.countingEnabled = countingEnabled
        cameraBind.bind(lifecycleOwner, previewView, useFront, analyzer)
        onDispose {
            cameraBind.unbind()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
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
