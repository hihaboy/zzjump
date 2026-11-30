package com.jumptool.pose

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseDetector
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.accurate.AccuratePoseDetectorOptions
import com.jumptool.counter.JumpCounterEngine
import com.jumptool.counter.PoseSample
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 站位引导状态（参照天天跳绳：入镜距离、居中与双脚完整度提示）
 */
enum class FramingStatus(val hint: String) {
    NO_PERSON("未检测到人体\n请站到镜头前"),
    TOO_CLOSE("距离太近\n请退后一步"),
    TOO_FAR("距离太远\n请走近一点"),
    OFF_CENTER("位置偏斜\n请站到画面中央"),
    FEET_CUT("未露出双脚\n请调整手机角度"),
    READY("全身已就绪"),
}

/**
 * CameraX ImageAnalysis -> ML Kit Pose -> JumpCounterEngine
 * 回调切回主线程，便于直接更新 Compose 状态。
 */
class PoseAnalyzer(
    private val counter: JumpCounterEngine,
    private val onPose: (PoseResult?) -> Unit,
    private val onJump: (Int) -> Unit,
) : ImageAnalysis.Analyzer {

    private val detector: PoseDetector by lazy {
        val options = AccuratePoseDetectorOptions.Builder()
            .setDetectorMode(AccuratePoseDetectorOptions.STREAM_MODE)
            .build()
        PoseDetection.getClient(options)
    }

    private val busy = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    var isFrontCamera: Boolean = true

    /** 是否计数（Idle/倒计时期间为 false，仍会喂帧做站姿基线预校准） */
    @Volatile
    var countingEnabled: Boolean = false

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        if (!busy.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }

        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            busy.set(false)
            imageProxy.close()
            return
        }

        // 在推理前读取相机硬件单调时间戳（毫秒），避免推理耗时抖动扭曲帧间隔
        val frameTimestampMs = imageProxy.imageInfo.timestamp / 1_000_000L
        val rotation = imageProxy.imageInfo.rotationDegrees
        val image = InputImage.fromMediaImage(mediaImage, rotation)
        val width = if (rotation == 90 || rotation == 270) {
            imageProxy.height
        } else {
            imageProxy.width
        }
        val height = if (rotation == 90 || rotation == 270) {
            imageProxy.width
        } else {
            imageProxy.height
        }

        detector.process(image)
            .addOnSuccessListener { pose ->
                val result = extract(pose, width, height, isFrontCamera)
                var jumped = false
                if (result != null) {
                    val sample = PoseSample(
                        timestampMs = frameTimestampMs,
                        leftShoulderY = result.leftShoulder.y,
                        rightShoulderY = result.rightShoulder.y,
                        leftShoulderConf = result.leftShoulder.c,
                        rightShoulderConf = result.rightShoulder.c,
                        leftHipY = result.leftHip.y,
                        rightHipY = result.rightHip.y,
                        leftHipConf = result.leftHip.c,
                        rightHipConf = result.rightHip.c,
                        leftAnkleY = result.leftAnkle?.y ?: 0f,
                        rightAnkleY = result.rightAnkle?.y ?: 0f,
                        leftAnkleConf = result.leftAnkle?.c ?: 0f,
                        rightAnkleConf = result.rightAnkle?.c ?: 0f,
                        leftWristX = result.leftWrist?.x ?: 0f,
                        leftWristY = result.leftWrist?.y ?: 0f,
                        leftWristConf = result.leftWrist?.c ?: 0f,
                        rightWristX = result.rightWrist?.x ?: 0f,
                        rightWristY = result.rightWrist?.y ?: 0f,
                        rightWristConf = result.rightWrist?.c ?: 0f,
                    )
                    if (countingEnabled) {
                        jumped = counter.onFrame(sample)
                    } else {
                        counter.calibrate(sample)
                    }
                } else if (countingEnabled) {
                    counter.onMissedFrame(frameTimestampMs)
                }

                val countSnapshot = counter.count
                dispatchMain {
                    onPose(result)
                    if (jumped) {
                        onJump(countSnapshot)
                    }
                }
            }
            .addOnFailureListener { e ->
                Log.w(TAG, "pose fail", e)
                if (countingEnabled) {
                    counter.onMissedFrame(frameTimestampMs)
                }
                dispatchMain { onPose(null) }
            }
            .addOnCompleteListener {
                busy.set(false)
                imageProxy.close()
            }
    }

    private inline fun dispatchMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { block() }
        }
    }

    fun close() {
        try {
            detector.close()
        } catch (_: Exception) {
            // ignore
        }
    }

    companion object {
        private const val TAG = "PoseAnalyzer"

        // 全身就绪判定门槛
        private const val MIN_READY_CONF = 0.50f
        private const val EDGE_MARGIN = 0.02f
        private const val MIN_BODY_HEIGHT_RATIO = 0.34f
        private const val MAX_BODY_HEIGHT_RATIO = 0.90f

        fun extract(
            pose: Pose,
            imageWidth: Int,
            imageHeight: Int,
            mirror: Boolean,
        ): PoseResult? {
            // 计数核心仅强依赖双肩与双髋，避免单脚踝短暂模糊导致整帧丢弃
            val lh = pose.getPoseLandmark(PoseLandmark.LEFT_HIP) ?: return null
            val rh = pose.getPoseLandmark(PoseLandmark.RIGHT_HIP) ?: return null
            val ls = pose.getPoseLandmark(PoseLandmark.LEFT_SHOULDER) ?: return null
            val rs = pose.getPoseLandmark(PoseLandmark.RIGHT_SHOULDER) ?: return null

            fun pt(lm: PoseLandmark): PointF {
                var x = lm.position.x
                val y = lm.position.y
                if (mirror) {
                    x = imageWidth - x
                }
                return PointF(x, y, lm.inFrameLikelihood)
            }

            val all = pose.allPoseLandmarks.map { lm ->
                val p = pt(lm)
                LandmarkPoint(lm.landmarkType, p.x, p.y, p.c)
            }

            val leftHip = pt(lh)
            val rightHip = pt(rh)
            val leftShoulder = pt(ls)
            val rightShoulder = pt(rs)
            val leftAnkle = pose.getPoseLandmark(PoseLandmark.LEFT_ANKLE)?.let(::pt)
            val rightAnkle = pose.getPoseLandmark(PoseLandmark.RIGHT_ANKLE)?.let(::pt)
            val leftWrist = pose.getPoseLandmark(PoseLandmark.LEFT_WRIST)?.let(::pt)
            val rightWrist = pose.getPoseLandmark(PoseLandmark.RIGHT_WRIST)?.let(::pt)

            val framingStatus = evaluateFraming(pose, imageWidth, imageHeight, mirror)

            return PoseResult(
                landmarks = all,
                leftHip = leftHip,
                rightHip = rightHip,
                leftShoulder = leftShoulder,
                rightShoulder = rightShoulder,
                leftAnkle = leftAnkle,
                rightAnkle = rightAnkle,
                leftWrist = leftWrist,
                rightWrist = rightWrist,
                hipConfidence = (leftHip.c + rightHip.c) / 2f,
                framingStatus = framingStatus,
                fullBodyInFrame = framingStatus == FramingStatus.READY,
                imageWidth = imageWidth,
                imageHeight = imageHeight,
            )
        }

        /**
         * 站位引导评估：依次检查人体可见、双脚完整、远近距离、居中位置
         */
        private fun evaluateFraming(
            pose: Pose,
            imageWidth: Int,
            imageHeight: Int,
            mirror: Boolean,
        ): FramingStatus {
            if (imageWidth <= 0 || imageHeight <= 0) return FramingStatus.NO_PERSON

            fun read(type: Int): PointF? {
                val lm = pose.getPoseLandmark(type) ?: return null
                if (lm.inFrameLikelihood < MIN_READY_CONF) return null
                var x = lm.position.x
                if (mirror) x = imageWidth - x
                return PointF(x, lm.position.y, lm.inFrameLikelihood)
            }

            val nose = read(PoseLandmark.NOSE)
            val ls = read(PoseLandmark.LEFT_SHOULDER)
            val rs = read(PoseLandmark.RIGHT_SHOULDER)
            val lh = read(PoseLandmark.LEFT_HIP)
            val rh = read(PoseLandmark.RIGHT_HIP)
            val lk = read(PoseLandmark.LEFT_KNEE)
            val rk = read(PoseLandmark.RIGHT_KNEE)
            val la = read(PoseLandmark.LEFT_ANKLE)
            val ra = read(PoseLandmark.RIGHT_ANKLE)

            if (ls == null || rs == null || lh == null || rh == null) {
                return FramingStatus.NO_PERSON
            }

            val marginX = imageWidth * EDGE_MARGIN
            val marginY = imageHeight * EDGE_MARGIN
            fun inBounds(p: PointF): Boolean {
                return p.x >= marginX && p.x <= imageWidth - marginX &&
                    p.y >= marginY && p.y <= imageHeight - marginY
            }

            // 头部或上半身被裁切往往是站太近
            if (nose == null || !inBounds(nose) || !inBounds(ls) || !inBounds(rs)) {
                return FramingStatus.TOO_CLOSE
            }

            // 双膝/双踝缺失或贴底边
            if (lk == null || rk == null || la == null || ra == null ||
                !inBounds(la) || !inBounds(ra)
            ) {
                return FramingStatus.FEET_CUT
            }

            val ankleBottomY = maxOf(la.y, ra.y)
            val bodyHeightRatio = (ankleBottomY - nose.y) / imageHeight.toFloat()
            if (bodyHeightRatio > MAX_BODY_HEIGHT_RATIO) {
                return FramingStatus.TOO_CLOSE
            }
            if (bodyHeightRatio < MIN_BODY_HEIGHT_RATIO) {
                return FramingStatus.TOO_FAR
            }

            val centerX = (ls.x + rs.x + lh.x + rh.x) / 4f
            val centerRatio = centerX / imageWidth.toFloat()
            if (centerRatio < 0.22f || centerRatio > 0.78f) {
                return FramingStatus.OFF_CENTER
            }

            return FramingStatus.READY
        }
    }
}

data class PointF(val x: Float, val y: Float, val c: Float = 1f)

data class LandmarkPoint(
    val type: Int,
    val x: Float,
    val y: Float,
    val confidence: Float,
)

data class PoseResult(
    val landmarks: List<LandmarkPoint>,
    val leftHip: PointF,
    val rightHip: PointF,
    val leftShoulder: PointF,
    val rightShoulder: PointF,
    val leftAnkle: PointF?,
    val rightAnkle: PointF?,
    val leftWrist: PointF?,
    val rightWrist: PointF?,
    val hipConfidence: Float,
    val framingStatus: FramingStatus,
    val fullBodyInFrame: Boolean,
    val imageWidth: Int,
    val imageHeight: Int,
)
