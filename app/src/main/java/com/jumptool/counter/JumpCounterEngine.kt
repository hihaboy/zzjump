package com.jumptool.counter

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot

/**
 * 单帧姿态采样输入（像素坐标系：y 向下为正，单调递增时间戳）
 */
data class PoseSample(
    val timestampMs: Long,
    val leftShoulderY: Float,
    val rightShoulderY: Float,
    val leftShoulderConf: Float,
    val rightShoulderConf: Float,
    val leftHipY: Float,
    val rightHipY: Float,
    val leftHipConf: Float,
    val rightHipConf: Float,
    val leftAnkleY: Float = 0f,
    val rightAnkleY: Float = 0f,
    val leftAnkleConf: Float = 0f,
    val rightAnkleConf: Float = 0f,
    val leftWristX: Float = 0f,
    val leftWristY: Float = 0f,
    val leftWristConf: Float = 0f,
    val rightWristX: Float = 0f,
    val rightWristY: Float = 0f,
    val rightWristConf: Float = 0f,
)

/**
 * 跳绳计数引擎（参照天天跳绳：躯干重心主信号 + 脚踝/手腕协同防误计 + 三态峰谷滞回 + 垫步过滤）
 *
 * 1. 主信号：双肩中点与双髋中点融合，以慢速平滑的躯干高度（hip - shoulder）归一化；
 *    兼容并脚跳、交替脚跳、拳击步与 160–199 次/分高速小幅跳。
 * 2. 帧率自适应轻滤波（tau=16ms）：按真实帧间隔 dt 计算权重，降低 3–4Hz 波形衰减。
 * 3. 三态峰谷滞回状态机（GROUND -> AIR -> LANDING -> GROUND）：
 *    - AIR 确认波峰回落即刻处理并转入 LANDING 追踪真实谷底，杜绝单跳重计与半空重锚漏跳。
 * 4. 垫步（一摇两跳）双特征过滤（默认开启）：
 *    - 特征 A（等高垫步）：独立追踪手腕摇绳周期 T_wrist 与身体起跳周期 T_body，
 *      若 T_wrist / T_body >= 1.50（手摇 1 圈、脚跳 2 次）且本次跳前未完成新摇绳周期，判为垫步不计入；
 *    - 特征 B（高低垫步/遮挡兜底）：未明确处于 1:1 摇绳时，主跳后 550ms 内紧跟的矮回弹
 *      （<= 主跳 70%）判为垫步不计入，且最多连续抑制 1 次防止误杀疲劳降幅。
 */
