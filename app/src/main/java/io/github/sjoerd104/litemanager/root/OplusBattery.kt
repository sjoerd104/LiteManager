package io.github.sjoerd104.litemanager.root

import android.content.Context

/**
 * ColorOS / OxygenOS per-app battery choice (Allow background activity / Smart / Restrict),
 * found by reading the battery app (com.oplus.battery, ColorOS 17):
 *
 * - Its provider `com.oplus.powermanager` has `power_control_add_white_list` (→ Allow) and
 *   `power_control_remove_white_list` (→ back to Smart), each taking a string list
 *   "pc_white_list". Restrict has no such call.
 * - The page for one app is PowerControlActivity with extras pkgName, title and drainType "APP".
 */
object OplusBattery {

    private const val AUTHORITY = "com.oplus.powermanager"
    private const val LIST_KEY = "pc_white_list"
    private const val PAGE = "com.oplus.battery/com.oplus.powermanager.fuelgaue.PowerControlActivity"

    /** Sets [pkg] to Allow background activity ([allowed]) or back to Smart. */
    suspend fun setAllowed(context: Context, pkg: String, allowed: Boolean): CmdResult {
        val p = Root.checkPackage(pkg)
        val method = if (allowed) "power_control_add_white_list" else "power_control_remove_white_list"
        val apk = Backups.q(context.applicationInfo.sourceDir)
        val r = Root.exec("( CLASSPATH=$apk app_process /system/bin ${ProviderCall::class.java.name} $AUTHORITY $method $LIST_KEY $p 2>&1 )")
        val ok = r.isSuccess && r.out.any { it.trim() == "ok" }
        return if (ok) CmdResult(0, emptyList(), emptyList())
        else CmdResult(1, emptyList(), listOf(r.out.firstOrNull { it.startsWith("error") }?.removePrefix("error ") ?: r.message))
    }

    /** Opens ColorOS's Allow / Smart / Restrict page for [pkg]. */
    suspend fun openPage(pkg: String, label: String): CmdResult =
        Root.exec(
            "am start --user 0 -n $PAGE --es pkgName ${Root.checkPackage(pkg)} --es title ${Backups.q(label)} --es drainType APP",
        )
}
