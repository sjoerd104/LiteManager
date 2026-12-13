package io.github.sjoerd104.litemanager.root

/**
 * Which Android skin the phone runs. Features that only exist on one skin (like
 * ColorOS's own per-app battery option) are shown only there. New skins get a
 * family here plus their own reader where they're needed.
 */
enum class RomFamily(val title: String) {
    /** ColorOS, OxygenOS and realme UI share the same OPlus base. */
    ColorOS("ColorOS / OxygenOS"),
    HyperOS("HyperOS"),
    Miui("MIUI"),
    OneUI("One UI"),
    Other("Android"),
}

data class RomInfo(val family: RomFamily, val version: String) {
    val isColorOS get() = family == RomFamily.ColorOS

    /** "ColorOS / OxygenOS V16.0.0", or just "Android" when nothing special was found. */
    val description get() = if (version.isBlank()) family.title else "${family.title} $version"
}

object Rom {

    private val PROP = Regex("""^\[([^\]]+)]: \[(.*)]$""")

    @Volatile private var cached: RomInfo? = null

    /** `getprop` output → key/value map. */
    fun parseProps(lines: List<String>): Map<String, String> =
        lines.mapNotNull { PROP.find(it.trim())?.destructured?.let { (k, v) -> k to v } }.toMap()

    /**
     * Picks the skin from system properties. [hasOplusBattery] is a fallback for
     * ColorOS builds that don't set `ro.build.version.oplusrom`.
     */
    fun fromProps(props: Map<String, String>, hasOplusBattery: Boolean = false): RomInfo {
        fun prop(key: String) = props[key].orEmpty().trim()
        return when {
            // ".display" is the version the phone shows in Settings (17.0.1 vs 17.0.0).
            prop("ro.build.version.oplusrom").isNotEmpty() -> RomInfo(
                RomFamily.ColorOS,
                prop("ro.build.version.oplusrom.display").ifEmpty { prop("ro.build.version.oplusrom") },
            )
            hasOplusBattery -> RomInfo(RomFamily.ColorOS, "")
            prop("ro.mi.os.version.name").isNotEmpty() -> RomInfo(RomFamily.HyperOS, prop("ro.mi.os.version.name"))
            prop("ro.miui.ui.version.name").isNotEmpty() -> RomInfo(RomFamily.Miui, prop("ro.miui.ui.version.name"))
            prop("ro.build.version.oneui").isNotEmpty() -> RomInfo(RomFamily.OneUI, prop("ro.build.version.oneui"))
            else -> RomInfo(RomFamily.Other, "")
        }
    }

    /** Reads the properties once and remembers the result. */
    /** The skin if it was read already (null before the first [detect]). */
    val known: RomInfo? get() = cached

    suspend fun detect(): RomInfo {
        cached?.let { return it }
        val props = parseProps(Root.exec("getprop").out)
        val oplusBattery = props["ro.build.version.oplusrom"].isNullOrBlank() &&
            Root.exec("pm path com.oplus.battery").out.any { it.startsWith("package:") }
        return fromProps(props, oplusBattery).also { cached = it }
    }
}
