package com.jumptool.counter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class JumpCounterEngineTest {

    /**
     * 构造一帧站立/跳跃人体采样（默认肩 y=200、髋 y=360、躯干高 160px、脚踝 y=560）
     */
    private fun frame(
        tMs: Long,
        bodyLiftPx: Float = 0f,
        shoulderExtraLiftPx: Float = 0f,
        hipExtraLiftPx: Float = 0f,
        leftAnkleLiftPx: Float = bodyLiftPx,
        rightAnkleLiftPx: Float = bodyLiftPx,
        wristAngleRad: Float? = null,
        wristRadiusPx: Float = 26f,
        ankleConf: Float = 0.9f,
        wristConf: Float = 0.9f,
    ): PoseSample {
        val shoulderY = 200f - bodyLiftPx - shoulderExtraLiftPx
        val hipY = 360f - bodyLiftPx - hipExtraLiftPx
        val lAnkleY = 560f - leftAnkleLiftPx
        val rAnkleY = 560f - rightAnkleLiftPx

        val lWristX: Float
        val lWristY: Float
        val rWristX: Float
        val rWristY: Float
        if (wristAngleRad != null) {
            lWristX = 160f + wristRadiusPx * cos(wristAngleRad).toFloat()
            lWristY = hipY + wristRadiusPx * sin(wristAngleRad).toFloat()
            rWristX = 320f - wristRadiusPx * cos(wristAngleRad).toFloat()
            rWristY = hipY + wristRadiusPx * sin(wristAngleRad).toFloat()
        } else {
            // 手腕静止在腰侧（仅随身体刚体上下移动）
            lWristX = 160f
            lWristY = hipY
            rWristX = 320f
            rWristY = hipY
        }

        return PoseSample(
            timestampMs = tMs,
            leftShoulderY = shoulderY,
            rightShoulderY = shoulderY,
            leftShoulderConf = 0.95f,
            rightShoulderConf = 0.95f,
            leftHipY = hipY,
            rightHipY = hipY,
            leftHipConf = 0.95f,
            rightHipConf = 0.95f,
            leftAnkleY = lAnkleY,
            rightAnkleY = rAnkleY,
            leftAnkleConf = ankleConf,
            rightAnkleConf = ankleConf,
            leftWristX = lWristX,
            leftWristY = lWristY,
            leftWristConf = wristConf,
            rightWristX = rWristX,
            rightWristY = rWristY,
            rightWristConf = wristConf,
        )
    }

    private fun calibrateStanding(engine: JumpCounterEngine, durationMs: Long = 800L, stepMs: Long = 33L): Long {
        var t = 1000L
        val end = t + durationMs
        while (t < end) {
            engine.calibrate(frame(t))
            t += stepMs
        }
        return t
    }

    /** 模拟完整 N 次跳跃（正弦半波起跳-落地），返回结束时间戳 */
    private fun runJumps(
        engine: JumpCounterEngine,
        startMs: Long,
        jumps: Int,
        bpm: Float,
        ampPx: Float,
        fps: Int = 30,
        alternatingFeet: Boolean = false,
        swingWrists: Boolean = true,
        driftPerSecPx: Float = 0f,
    ): Long {
        val periodMs = 60_000f / bpm
        val stepMs = (1000f / fps).toLong().coerceAtLeast(10L)
        val totalMs = (jumps * periodMs + periodMs * 0.4f).toLong()
        var t = startMs
        val end = startMs + totalMs
        while (t <= end) {
            val elapsed = (t - startMs).toFloat()
            val cycleIdx = (elapsed / periodMs).toInt()
            val phase = (elapsed % periodMs) / periodMs
            // 仅在 0..jumps 周期内起跳
            val lift = if (cycleIdx < jumps) {
                (0.5f * (1f - cos(2.0 * PI * phase).toFloat())) * ampPx
            } else {
                0f
            }
            val drift = driftPerSecPx * (elapsed / 1000f)
            val lAnkleLift = if (alternatingFeet) {
                if (cycleIdx % 2 == 0) lift * 1.4f else 0f
            } else {
                lift
            }
            val rAnkleLift = if (alternatingFeet) {
                if (cycleIdx % 2 == 1) lift * 1.4f else 0f
            } else {
                lift
            }
            val wristAngle = if (swingWrists) (2.0 * PI * (elapsed / periodMs)).toFloat() else null

            engine.onFrame(
                frame(
                    tMs = t,
                    bodyLiftPx = lift + drift,
                    leftAnkleLiftPx = lAnkleLift + drift,
                    rightAnkleLiftPx = rAnkleLift + drift,
                    wristAngleRad = wristAngle,
                ),
            )
            t += stepMs
        }
        return t
    }

    @Test
    fun normalJumping120BpmAt30Fps_exactCount() {
        val engine = JumpCounterEngine(sensitivity = 0.65f)
        val t0 = calibrateStanding(engine)
        runJumps(engine, startMs = t0, jumps = 20, bpm = 120f, ampPx = 28f, fps = 30)
        assertEquals(20, engine.count)
    }

    @Test
    fun fastJumping240BpmSmallAmplitude_exactCount() {
        val engine = JumpCounterEngine(sensitivity = 0.65f)
        val t0 = calibrateStanding(engine)
        // 240 次/分，小幅 14px（约 0.088 躯干高度，约 4.2cm）
        runJumps(engine, startMs = t0, jumps = 30, bpm = 240f, ampPx = 14f, fps = 30)
        assertEquals(30, engine.count)
    }

    @Test
    fun lowFps15FpsAt160Bpm_exactCount() {
        val engine = JumpCounterEngine(sensitivity = 0.65f)
        val t0 = calibrateStanding(engine, stepMs = 66L)
        runJumps(engine, startMs = t0, jumps = 15, bpm = 160f, ampPx = 22f, fps = 15)
        assertEquals(15, engine.count)
    }

    @Test
    fun alternatingFootBoxerStep_exactCount() {
        val engine = JumpCounterEngine(sensitivity = 0.65f)
        val t0 = calibrateStanding(engine)
        runJumps(
            engine,
            startMs = t0,
            jumps = 16,
            bpm = 150f,
            ampPx = 20f,
            fps = 30,
            alternatingFeet = true,
        )
        assertEquals(16, engine.count)
    }

    @Test
    fun fatiguedDecliningAmplitude_adaptsAndCounts() {
        val engine = JumpCounterEngine(sensitivity = 0.65f)
        var t = calibrateStanding(engine)
        // 前 6 跳高跳（35px），后 10 跳疲劳低跳（12px）
        t = runJumps(engine, startMs = t, jumps = 6, bpm = 130f, ampPx = 35f, fps = 30)
        runJumps(engine, startMs = t, jumps = 10, bpm = 170f, ampPx = 12f, fps = 30)
        assertEquals(16, engine.count)
    }

    @Test
    fun standingStillWithMlKitJitter_zeroCount() {
        val engine = JumpCounterEngine(sensitivity = 0.65f)
        var t = calibrateStanding(engine)
        // 模拟站立不动时的 ±2px（~0.012 躯干）高频抖动
        for (i in 0 until 200) {
            val jitter = if (i % 2 == 0) 2.0f else -2.0f
            engine.onFrame(frame(tMs = t, bodyLiftPx = jitter, leftAnkleLiftPx = jitter * 2f, rightAnkleLiftPx = -jitter * 2f))
            t += 33L
        }
        assertEquals(0, engine.count)
    }

    @Test
    fun bendingOverAndNodding_zeroCount() {
        val engine = JumpCounterEngine(sensitivity = 0.65f)
        var t = calibrateStanding(engine)
        // 弯腰：肩大幅上下移动，髋几乎不动
        for (i in 0 until 150) {
            val shoulderWave = (0.5f * (1f - cos(2.0 * PI * i / 30.0).toFloat())) * 65f
            engine.onFrame(frame(tMs = t, bodyLiftPx = 0f, shoulderExtraLiftPx = -shoulderWave))
            t += 33L
        }
        assertEquals(0, engine.count)
    }

    @Test
    fun inPlaceSquatsWithGluedFeet_zeroCount() {
        val engine = JumpCounterEngine(sensitivity = 0.65f)
        var t = calibrateStanding(engine)
        // 原地快速屈膝半蹲再起立：躯干上下 32px，但双脚始终粘地（ankleLift = 0）
        for (i in 0 until 180) {
            val squat = (0.5f * (1f - cos(2.0 * PI * i / 25.0).toFloat())) * 32f
            engine.onFrame(
                frame(
                    tMs = t,
                    bodyLiftPx = -squat,
                    leftAnkleLiftPx = 0f,
                    rightAnkleLiftPx = 0f,
                ),
            )
            t += 33L
        }
        assertEquals(0, engine.count)
    }

    @Test
    fun steppingBackwardUpwardShift_noAirDeadlockAndKeepsCounting() {
        val engine = JumpCounterEngine(sensitivity = 0.65f)
        var t = calibrateStanding(engine)
        // 先跳 5 次
        t = runJumps(engine, startMs = t, jumps = 5, bpm = 140f, ampPx = 24f, fps = 30)
        // 模拟人后退一步导致画面整体上移 35px 并停住 1.5 秒（旧实现会永久死锁在 AIR）
        for (i in 0 until 45) {
            engine.onFrame(frame(tMs = t, bodyLiftPx = 35f))
            t += 33L
        }
        assertEquals(JumpCounterEngine.State.GROUND, engine.state)
        // 在新站位继续跳 5 次，应全部正常计数
        val stepMs = 33L
        val periodMs = 60_000f / 140f
        val end = t + (5 * periodMs + 150f).toLong()
        val start2 = t
        while (t <= end) {
            val elapsed = (t - start2).toFloat()
            val cycleIdx = (elapsed / periodMs).toInt()
            val phase = (elapsed % periodMs) / periodMs
            val lift = if (cycleIdx < 5) (0.5f * (1f - cos(2.0 * PI * phase).toFloat())) * 24f else 0f
            engine.onFrame(frame(tMs = t, bodyLiftPx = 35f + lift))
            t += stepMs
        }
        assertEquals(10, engine.count)
    }

    @Test
    fun pauseAndResumeMidAir_preservesCountAndNoDoubleCount() {
        val engine = JumpCounterEngine(sensitivity = 0.65f)
        var t = calibrateStanding(engine)
        t = runJumps(engine, startMs = t, jumps = 5, bpm = 140f, ampPx = 24f, fps = 30)
        assertEquals(5, engine.count)

        // 起跳到半空时触发暂停
        engine.onFrame(frame(tMs = t, bodyLiftPx = 24f))
        engine.onPause()
        assertEquals(5, engine.count)
        assertEquals(JumpCounterEngine.State.GROUND, engine.state)

        // 5 秒后恢复继续跳 5 次
        t += 5000L
        for (i in 0 until 10) {
            engine.onFrame(frame(tMs = t, bodyLiftPx = 0f))
            t += 33L
        }
        runJumps(engine, startMs = t, jumps = 5, bpm = 140f, ampPx = 24f, fps = 30)
        assertEquals(10, engine.count)
    }

    @Test
    fun strictRopeCheck_rejectsStaticHandsAndAcceptsSwingingWrists() {
        val engine = JumpCounterEngine(sensitivity = 0.65f, strictRopeCheck = true)
        var t = calibrateStanding(engine)

        // 手腕静止在腰侧空跳 8 次 → 严格模式拒绝计数
        t = runJumps(engine, startMs = t, jumps = 8, bpm = 140f, ampPx = 24f, fps = 30, swingWrists = false)
        assertEquals(0, engine.count)

        // 手腕同步摇绳跳 10 次 → 正常计数
        runJumps(engine, startMs = t, jumps = 10, bpm = 140f, ampPx = 24f, fps = 30, swingWrists = true)
        assertTrue("摇绳后应计入绝大多数有效跳，实际=${engine.count}", engine.count in 9..10)
    }

    @Test
    fun liveJumpsPerMin_tracksCadenceAndDecaysWhenStopped() {
        val engine = JumpCounterEngine(sensitivity = 0.65f)
        var t = calibrateStanding(engine)
        t = runJumps(engine, startMs = t, jumps = 10, bpm = 150f, ampPx = 24f, fps = 30)
        val live = engine.currentJumpsPerMin(t)
        assertTrue("150bpm 实时跳频应在合理区间，实际=$live", live in 135..165)

        // 停跳 3 秒后实时跳频归零
        val afterStop = engine.currentJumpsPerMin(t + 3000L)
        assertEquals(0, afterStop)
    }

    @Test
    fun target199BpmAt20FpsLowAmplitude_exactCount() {
        val engine = JumpCounterEngine(sensitivity = 0.65f)
        val t0 = calibrateStanding(engine, stepMs = 50L)
        // 199 次/分（T=301.5ms）、20 FPS（dt=50ms）、低起跳 10px（约 0.0625 躯干高，约 3.1cm）
        runJumps(engine, startMs = t0, jumps = 30, bpm = 199f, ampPx = 10f, fps = 20)
        assertEquals(30, engine.count)
    }

    @Test
    fun target160To199SprintTransition_exactCount() {
        val engine = JumpCounterEngine(sensitivity = 0.65f)
        var t = calibrateStanding(engine)
        // 前段 160 次/分较高跳（24px）切入后段 199 次/分小幅冲刺（10.5px）
        t = runJumps(engine, startMs = t, jumps = 12, bpm = 160f, ampPx = 24f, fps = 30)
        runJumps(engine, startMs = t, jumps = 20, bpm = 199f, ampPx = 10.5f, fps = 25)
        assertEquals(32, engine.count)
    }

    @Test
    fun target199BpmWithLandingMicroBounce_noDoubleCount() {
        val engine = JumpCounterEngine(sensitivity = 0.65f)
        var t = calibrateStanding(engine)
        val jumps = 15
        val periodMs = 60_000f / 199f // 301.5ms
        val stepMs = 33L
        val end = t + (jumps * periodMs + 200f).toLong()
        val start = t
        while (t <= end) {
            val elapsed = (t - start).toFloat()
            val cycleIdx = (elapsed / periodMs).toInt()
            val phase = (elapsed % periodMs) / periodMs
            // 主跳跃 + 落地瞬间的二次膝盖微回弹毛刺（幅度 5px）
            val lift = if (cycleIdx < jumps) {
                val main = if (phase < 0.72f) {
                    (0.5f * (1f - cos(2.0 * PI * (phase / 0.72f)).toFloat())) * 16f
                } else {
                    val bouncePhase = (phase - 0.72f) / 0.28f
                    (0.5f * (1f - cos(2.0 * PI * bouncePhase).toFloat())) * 5f
                }
                main
            } else {
                0f
            }
            engine.onFrame(frame(tMs = t, bodyLiftPx = lift))
            t += stepMs
        }
        assertEquals(15, engine.count)
    }

    @Test
    fun highLowDoubleBounce_20Hops10RopeTurns_counts10() {
        val engine = JumpCounterEngine(sensitivity = 0.65f, filterDoubleBounce = true)
        var t = calibrateStanding(engine)
        // 10 圈绳、20 次起跳：主跳 26px + 垫步小跳 12px，每 300ms 跳 1 次、每 600ms 摇 1 圈绳
        val ropeTurns = 10
        val totalHops = ropeTurns * 2
        val hopPeriodMs = 300f
        val ropePeriodMs = 600f
        val stepMs = 33L
        val start = t
        val end = t + (totalHops * hopPeriodMs + 200f).toLong()
        while (t <= end) {
            val elapsed = (t - start).toFloat()
            val hopIdx = (elapsed / hopPeriodMs).toInt()
            val hopPhase = (elapsed % hopPeriodMs) / hopPeriodMs
            val amp = if (hopIdx % 2 == 0) 26f else 12f
            val lift = if (hopIdx < totalHops) {
                (0.5f * (1f - cos(2.0 * PI * hopPhase).toFloat())) * amp
            } else {
                0f
            }
            val wristAngle = (2.0 * PI * (elapsed / ropePeriodMs)).toFloat()
            engine.onFrame(frame(tMs = t, bodyLiftPx = lift, wristAngleRad = wristAngle))
            t += stepMs
        }
        assertEquals(10, engine.count)
        assertEquals(10, engine.doubleBounceFilteredCount)
    }

    @Test
    fun highLowDoubleBounceWithoutVisibleWrists_20Hops10RopeTurns_counts10() {
        val engine = JumpCounterEngine(sensitivity = 0.65f, filterDoubleBounce = true)
        var t = calibrateStanding(engine)
        // 侧身手腕不可见（wristConf=0）：依然凭高低交替振幅过滤垫步
        val totalHops = 20
        val hopPeriodMs = 310f
        val stepMs = 33L
        val start = t
        val end = t + (totalHops * hopPeriodMs + 200f).toLong()
        while (t <= end) {
            val elapsed = (t - start).toFloat()
            val hopIdx = (elapsed / hopPeriodMs).toInt()
            val hopPhase = (elapsed % hopPeriodMs) / hopPeriodMs
            val amp = if (hopIdx % 2 == 0) 26f else 12f
            val lift = if (hopIdx < totalHops) {
                (0.5f * (1f - cos(2.0 * PI * hopPhase).toFloat())) * amp
            } else {
                0f
            }
            engine.onFrame(frame(tMs = t, bodyLiftPx = lift, wristAngleRad = null, wristConf = 0f))
            t += stepMs
        }
        assertEquals(10, engine.count)
        assertEquals(10, engine.doubleBounceFilteredCount)
    }

    @Test
    fun equalHeightDoubleBounce_20Hops10RopeTurns_filteredByWristCycle() {
        val engine = JumpCounterEngine(sensitivity = 0.65f, filterDoubleBounce = true)
        var t = calibrateStanding(engine)
        // 等高垫步：每次都跳 20px（高度完全一样），但手腕每 600ms 才摇 1 圈（跳 2 次绳 1 次）
        val ropeTurns = 10
        val totalHops = ropeTurns * 2
        val hopPeriodMs = 300f
        val ropePeriodMs = 600f
        val stepMs = 33L
        val start = t
        val end = t + (totalHops * hopPeriodMs + 200f).toLong()
        while (t <= end) {
            val elapsed = (t - start).toFloat()
            val hopIdx = (elapsed / hopPeriodMs).toInt()
            val hopPhase = (elapsed % hopPeriodMs) / hopPeriodMs
            val lift = if (hopIdx < totalHops) {
                (0.5f * (1f - cos(2.0 * PI * hopPhase).toFloat())) * 20f
            } else {
                0f
            }
            val wristAngle = (2.0 * PI * (elapsed / ropePeriodMs)).toFloat()
            engine.onFrame(frame(tMs = t, bodyLiftPx = lift, wristAngleRad = wristAngle))
            t += stepMs
        }
        // 首圈尚未完成周期测算最多多计 1 次，稳态后每 2 跳精确算 1 次
        assertTrue("等高垫步 20 跳 10 绳应计 10–11 次，实际=${engine.count}", engine.count in 10..11)
        assertTrue("应过滤绝大多数垫步，实际过滤=${engine.doubleBounceFilteredCount}", engine.doubleBounceFilteredCount >= 9)
    }

    @Test
    fun nonMonotonicTimestamps_ignoredSafelyWithoutFalseCount() {
        val engine = JumpCounterEngine(sensitivity = 0.65f)
        val t0 = calibrateStanding(engine)
        // 连续输入重复与倒流时间戳，不应崩溃或误计
        engine.onFrame(frame(tMs = t0, bodyLiftPx = 0f))
        engine.onFrame(frame(tMs = t0, bodyLiftPx = 28f))
        engine.onFrame(frame(tMs = t0 - 100L, bodyLiftPx = 0f))
        engine.onFrame(frame(tMs = t0 - 50L, bodyLiftPx = 28f))
        assertEquals(0, engine.count)
    }

    @Test
    fun consecutiveMissedFrames_dropsTrackingAndResetsState() {
        val engine = JumpCounterEngine(sensitivity = 0.65f)
        var t = calibrateStanding(engine)
        engine.onFrame(frame(tMs = t, bodyLiftPx = 24f))
        assertTrue(engine.isTracking)
        // 超过 maxMissedFrames (10) 且时间间隔超过 gapResetMs (450ms) 后应退出追踪并回到 GROUND
        repeat(15) {
            t += 33L
            engine.onMissedFrame(t)
        }
        assertFalse(engine.isTracking)
        assertEquals(JumpCounterEngine.State.GROUND, engine.state)
    }

    @Test
    fun reset_clearsCountsAndAllowsCleanRecount() {
        val engine = JumpCounterEngine(sensitivity = 0.65f)
        var t = calibrateStanding(engine)
        t = runJumps(engine, startMs = t, jumps = 6, bpm = 140f, ampPx = 24f, fps = 30)
        assertEquals(6, engine.count)

        engine.reset()
        assertEquals(0, engine.count)
        assertEquals(0, engine.doubleBounceFilteredCount)
        assertEquals(JumpCounterEngine.State.GROUND, engine.state)
        assertFalse(engine.isTracking)

        val t2 = calibrateStanding(engine)
        runJumps(engine, startMs = t2, jumps = 4, bpm = 140f, ampPx = 24f, fps = 30)
        assertEquals(4, engine.count)
    }

    @Test
    fun strictRopeCheck_rejectsHandsRaisedAboveShoulders() {
        val engine = JumpCounterEngine(sensitivity = 0.65f, strictRopeCheck = true)
        var t = calibrateStanding(engine)
        val jumps = 8
        val periodMs = 60_000f / 140f
        val stepMs = 33L
        val start = t
        val end = t + (jumps * periodMs + 200f).toLong()
        while (t <= end) {
            val elapsed = (t - start).toFloat()
            val cycleIdx = (elapsed / periodMs).toInt()
            val phase = (elapsed % periodMs) / periodMs
            val lift = if (cycleIdx < jumps) (0.5f * (1f - cos(2.0 * PI * phase).toFloat())) * 24f else 0f
            val base = frame(tMs = t, bodyLiftPx = lift)
            val angle = (2.0 * PI * (elapsed / periodMs)).toFloat()
            // 双手高举过头顶快速挥舞（y 远小于肩部 y），严格模式应拒绝计数
            val overHeadY = base.leftShoulderY - 60f + 24f * sin(angle).toFloat()
            engine.onFrame(
                base.copy(
                    leftWristX = 160f + 24f * cos(angle).toFloat(),
                    leftWristY = overHeadY,
                    rightWristX = 320f - 24f * cos(angle).toFloat(),
                    rightWristY = overHeadY,
                ),
            )
            t += stepMs
        }
        assertEquals(0, engine.count)
    }
}
