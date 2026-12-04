package com.jumptool.data

import kotlinx.coroutines.flow.Flow
import java.util.Calendar

class SessionRepository(private val dao: SessionDao) {

    fun observeSessions(): Flow<List<SessionEntity>> = dao.observeAll()
    fun observeTotalJumps(): Flow<Int> = dao.observeTotalJumps()
    fun observeTotalDuration(): Flow<Long> = dao.observeTotalDuration()
    fun observeSessionCount(): Flow<Int> = dao.observeSessionCount()
    fun observeBestJumps(): Flow<Int> = dao.observeBestJumps()

    suspend fun save(
        jumpCount: Int,
        durationMs: Long,
        calories: Int,
        avgSpeed: Int,
        startedAt: Long,
        endedAt: Long,
    ): Long {
        return dao.insert(
            SessionEntity(
                jumpCount = jumpCount,
                durationMs = durationMs,
                calories = calories,
                avgSpeed = avgSpeed,
                startedAt = startedAt,
                endedAt = endedAt,
            ),
        )
    }

    /**
     * 近 7 日每日跳数（支持中/英文短星期标签）
     */
    suspend fun last7DaysJumps(english: Boolean = false): List<Pair<String, Int>> {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        // 回溯到 6 天前 0 点
        cal.add(Calendar.DAY_OF_YEAR, -6)
        val since = cal.timeInMillis
        val sessions = dao.getSince(since)

        val dayLabels = if (english) {
            arrayOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        } else {
            arrayOf("日", "一", "二", "三", "四", "五", "六")
        }
        val dayStarts = LongArray(8)
        val labels = Array(7) { "" }
        for (i in 0 until 7) {
            dayStarts[i] = cal.timeInMillis
            labels[i] = dayLabels[cal.get(Calendar.DAY_OF_WEEK) - 1]
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        dayStarts[7] = cal.timeInMillis

        val buckets = IntArray(7)
        for (session in sessions) {
            val ts = session.startedAt
            if (ts < dayStarts[0] || ts >= dayStarts[7]) continue
            for (i in 0 until 7) {
                if (ts < dayStarts[i + 1]) {
                    buckets[i] += session.jumpCount
                    break
                }
            }
        }
        return List(7) { i -> labels[i] to buckets[i] }
    }
}

/**
 * 卡路里估算：MET≈12 × 时长(h) × 体重(kg)
 * 跳绳 MET 约 8.8–12.3，取 12 偏高强度
 */
fun estimateCalories(durationMs: Long, weightKg: Float): Int {
    val hours = durationMs / 3_600_000.0
    return (12.0 * hours * weightKg).toInt().coerceAtLeast(0)
}

fun estimateAvgSpeed(jumpCount: Int, durationMs: Long): Int {
    if (durationMs <= 0) return 0
    val minutes = durationMs / 60_000.0
    if (minutes <= 0) return 0
    return (jumpCount / minutes).toInt().coerceAtLeast(0)
}
