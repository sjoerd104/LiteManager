package io.github.sjoerd104.litemanager.root

import android.accounts.Account
import android.os.Bundle
import android.os.IBinder
import android.system.Os
import java.io.File
import java.lang.reflect.Method
import kotlin.system.exitProcess

/**
 * Small helper that LiteManager starts with root through `app_process` (not part of the app's
 * UI). Usage: `AccountRestorer <accounts.json> <uid> <package>`.
 *
 * It reads the accounts file (root-only, deleted right away), then switches to the app's uid
 * and adds the accounts through Android's account service. Android only lets the app that
 * provides an account type add accounts of that type, which is why it runs as that app.
 * Prints one line per account: "added <type>", "updated <type>" or "error <message>".
 */
object AccountRestorer {

    @JvmStatic
    fun main(args: Array<String>) {
        val code = try {
            run(args)
        } catch (t: Throwable) {
            println("error ${t.javaClass.simpleName}: ${t.message}")
            1
        }
        exitProcess(code)
    }

    private fun run(args: Array<String>): Int {
        require(args.size == 3) { "usage: <accounts.json> <uid> <package>" }
        val file = File(args[0])
        val json = try { file.readText() } finally { file.delete() }
        val uid = args[1].toInt()
        val pkg = args[2]
        val accounts = Accounts.fromJson(json)

        // Deprecated for apps (they can't change uid), but this runs as root outside any app.
        @Suppress("DEPRECATION")
        Os.setgid(uid)
        @Suppress("DEPRECATION")
        Os.setuid(uid)

        val binder = Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java).invoke(null, "account") as IBinder
        val service = Class.forName("android.accounts.IAccountManager\$Stub")
            .getMethod("asInterface", IBinder::class.java).invoke(null, binder)!!
        val methods = service.javaClass.methods
        fun find(name: String, vararg counts: Int): Method? =
            counts.asSequence().mapNotNull { n -> methods.firstOrNull { it.name == name && it.parameterCount == n } }.firstOrNull()

        val add = find("addAccountExplicitly", 4, 3) ?: error("addAccountExplicitly not found")
        val setPassword = find("setPassword", 2)
        val setUserData = find("setUserData", 3)
        val setAuthToken = find("setAuthToken", 3)
        val setVisibility = find("setAccountVisibility", 3)

        var failed = false
        for (a in accounts) {
            try {
                val account = Account(a.name, a.type)
                val extras = Bundle().apply { a.extras.forEach { (k, v) -> putString(k, v) } }
                val added = if (add.parameterCount == 4) add.invoke(service, account, a.password, extras, pkg) as Boolean
                else add.invoke(service, account, a.password, extras) as Boolean
                if (!added) {
                    // Already there: bring its values up to date.
                    setPassword?.invoke(service, account, a.password)
                    a.extras.forEach { (k, v) -> setUserData?.invoke(service, account, k, v) }
                }
                a.tokens.forEach { (type, token) -> setAuthToken?.invoke(service, account, type, token) }
                a.visibility.forEach { (p, v) ->
                    if (p != pkg) runCatching { setVisibility?.invoke(service, account, p, v) }
                }
                println("${if (added) "added" else "updated"} ${a.type}")
            } catch (t: Throwable) {
                val cause = (t as? java.lang.reflect.InvocationTargetException)?.targetException ?: t
                println("error ${a.type}: ${cause.javaClass.simpleName}: ${cause.message}")
                failed = true
            }
        }
        return if (failed) 1 else 0
    }
}
