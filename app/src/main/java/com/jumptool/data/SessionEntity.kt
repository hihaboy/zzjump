package com.jumptool.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val jumpCount: Int,
    val durationMs: Long,
    val calories: Int,
    val avgSpeed: Int, // 次/分
    val startedAt: Long,
    val endedAt: Long,
)
