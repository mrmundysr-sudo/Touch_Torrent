package com.mundymorning.touchtorrent

import android.app.Application

class TouchTorrentApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
    }
}