class JumpCounterEngine(
    /** 灵敏度 0..1，越高阈值越低（越容易触发计数） */
    sensitivity: Float = 0.65f,
    /** 是否开启严格摇绳防作弊校验（默认关闭：温和防误计，空手跳亦可测） */
    strictRopeCheck: Boolean = false,
    /** 是否开启垫步过滤（跳 2 次、绳 1 次只算 1 次，默认开启） */
    filterDoubleBounce: Boolean = true,
) {
    enum class State { GROUND, AIR, LANDING }

    private var baseRiseThreshold: Float = mapSensitivity(sensitivity)
    private var strictRopeCheckEnabled: Boolean = strictRopeCheck
    private var filterDoubleBounceEnabled: Boolean = filterDoubleBounce

    // 生理与防抖约束（重点优化 160–199 次/分，同时保留至 ~285 次/分瞬时冲刺余量）
    private val minIntervalMs: Long = 210L      // 约 285 次/分上限，强抑制落地微弹重计
    private val minAirMs: Long = 35L            // 过滤单帧毛刺
    private val maxAirMs: Long = 1000L          // 超时强制复位，防 AIR 死锁
    private val maxLandingMs: Long = 150L       // LANDING 态落稳超时，防止停跳后滞留
    private val gapResetMs: Long = 450L         // 丢帧/卡顿超时重置瞬态
    private val stationaryHoldMs: Long = 350L   // 静止超过该时长后才允许基线缓慢上漂
    private val doubleBounceWindowMs: Long = 550L // 垫步回弹最大间隔窗口

    // 关键点置信度门槛
    private val minTorsoConf: Float = 0.35f
    private val minAnkleConf: Float = 0.45f
    private val minWristConf: Float = 0.40f
    private val maxMissedFrames: Int = 10

    // 滤波时间常数（毫秒）
    private val signalTauMs: Float = 16f
    private val torsoScaleTauMs: Float = 800f
    private val calibrateBaselineTauMs: Float = 180f
    private val stationaryDriftTauMs: Float = 650f

    // 手腕摇绳周期识别门槛（相对躯干高度）
    private val minWristCycleAmp: Float = 0.045f

    var count: Int = 0
        private set
    var doubleBounceFilteredCount: Int = 0
        private set
    var state: State = State.GROUND
        private set
    var lastSignal: Float = 0f
        private set
    var isTracking: Boolean = false
        private set
    var isWristSwinging: Boolean = false
        private set

    // 滤波后的关键点位置与躯干尺度
    private var filteredBodyY: Float? = null
    private var filteredShoulderY: Float? = null
    private var filteredHipY: Float? = null
    private var smoothTorsoLen: Float? = null

    // 地面参考基线（y 越大越低）
    private var groundY: Float? = null
    private var groundShoulderY: Float? = null
    private var groundHipY: Float? = null
    private var groundTopAnkleY: Float? = null

    // 空中态极值与协同观测
    private var airStartMs: Long = 0L
    private var apexY: Float = 0f
    private var peakShoulderRise: Float = 0f
    private var peakHipRise: Float = 0f
    private var peakAnkleRise: Float = 0f
    private var airAnkleValidFrames: Int = 0
    private var airWristSwingingSeen: Boolean = false

    // LANDING 态谷底追踪
    private var landingStartMs: Long = 0L
    private var valleyY: Float = 0f
    private var valleyShoulderY: Float = 0f
    private var valleyHipY: Float = 0f
    private var valleyTopAnkleY: Float? = null

    // 时间与速度状态
    private var prevBodyY: Float? = null
    private var prevTimestampMs: Long = 0L
    private var lastCountAtMs: Long = 0L
    private var lastAnyHopAtMs: Long = 0L
    private var lastCountedAmp: Float = 0f
    private var suppressedSinceLastCount: Boolean = false
    private var stationarySinceMs: Long = 0L
    private var missedFrames: Int = 0

    // 手腕摇绳能量与周期追踪（相对髋部，排除全身上下弹跳的刚体位移）
    private var prevLeftWristX: Float? = null
    private var prevLeftWristRelY: Float? = null
    private var prevRightWristX: Float? = null
    private var prevRightWristRelY: Float? = null
    private var wristSwingEnergy: Float = 0f
    private var lastWristVisibleMs: Long = 0L

    private var filteredRelWristY: Float? = null
    private var wristGoingDown: Boolean = true
    private var wristExtremeY: Float = 0f
    private var lastWristTurnMs: Long = 0L
    private val recentWristPeriods = ArrayDeque<Long>()
    private val recentHopIntervals = ArrayDeque<Long>()

    // 动态阈值与实时跳频滑窗
    private val recentAmplitudes = ArrayDeque<Float>()
    private val recentJumpTimes = ArrayDeque<Long>()

    fun updateSensitivity(sensitivity: Float) {
        baseRiseThreshold = mapSensitivity(sensitivity)
    }

    fun updateStrictRopeCheck(enabled: Boolean) {
        strictRopeCheckEnabled = enabled
    }

    fun updateFilterDoubleBounce(enabled: Boolean) {
        filterDoubleBounceEnabled = enabled
    }

    /** 完整重置（新会话/清零） */
    fun reset() {
        count = 0
        doubleBounceFilteredCount = 0
        lastCountAtMs = 0L
        lastAnyHopAtMs = 0L
        lastCountedAmp = 0f
        suppressedSinceLastCount = false
        recentAmplitudes.clear()
        recentJumpTimes.clear()
        recentWristPeriods.clear()
        recentHopIntervals.clear()
        resetTrackingState()
    }

    /** 暂停或切换摄像头时调用：保留已有计数，清空空中/落地瞬态与历史时间戳 */
    fun onPause() {
        lastAnyHopAtMs = 0L
        suppressedSinceLastCount = false
        recentWristPeriods.clear()
        recentHopIntervals.clear()
        resetTrackingState()
    }

    /** 帧丢失通知（人物暂时出画或检测失败） */
    fun onMissedFrame(timestampMs: Long) {
        missedFrames++
        if (missedFrames > maxMissedFrames) {
            isTracking = false
        }
        if (prevTimestampMs > 0L && timestampMs - prevTimestampMs > gapResetMs) {
            resetTransientForGap()
        }
    }

    /** 倒计时/准备阶段预校准：持续跟踪站姿基线与躯干尺度，不触发计数 */
    fun calibrate(sample: PoseSample) {
        processFrame(sample, countingEnabled = false)
    }

    /**
     * 计数阶段喂入一帧姿态采样
     * @return 若本帧确认一次有效跳跃（count + 1）返回 true
     */
    fun onFrame(sample: PoseSample): Boolean {
        return processFrame(sample, countingEnabled = true)
    }

    /**
     * 基于近 4 秒滑窗计算实时跳频（次/分），适配 160–199 次/分变速反馈，停跳超 2.5 秒归零
     */
    fun currentJumpsPerMin(nowMs: Long = prevTimestampMs): Int {
        if (nowMs <= 0L || recentJumpTimes.isEmpty()) return 0
        while (recentJumpTimes.isNotEmpty() && nowMs - recentJumpTimes.first() > 4000L) {
            recentJumpTimes.removeFirst()
        }
        if (recentJumpTimes.isEmpty()) return 0
        if (nowMs - recentJumpTimes.last() > 2500L) return 0
        if (recentJumpTimes.size < 2) return 0
        val spanMs = (recentJumpTimes.last() - recentJumpTimes.first()).coerceAtLeast(200L)
        return ((recentJumpTimes.size - 1) * 60_000L / spanMs).toInt().coerceIn(0, 320)
    }

    private fun processFrame(sample: PoseSample, countingEnabled: Boolean): Boolean {
        val shoulderY = mergePair(
            sample.leftShoulderY,
            sample.leftShoulderConf,
            sample.rightShoulderY,
            sample.rightShoulderConf,
            minTorsoConf,
        )
        val hipY = mergePair(
            sample.leftHipY,
            sample.leftHipConf,
            sample.rightHipY,
            sample.rightHipConf,
            minTorsoConf,
        )
        if (shoulderY == null || hipY == null) {
            onMissedFrame(sample.timestampMs)
            return false
        }

        val rawTorsoLen = hipY - shoulderY
        if (rawTorsoLen < 20f) {
            onMissedFrame(sample.timestampMs)
            return false
        }

        missedFrames = 0
        isTracking = true

        val ts = sample.timestampMs
        val rawDt = if (prevTimestampMs > 0L) ts - prevTimestampMs else 33L
        if (prevTimestampMs > 0L && rawDt < 0L) {
            return false
        }
        if (prevTimestampMs > 0L && rawDt > gapResetMs) {
            resetTransientForGap()
        }
        val dtMs = rawDt.coerceIn(5L, 250L)
        val dtSec = dtMs / 1000f

        // 1) 慢速更新躯干基准尺度（弯腰压缩时不污染基准尺度）
        val prevScale = smoothTorsoLen
        val torsoLen = if (prevScale == null) {
            rawTorsoLen
        } else {
            val ratio = rawTorsoLen / prevScale
            if (ratio in 0.72f..1.35f) {
                val a = timeAlpha(dtMs, torsoScaleTauMs)
                a * rawTorsoLen + (1f - a) * prevScale
            } else {
                prevScale
            }
        }
        smoothTorsoLen = torsoLen
        val torsoRatio = rawTorsoLen / torsoLen

        // 2) 帧率自适应轻滤波：主信号为肩/髋中点融合
        val rawBodyY = 0.5f * (shoulderY + hipY)
        val sigAlpha = timeAlpha(dtMs, signalTauMs)
        val curShoulderY = lerp(filteredShoulderY, shoulderY, sigAlpha)
        val curHipY = lerp(filteredHipY, hipY, sigAlpha)
        val curBodyY = lerp(filteredBodyY, rawBodyY, sigAlpha)
        filteredShoulderY = curShoulderY
        filteredHipY = curHipY
        filteredBodyY = curBodyY

        // 归一化垂直速度（向上为正，单位：躯干高度/秒）
        val velUpNorm = if (prevBodyY != null && prevTimestampMs > 0L && rawDt <= gapResetMs) {
            ((prevBodyY!! - curBodyY) / dtSec) / torsoLen
        } else {
            0f
        }
        prevBodyY = curBodyY
        prevTimestampMs = ts

        // 3) 脚踝最高点（双脚中 y 更小者，兼容交替脚跳/拳击步）
        val topAnkleY = pickHighestAnkle(sample)

        // 4) 手腕摇绳能量与周期追踪（排除整体起跳位移，仅看相对髋部运动）
        updateWristSwingAndCycle(sample, curShoulderY, curHipY, torsoLen, dtMs, dtSec, ts)

        // 5) 预校准模式（Idle / Countdown）：持续锁定站姿基线，不计数
        if (!countingEnabled) {
            val calAlpha = timeAlpha(dtMs, calibrateBaselineTauMs)
            groundY = lerp(groundY, curBodyY, calAlpha)
            groundShoulderY = lerp(groundShoulderY, curShoulderY, calAlpha)
            groundHipY = lerp(groundHipY, curHipY, calAlpha)
            if (topAnkleY != null) {
                groundTopAnkleY = lerp(groundTopAnkleY, topAnkleY, calAlpha)
            }
            state = State.GROUND
            stationarySinceMs = 0L
            lastSignal = 0f
            return false
        }

        // 首次进入计数且未经预校准时的兜底初始化
        if (groundY == null) {
            anchorGround(curBodyY, curShoulderY, curHipY, topAnkleY)
            lastSignal = 0f
            return false
        }

        val upThreshold = effectiveRiseThreshold()

        // 6) 若处于 LANDING 态，先完成谷底追踪；检测到向上反弹或超时后切回 GROUND 并继续本帧判定
        if (state == State.LANDING) {
            if (curBodyY >= valleyY) {
                valleyY = curBodyY
                valleyShoulderY = curShoulderY
                valleyHipY = curHipY
                if (topAnkleY != null) {
                    valleyTopAnkleY = topAnkleY
                }
                lastSignal = 0f
                if (ts - landingStartMs >= maxLandingMs) {
                    anchorGround(valleyY, valleyShoulderY, valleyHipY, valleyTopAnkleY)
                    state = State.GROUND
                    stationarySinceMs = 0L
                }
                return false
            } else {
                // 已过真实谷底并开始反弹向上：锚定真实谷底后转入 GROUND（同帧可立即捕捉快速起跳）
                anchorGround(valleyY, valleyShoulderY, valleyHipY, valleyTopAnkleY)
                state = State.GROUND
                stationarySinceMs = 0L
            }
        }

        val gY = groundY!!
        val gShoulderY = groundShoulderY ?: curShoulderY
        val gHipY = groundHipY ?: curHipY
        val rise = (gY - curBodyY) / torsoLen
        lastSignal = rise

        var counted = false
        when (state) {
            State.GROUND -> {
                if (curBodyY >= gY) {
                    anchorGround(curBodyY, curShoulderY, curHipY, topAnkleY)
                    stationarySinceMs = 0L
                } else {
                    if (rise < upThreshold * 0.60f && abs(velUpNorm) < 0.25f) {
                        if (stationarySinceMs == 0L) {
                            stationarySinceMs = ts
                        } else if (ts - stationarySinceMs >= stationaryHoldMs) {
                            val driftAlpha = timeAlpha(dtMs, stationaryDriftTauMs)
                            groundY = lerp(groundY, curBodyY, driftAlpha)
                            groundShoulderY = lerp(groundShoulderY, curShoulderY, driftAlpha)
                            groundHipY = lerp(groundHipY, curHipY, driftAlpha)
                            if (topAnkleY != null) {
                                groundTopAnkleY = lerp(groundTopAnkleY, topAnkleY, driftAlpha)
                            }
                        }
                    } else {
                        stationarySinceMs = 0L
                    }
                }

                // 起跳判定：上升达标 + 向上运动 + 躯干未弯曲
                if (rise >= upThreshold && velUpNorm > 0.02f && torsoRatio >= 0.72f) {
                    state = State.AIR
                    airStartMs = ts
                    apexY = curBodyY
                    peakShoulderRise = (gShoulderY - curShoulderY) / torsoLen
                    peakHipRise = (gHipY - curHipY) / torsoLen
                    if (topAnkleY != null && groundTopAnkleY != null) {
                        peakAnkleRise = (groundTopAnkleY!! - topAnkleY) / torsoLen
                        airAnkleValidFrames = 1
                    } else {
                        peakAnkleRise = 0f
                        airAnkleValidFrames = 0
                    }
                    airWristSwingingSeen = isWristSwinging
                    stationarySinceMs = 0L
                }
            }

            State.AIR -> {
                if (curBodyY < apexY) {
                    apexY = curBodyY
                }
                val sRise = (gShoulderY - curShoulderY) / torsoLen
                val hRise = (gHipY - curHipY) / torsoLen
                if (sRise > peakShoulderRise) peakShoulderRise = sRise
                if (hRise > peakHipRise) peakHipRise = hRise

                if (topAnkleY != null && groundTopAnkleY != null) {
                    val aRise = (groundTopAnkleY!! - topAnkleY) / torsoLen
                    if (aRise > peakAnkleRise) peakAnkleRise = aRise
                    airAnkleValidFrames++
                }
                if (isWristSwinging) {
                    airWristSwingingSeen = true
                }

                val airDurationMs = ts - airStartMs
                // 最大滞空超时保护：彻底防止人移动站位后卡死在 AIR
                if (airDurationMs > maxAirMs) {
                    state = State.GROUND
                    anchorGround(curBodyY, curShoulderY, curHipY, topAnkleY)
                    return false
                }

                val peakAmp = (gY - apexY) / torsoLen
                val dropFromApex = (curBodyY - apexY) / torsoLen
                val requiredDrop = maxOf(upThreshold * 0.58f, peakAmp * 0.42f)

                // 落地确认：相对最高点明显回落且不再向上加速
                if (dropFromApex >= requiredDrop && velUpNorm <= 0.08f) {
                    val elapsedSinceLastCount = if (lastCountAtMs == 0L) minIntervalMs else ts - lastCountAtMs

                    val ampOk = peakAmp >= upThreshold
                    val timingOk = airDurationMs >= minAirMs && elapsedSinceLastCount >= minIntervalMs
                    val torsoCoherent = peakShoulderRise >= peakAmp * 0.30f && peakHipRise >= peakAmp * 0.30f
                    val isLikelySquat = airAnkleValidFrames >= 2 && peakAmp > 0.10f && peakAnkleRise < 0.018f
                    val wristVisibleRecently = lastWristVisibleMs > 0L && (ts - lastWristVisibleMs) <= 1000L
                    val ropeOk = !strictRopeCheckEnabled || !wristVisibleRecently || airWristSwingingSeen || isWristSwinging

                    if (ampOk && timingOk && torsoCoherent && !isLikelySquat && ropeOk) {
                        // 记录真实身体起跳间隔（含主跳与垫步），用于和手腕摇绳周期比对
                        recordHopInterval(ts)

                        val isDoubleBounce = checkIsDoubleBounceRebound(
                            ts = ts,
                            elapsedSinceLastCount = elapsedSinceLastCount,
                            peakAmp = peakAmp,
                        )
                        if (isDoubleBounce) {
                            // 识别为垫步（一摇两跳的缓冲小跳）：不参与计数，也不污染主跳振幅基准
                            doubleBounceFilteredCount++
                            suppressedSinceLastCount = true
                        } else {
                            count++
                            lastCountAtMs = ts
                            lastCountedAmp = peakAmp
                            suppressedSinceLastCount = false
                            counted = true
                            recordJumpStats(ts, peakAmp)
                        }
                    }

                    // 转入 LANDING 继续追踪本次落地的真实谷底
                    state = State.LANDING
                    landingStartMs = ts
                    valleyY = curBodyY
                    valleyShoulderY = curShoulderY
                    valleyHipY = curHipY
                    valleyTopAnkleY = topAnkleY ?: groundTopAnkleY
                    stationarySinceMs = 0L
                }
            }

            State.LANDING -> {
                // 已在上方处理
            }
        }

        return counted
    }

    /**
     * 垫步（一摇两跳）判定：
     * - 仅在已记录主跳、且主跳后尚未抑制过垫步、且距离主跳 <= 550ms 的窗口内生效；
     * - 信号 A（等高垫步）：手腕周期 / 身体跳周期 >= 1.50（绳 1 圈、跳 2 次）且距上次主跳不足 0.72 倍手腕周期；
     * - 信号 B（高低垫步/遮挡兜底）：未确认 1:1 摇绳时，本次振幅 <= 上次主跳的 70%。
     */
    private fun checkIsDoubleBounceRebound(
        ts: Long,
        elapsedSinceLastCount: Long,
        peakAmp: Float,
    ): Boolean {
        if (!filterDoubleBounceEnabled) return false
        if (lastCountAtMs == 0L || suppressedSinceLastCount) return false
        if (elapsedSinceLastCount > doubleBounceWindowMs) return false

        val wristRecent = lastWristTurnMs > 0L && (ts - lastWristTurnMs) <= 1000L
        var wristIndicatesRebound = false
        var isWristOneToOne = false

        if (wristRecent && recentWristPeriods.isNotEmpty() && recentHopIntervals.isNotEmpty()) {
            val medWrist = medianLong(recentWristPeriods).toFloat()
            val medHop = medianLong(recentHopIntervals).toFloat().coerceAtLeast(150f)
            val ratio = medWrist / medHop
            val isWristHalfRate = ratio >= 1.50f && medWrist >= 420f
            isWristOneToOne = ratio in 0.72f..1.38f
            // 距离上次主跳小于 0.72 倍摇绳周期时，物理上不可能完成新的一圈绳
            wristIndicatesRebound = isWristHalfRate && elapsedSinceLastCount < (medWrist * 0.72f)
        }

        val ampIndicatesRebound = !isWristOneToOne && lastCountedAmp > 0f && peakAmp <= lastCountedAmp * 0.70f

        return wristIndicatesRebound || ampIndicatesRebound
    }

    private fun recordHopInterval(ts: Long) {
        if (lastAnyHopAtMs > 0L) {
            val hopDt = ts - lastAnyHopAtMs
            if (hopDt in 180L..750L) {
                recentHopIntervals.addLast(hopDt)
                while (recentHopIntervals.size > 4) {
                    recentHopIntervals.removeFirst()
                }
            }
        }
        lastAnyHopAtMs = ts
    }

    private fun updateWristSwingAndCycle(
        sample: PoseSample,
        curShoulderY: Float,
        curHipY: Float,
        torsoLen: Float,
        dtMs: Long,
        dtSec: Float,
        ts: Long,
    ) {
        var speedSum = 0f
        var validSpeedWrists = 0
        var relYSum = 0f
        var validPosWrists = 0
        var handsOverHead = 0

        if (sample.leftWristConf >= minWristConf) {
            val relY = sample.leftWristY - curHipY
            relYSum += relY / torsoLen
            validPosWrists++
            if (sample.leftWristY < curShoulderY - 0.12f * torsoLen) {
                handsOverHead++
            }
            val px = prevLeftWristX
            val py = prevLeftWristRelY
            if (px != null && py != null) {
                val dist = hypot(sample.leftWristX - px, relY - py) / torsoLen
                speedSum += dist / dtSec
                validSpeedWrists++
            }
            prevLeftWristX = sample.leftWristX
            prevLeftWristRelY = relY
            lastWristVisibleMs = ts
        } else {
            prevLeftWristX = null
            prevLeftWristRelY = null
        }

        if (sample.rightWristConf >= minWristConf) {
            val relY = sample.rightWristY - curHipY
            relYSum += relY / torsoLen
            validPosWrists++
            if (sample.rightWristY < curShoulderY - 0.12f * torsoLen) {
                handsOverHead++
            }
            val px = prevRightWristX
            val py = prevRightWristRelY
            if (px != null && py != null) {
                val dist = hypot(sample.rightWristX - px, relY - py) / torsoLen
                speedSum += dist / dtSec
                validSpeedWrists++
            }
            prevRightWristX = sample.rightWristX
            prevRightWristRelY = relY
            lastWristVisibleMs = ts
        } else {
            prevRightWristX = null
            prevRightWristRelY = null
        }

        val allOverHead = validPosWrists > 0 && handsOverHead == validPosWrists
        val decayAlpha = timeAlpha(dtMs, 320f)
        if (validSpeedWrists > 0) {
            val avgSpeed = (speedSum / validSpeedWrists).coerceAtMost(8f)
            val effectiveSpeed = if (allOverHead) 0f else avgSpeed
            wristSwingEnergy = decayAlpha * effectiveSpeed + (1f - decayAlpha) * wristSwingEnergy
        } else {
            wristSwingEnergy *= (1f - decayAlpha * 0.5f)
        }
        isWristSwinging = wristSwingEnergy >= 0.45f

        // 独立追踪手腕摇绳上下往复半周期（2 * halfPeriod = 完整摇绳周期，首圈即可快速收敛）
        if (validPosWrists > 0 && !allOverHead) {
            val avgRelY = relYSum / validPosWrists
            val wAlpha = timeAlpha(dtMs, 20f)
            val prevFiltered = filteredRelWristY
            val curW = lerp(prevFiltered, avgRelY, wAlpha)
            filteredRelWristY = curW

            if (prevFiltered == null) {
                wristGoingDown = true
                wristExtremeY = curW
            } else if (wristGoingDown) {
                if (curW > wristExtremeY) {
                    wristExtremeY = curW
                } else if (wristExtremeY - curW >= minWristCycleAmp) {
                    recordWristHalfTurn(ts)
                    wristGoingDown = false
                    wristExtremeY = curW
                }
            } else {
                if (curW < wristExtremeY) {
                    wristExtremeY = curW
                } else if (curW - wristExtremeY >= minWristCycleAmp) {
                    recordWristHalfTurn(ts)
                    wristGoingDown = true
                    wristExtremeY = curW
                }
            }
        }
    }

    private fun recordWristHalfTurn(ts: Long) {
        if (lastWristTurnMs > 0L) {
            val halfPeriod = ts - lastWristTurnMs
            val estFullPeriod = halfPeriod * 2L
            if (estFullPeriod in 180L..1400L) {
                recentWristPeriods.addLast(estFullPeriod)
                while (recentWristPeriods.size > 5) {
                    recentWristPeriods.removeFirst()
                }
            }
        }
        lastWristTurnMs = ts
    }

    private fun recordJumpStats(ts: Long, peakAmp: Float) {
        recentJumpTimes.addLast(ts)
        while (recentJumpTimes.size > 30 || (recentJumpTimes.isNotEmpty() && ts - recentJumpTimes.first() > 4000L)) {
            recentJumpTimes.removeFirst()
        }
        recentAmplitudes.addLast(peakAmp)
        while (recentAmplitudes.size > 5) {
            recentAmplitudes.removeFirst()
        }
    }

    /**
     * 动态幅度阈值：结合近 5 跳中位数微调，上限仅允许略高于基准 5%，
     * 保证从 160 次/分高跳切入 199 次/分小幅冲刺时不漏跳，同时守住底噪下限。
     */
    private fun effectiveRiseThreshold(): Float {
        if (recentAmplitudes.size < 3) return baseRiseThreshold
        val sorted = recentAmplitudes.sorted()
        val medianAmp = sorted[sorted.size / 2]
        val adaptive = medianAmp * 0.48f
        val minFloor = maxOf(0.024f, baseRiseThreshold * 0.68f)
        val maxCeil = baseRiseThreshold * 1.05f
        return adaptive.coerceIn(minFloor, maxCeil)
    }

    private fun anchorGround(
        bodyY: Float,
        shoulderY: Float,
        hipY: Float,
        topAnkleY: Float?,
    ) {
        groundY = bodyY
        groundShoulderY = shoulderY
        groundHipY = hipY
        if (topAnkleY != null) {
            groundTopAnkleY = topAnkleY
        }
    }

    private fun resetTrackingState() {
        state = State.GROUND
        isTracking = false
        isWristSwinging = false
        lastSignal = 0f
        filteredBodyY = null
        filteredShoulderY = null
        filteredHipY = null
        smoothTorsoLen = null
        groundY = null
        groundShoulderY = null
        groundHipY = null
        groundTopAnkleY = null
        prevBodyY = null
        prevTimestampMs = 0L
        stationarySinceMs = 0L
        missedFrames = 0
        airStartMs = 0L
        apexY = 0f
        peakShoulderRise = 0f
        peakHipRise = 0f
        peakAnkleRise = 0f
        airAnkleValidFrames = 0
        airWristSwingingSeen = false
        landingStartMs = 0L
        valleyY = 0f
        valleyShoulderY = 0f
        valleyHipY = 0f
        valleyTopAnkleY = null
        prevLeftWristX = null
        prevLeftWristRelY = null
        prevRightWristX = null
        prevRightWristRelY = null
        wristSwingEnergy = 0f
        lastWristVisibleMs = 0L
        filteredRelWristY = null
        wristGoingDown = true
        wristExtremeY = 0f
        lastWristTurnMs = 0L
    }

    /** 帧间隔过大时的轻量复位：保留平滑躯干尺度与计数，清空空中/落地态与速度历史 */
    private fun resetTransientForGap() {
        state = State.GROUND
        prevBodyY = null
        stationarySinceMs = 0L
        airStartMs = 0L
        landingStartMs = 0L
        peakShoulderRise = 0f
        peakHipRise = 0f
        peakAnkleRise = 0f
        airAnkleValidFrames = 0
        airWristSwingingSeen = false
        prevLeftWristX = null
        prevLeftWristRelY = null
        prevRightWristX = null
        prevRightWristRelY = null
        filteredRelWristY = null
        wristGoingDown = true
        wristExtremeY = 0f
        suppressedSinceLastCount = false
    }

    private fun medianLong(values: ArrayDeque<Long>): Long {
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }

    private fun pickHighestAnkle(sample: PoseSample): Float? {
        val leftOk = sample.leftAnkleConf >= minAnkleConf
        val rightOk = sample.rightAnkleConf >= minAnkleConf
        return when {
            leftOk && rightOk -> minOf(sample.leftAnkleY, sample.rightAnkleY)
            leftOk -> sample.leftAnkleY
            rightOk -> sample.rightAnkleY
            else -> null
        }
    }

    private fun mergePair(
        a: Float,
        aConf: Float,
        b: Float,
        bConf: Float,
        minConf: Float,
    ): Float? {
        val aOk = aConf >= minConf
        val bOk = bConf >= minConf
        return when {
            aOk && bOk -> {
                val sum = aConf + bConf
                if (sum > 0f) (a * aConf + b * bConf) / sum else (a + b) / 2f
            }
            aOk -> a
            bOk -> b
            else -> null
        }
    }

    private fun timeAlpha(dtMs: Long, tauMs: Float): Float {
        if (tauMs <= 0f) return 1f
        return (1.0 - exp(-dtMs.toDouble() / tauMs.toDouble())).toFloat().coerceIn(0.01f, 1f)
    }

    private fun lerp(prev: Float?, cur: Float, alpha: Float): Float {
        return if (prev == null) cur else alpha * cur + (1f - alpha) * prev
    }

    private fun mapSensitivity(s: Float): Float {
        // 灵敏 0 → 阈值 0.085（约 4.2cm，强抗晃动）
        // 灵敏 1 → 阈值 0.023（约 1.1cm，极速小幅跳）
        // 默认 0.65 → 约 0.045（约 2.2cm，精准覆盖 160–199 次/分小幅快跳）
        val t = s.coerceIn(0f, 1f)
        return 0.085f - t * 0.062f
    }
}
