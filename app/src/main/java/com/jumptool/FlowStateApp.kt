package com.jumptool

import android.app.Application
import com.jumptool.data.AppDatabase
import com.jumptool.data.SessionRepository

class FlowStateApp : Application() {
    val database by lazy { AppDatabase.get(this) }
    val repository by lazy { SessionRepository(database.sessionDao()) }
}
