package io.github.sjoerd104.litemanager.root

/**
 * ColorOS / OxygenOS per-app battery page (Allow background activity / Smart / Restrict),
 * found by reading the battery app (com.oplus.battery, ColorOS 17): PowerControlActivity with
 * extras pkgName, title and drainType "APP".
 *
 * The choice itself can't be set from outside. The battery app's provider has
 * power_control_add_white_list, but that puts an app on a separate system-managed list (the
 * page then shows Allow greyed out), not the user's own choice, so LiteManager doesn't use it.
 */
object OplusBattery {

    private const val PAGE = "com.oplus.battery/com.oplus.powermanager.fuelgaue.PowerControlActivity"

    /** Opens ColorOS's Allow / Smart / Restrict page for [pkg]. */
    suspend fun openPage(pkg: String, label: String): CmdResult =
        Root.exec(
            "am start --user 0 -n $PAGE --es pkgName ${Root.checkPackage(pkg)} --es title ${Backups.q(label)} --es drainType APP",
        )
}
