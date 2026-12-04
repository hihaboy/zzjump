package com.jumptool.camera

import android.content.Context
import android.util.Log
import android.util.Range
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.jumptool.pose.PoseAnalyzer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * CameraX 绑定：Preview + ImageAnalysis
 */
class CameraBind(
    private val context: Context,
) {
    private var cameraProvider: ProcessCameraProvider? = null
    private var analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    private fun ensureExecutor() {
        if (analysisExecutor.isShutdown) {
            analysisExecutor = Executors.newSingleThreadExecutor()
        }
    }

    fun bind(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        useFront: Boolean,
        analyzer: PoseAnalyzer,
        onBindResult: (Throwable?) -> Unit = {},
    ) {
        ensureExecutor()
        analyzer.isFrontCamera = useFront
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider
                provider.unbindAll()

                val selector = CameraSelector.Builder()
                    .requireLensFacing(
                        if (useFront) {
                            CameraSelector.LENS_FACING_FRONT
                        } else {
                            CameraSelector.LENS_FACING_BACK
                        },
                    )
                    .build()

                // 统一 4:3 画幅对齐预览与骨架坐标，并请求 30 FPS 减少室内自动降帧导致的快跳模糊
                val previewSelector = ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .build()

                val preview = Preview.Builder()
                    .setResolutionSelector(previewSelector)
                    .setTargetFrameRate(Range(30, 30))
                    .build()
                    .also { it.setSurfaceProvider(previewView.surfaceProvider) }

                // 分析流下调至 ~640x480（不影响预览画质），降低 YUV 转换开销以稳住 30 FPS 实时推理
                val resolutionSelector = ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(640, 480),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                        ),
                    )
                    .build()

                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                    .setResolutionSelector(resolutionSelector)
                    .build()
                    .also { it.setAnalyzer(analysisExecutor, analyzer) }

                provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                Log.i(TAG, "camera bound front=$useFront")
                onBindResult(null)
            } catch (e: Exception) {
                Log.e(TAG, "bind failed", e)
                onBindResult(e)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun unbind() {
        try {
            cameraProvider?.unbindAll()
        } catch (e: Exception) {
            Log.w(TAG, "unbind", e)
        }
    }

    fun shutdown() {
        unbind()
        if (!analysisExecutor.isShutdown) {
            analysisExecutor.shutdown()
        }
    }

    companion object {
        private const val TAG = "CameraBind"
    }
}
