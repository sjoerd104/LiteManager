package io.github.sjoerd104.litemanager

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import io.github.sjoerd104.litemanager.root.ActivityLauncher
import io.github.sjoerd104.litemanager.root.Root
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Target of home screen shortcuts made in Components: opens the chosen activity with root and
 * closes right away. Not exported, so only shortcuts LiteManager made can start it.
 */
class ShortcutActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pkg = intent.getStringExtra(EXTRA_PACKAGE)
        val cls = intent.getStringExtra(EXTRA_CLASS)
        if (pkg == null || cls == null) {
            finish()
            return
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val error = if (!Root.request()) "LiteManager has no root access"
            else runCatching { ActivityLauncher.open(pkg, cls) }.fold({ if (it.isSuccess) null else it.message }, { it.message })
            runOnUiThread {
                if (error != null) Toast.makeText(applicationContext, "Can't open: $error", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    companion object {
        const val EXTRA_PACKAGE = "package"
        const val EXTRA_CLASS = "class"
    }
}
