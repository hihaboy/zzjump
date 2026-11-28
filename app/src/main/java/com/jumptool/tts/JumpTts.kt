package com.jumptool.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

/**
 * 语音播报封装 —— 系统 TTS + 蜂鸣兜底
 * - 开始前倒计时 3/2/1/开始
 * - 1 分钟计时节点提醒：30秒 / 50秒 / 60秒时间到
 * - 计数里程碑提醒：100 / 150 / 170 / 180 个
 *
 * 仅在 TTS 未就绪或播报异常时使用 ToneGenerator 蜂鸣兜底，避免提示音掩盖人声。
 */
class JumpTts(context: Context) : TextToSpeech.OnInitListener {

    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = TextToSpeech(appContext, this)
    @Volatile
    private var ready: Boolean = false
    var enabled: Boolean = true

    private val countMilestones = intArrayOf(100, 150, 170, 180)
    private val announcedCounts = mutableSetOf<Int>()
    private val pending = ConcurrentLinkedQueue<String>()
    private val utterId = AtomicInteger(0)

    // 蜂鸣兜底：媒体流，仅在 TTS 不可用时启用
    private var tone: ToneGenerator? = try {
        ToneGenerator(AudioManager.STREAM_MUSIC, 85)
    } catch (e: Exception) {
        Log.w(TAG, "ToneGenerator init failed", e)
        null
    }

    private val params = Bundle().apply {
        putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            Log.e(TAG, "TTS init failed status=$status")
            ready = false
            return
        }
        val engine = tts ?: return

        try {
            // USAGE_MEDIA：走媒体音量，音量键可调
            engine.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
        } catch (e: Exception) {
            Log.w(TAG, "setAudioAttributes failed", e)
        }

        val langOk = pickLanguage(engine)
        if (!langOk) {
            Log.w(TAG, "no suitable TTS language, keep default")
        }

        try {
            engine.setSpeechRate(1.0f)
            engine.setPitch(1.0f)
        } catch (_: Exception) {
            // ignore
        }

        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                Log.d(TAG, "speak start id=$utteranceId")
            }

            override fun onDone(utteranceId: String?) {
                Log.d(TAG, "speak done id=$utteranceId")
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                Log.e(TAG, "speak error id=$utteranceId")
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                Log.e(TAG, "speak error id=$utteranceId code=$errorCode")
            }
        })

        ready = true
        Log.i(TAG, "TTS ready engine=${engine.defaultEngine} langOk=$langOk")
        flushPending()
        logMusicVolume()
    }

    private fun pickLanguage(engine: TextToSpeech): Boolean {
        val candidates = listOf(
            Locale.SIMPLIFIED_CHINESE,
            Locale.CHINESE,
            Locale.TRADITIONAL_CHINESE,
            Locale.getDefault(),
            Locale.US,
        )
        for (locale in candidates) {
            try {
                val r = engine.setLanguage(locale)
                if (r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED) {
                    Log.i(TAG, "TTS language set to $locale result=$r")
                    return true
                }
                Log.w(TAG, "language $locale unsupported result=$r")
            } catch (e: Exception) {
                Log.w(TAG, "setLanguage $locale failed", e)
            }
        }
        return false
    }

    private fun logMusicVolume() {
        try {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            Log.i(TAG, "STREAM_MUSIC volume=$cur/$max")
            if (cur == 0) {
                Log.w(TAG, "媒体音量为 0，TTS 会无声，请调高媒体音量")
            }
        } catch (e: Exception) {
            Log.w(TAG, "volume check failed", e)
        }
    }

    /** 到达 100 / 150 / 170 / 180 个时语音提醒（排队播报，不打断时间提醒） */
    fun onCount(count: Int) {
        if (!enabled || count <= 0) return
        for (milestone in countMilestones) {
            if (count >= milestone && announcedCounts.add(milestone)) {
                speak("${milestone}个", flush = false, fallbackTone = ToneGenerator.TONE_PROP_BEEP)
            }
        }
    }

    /** 倒计时数字（3/2/1） */
    fun speakCountdown(n: Int) {
        speak(n.toString(), flush = true, fallbackTone = ToneGenerator.TONE_PROP_BEEP2)
    }

    /** 开始提示：清晰播报“开始”，不被蜂鸣声遮挡 */
    fun speakGo() {
        speak("开始", flush = true, fallbackTone = ToneGenerator.TONE_PROP_ACK)
    }

    /** 1 分钟定时过程中的时间节点提醒（30秒 / 50秒） */
    fun speakTimeMark(seconds: Int) {
        val text = when (seconds) {
            30 -> "30秒，时间过半"
            50 -> "50秒，最后10秒"
            else -> "${seconds}秒"
        }
        speak(text, flush = false, fallbackTone = ToneGenerator.TONE_PROP_BEEP2)
    }

    /** 1 分钟倒计时结束提醒 */
    fun speakTimeUp(count: Int) {
        speak("时间到，完成${count}次", flush = true, fallbackTone = ToneGenerator.TONE_PROP_ACK)
    }

    /** 固定数量模式达标提醒 */
    fun speakTargetReached(count: Int) {
        speak("目标达成，完成${count}个", flush = true, fallbackTone = ToneGenerator.TONE_PROP_ACK)
    }

    /** 手动结束会话提醒 */
    fun speakSessionComplete(count: Int) {
        speak("完成${count}次", flush = true, fallbackTone = ToneGenerator.TONE_PROP_ACK)
    }

    fun speak(
        text: String,
        flush: Boolean = true,
        fallbackTone: Int = ToneGenerator.TONE_PROP_BEEP,
    ) {
        if (!enabled) return
        val engine = tts
        if (!ready || engine == null) {
            if (flush) pending.clear()
            pending.offer(text)
            Log.w(TAG, "TTS not ready, queued: $text")
            beep(fallbackTone, 140)
            return
        }
        val id = "jump_${utterId.incrementAndGet()}"
        val mode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val result = try {
            engine.speak(text, mode, params, id)
        } catch (e: Exception) {
            Log.e(TAG, "speak threw", e)
            TextToSpeech.ERROR
        }
        if (result == TextToSpeech.ERROR) {
            Log.e(TAG, "speak ERROR text=$text")
            beep(fallbackTone, 140)
        } else {
            Log.d(TAG, "speak queued text=$text mode=$mode id=$id")
        }
    }

    private fun beep(toneType: Int, durationMs: Int) {
        if (!enabled) return
        try {
            tone?.startTone(toneType, durationMs)
        } catch (e: Exception) {
            Log.w(TAG, "beep failed", e)
        }
    }

    private fun flushPending() {
        val engine = tts ?: return
        var first = true
        while (true) {
            val text = pending.poll() ?: break
            val id = "jump_${utterId.incrementAndGet()}"
            val mode = if (first) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            first = false
            try {
                engine.speak(text, mode, params, id)
            } catch (e: Exception) {
                Log.e(TAG, "flushPending failed", e)
            }
        }
    }

    fun reset() {
        announcedCounts.clear()
        pending.clear()
    }

    fun shutdown() {
        ready = false
        pending.clear()
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
            // ignore
        }
        tts = null
        try {
            tone?.release()
        } catch (_: Exception) {
            // ignore
        }
        tone = null
    }

    companion object {
        private const val TAG = "JumpTts"
    }
}
