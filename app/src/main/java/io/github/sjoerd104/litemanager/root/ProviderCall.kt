package io.github.sjoerd104.litemanager.root

import android.content.AttributionSource
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import kotlin.system.exitProcess

/**
 * Only used by [Migration.cleanupOnce] for now.
 *
 * Small helper started with root through `app_process` (like Android's own `content call`,
 * which can't pass a list extra). Usage:
 * `ProviderCall <authority> <method> <listKey> <item>...`
 * Calls [method] on the content provider with a Bundle holding a string list under [listKey].
 * Runs as root, which passes the provider's permission check. Prints "ok" or "error <message>".
 */
object ProviderCall {

    @JvmStatic
    fun main(args: Array<String>) {
        val code = try {
            require(args.size >= 3) { "usage: <authority> <method> <listKey> <item>..." }
            call(args[0], args[1], Bundle().apply { putStringArrayList(args[2], ArrayList(args.drop(3))) })
            println("ok")
            0
        } catch (t: Throwable) {
            val cause = (t as? java.lang.reflect.InvocationTargetException)?.targetException ?: t
            println("error ${cause.javaClass.simpleName}: ${cause.message}")
            1
        }
        exitProcess(code)
    }

    private fun call(authority: String, method: String, extras: Bundle) {
        val am = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null)!!
        val token = Binder()
        val get = am.javaClass.methods.first { it.name == "getContentProviderExternal" && it.parameterCount == 4 }
        val holder = get.invoke(am, authority, 0, token, "*litemanager*")
            ?: throw IllegalStateException("Provider $authority not found")
        val provider = holder.javaClass.getField("provider").get(holder)!!
        try {
            val source = AttributionSource.Builder(Binder.getCallingUid()).setPackageName("root").build()
            val callMethod = provider.javaClass.methods.first { it.name == "call" && it.parameterCount == 5 }
            callMethod.invoke(provider, source, authority, method, null, extras)
        } finally {
            runCatching {
                am.javaClass.methods.firstOrNull { it.name == "removeContentProviderExternalAsUser" && it.parameterCount == 3 }
                    ?.invoke(am, authority, token as IBinder, 0)
            }
        }
    }
}
