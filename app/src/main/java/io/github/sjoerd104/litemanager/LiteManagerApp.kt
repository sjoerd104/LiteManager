package io.github.sjoerd104.litemanager

import android.app.Application
import io.github.sjoerd104.litemanager.root.Root

class LiteManagerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Root.init()
    }
}
