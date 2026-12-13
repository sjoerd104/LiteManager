package io.github.sjoerd104.litemanager.root

import android.content.ComponentName
import android.content.Context
import android.content.pm.ComponentInfo
import android.content.pm.PackageManager
import io.github.sjoerd104.litemanager.data.Trackers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Base64

enum class ComponentType(val title: String, val ifwTag: String?) {
    Activity("Activities", "activity"),
    Service("Services", "service"),
    Receiver("Receivers", "broadcast"),
    /** The Intent Firewall can't block providers; they are disabled with `pm disable` instead. */
    Provider("Providers", null),
}

data class AppComponent(
    val type: ComponentType,
    /** Full class name. */
    val className: String,
    val exported: Boolean,
    /** Turned off with `pm disable` or by the app at runtime (an explicit "disabled" state). */
    val disabled: Boolean,
    /**
     * Off in the app's own manifest and never switched on: libraries like WorkManager ship
     * components this way and enable them only when needed. Not a block, so not counted as one.
     */
    val offByApp: Boolean,
    /** Blocked by LiteManager's own Intent Firewall rules. */
    val blockedByUs: Boolean,
    /** Blocked by a rule file from another app (e.g. App Manager). */
    val blockedByOther: Boolean,
    /** Name of the tracker this component belongs to (e.g. "Firebase Analytics"), if any. */
    val tracker: String? = null,
) {
    val shortName get() = className.substringAfterLast('.')
    val isBlocked get() = blockedByUs || blockedByOther || disabled
}

/**
 * Intent Firewall (IFW) rule files in /data/system/ifw. Android reloads them
 * as soon as a file changes, no reboot needed.
 */
object IfwRules {

    private val TAG_BLOCK = Regex("""<(activity|service|broadcast)\b[^>]*>(.*?)</\1>""", RegexOption.DOT_MATCHES_ALL)
    private val FILTER = Regex("""<component-filter\s+name\s*=\s*"([^"]+)"""")
    private val CONDITIONS = listOf("<not", "<sender", "<intent-filter", "<or", "<and", "<port")

    /**
     * All blocked components per IFW tag, from one rule file. Names are "pkg/full.Class".
     * Rules with extra conditions (only for some senders, only some intents) don't block a
     * component outright, so they're skipped; LiteManager's own "block wake-ups" file is one.
     */
    fun parse(xml: String): Map<String, Set<String>> {
        val out = HashMap<String, MutableSet<String>>()
        for (block in TAG_BLOCK.findAll(xml)) {
            if (!block.value.contains("block=\"true\"")) continue
            if (CONDITIONS.any { block.groupValues[2].contains(it) }) continue
            val set = out.getOrPut(block.groupValues[1]) { mutableSetOf() }
            FILTER.findAll(block.groupValues[2]).forEach { set += it.groupValues[1] }
        }
        return out
    }

    /** Rule file blocking [blocked] (IFW tag → full class names) of [pkg]. Empty map = no rules. */
    fun build(pkg: String, blocked: Map<String, Set<String>>): String = buildString {
        append("<rules>\n")
        for ((tag, classes) in blocked.toSortedMap()) {
            if (classes.isEmpty()) continue
            append("  <").append(tag).append(" block=\"true\" log=\"false\">\n")
            for (cls in classes.sorted()) append("    <component-filter name=\"").append(pkg).append('/').append(cls).append("\" />\n")
            append("  </").append(tag).append(">\n")
        }
        append("</rules>\n")
    }

    fun fileFor(pkg: String) = "/data/system/ifw/litemanager_$pkg.xml"

    /** LiteManager's "block wake-ups from other apps" rules for one app. */
    fun wakeupsFileFor(pkg: String) = "/data/system/ifw/litemanager_wakeups_$pkg.xml"

    /**
     * Blocks starting/binding [services] and sending broadcasts to [receivers] (class names of
     * [pkg]) unless the sender is Android itself or signed like the app (the app, its clones,
     * its sister apps). So system jobs, alarms, widgets and the app itself still work.
     *
     * The sender type is spelled `system|signature` in AOSP's SenderFilter; an unknown value
     * makes Android skip the whole file. Like every IFW receiver rule, it only catches
     * broadcasts aimed at the component: Android checks broadcasts against the intent as
     * sent, so an implicit broadcast has no component to match.
     */
    fun buildWakeups(pkg: String, services: Collection<String>, receivers: Collection<String>): String = buildString {
        append("<rules>\n")
        for ((tag, classes) in listOf("service" to services, "broadcast" to receivers)) {
            if (classes.isEmpty()) continue
            append("  <").append(tag).append(" block=\"true\" log=\"false\">\n")
            append("    <not><sender type=\"system|signature\" /></not>\n")
            for (cls in classes.sorted()) append("    <component-filter name=\"").append(pkg).append('/').append(cls).append("\" />\n")
            append("  </").append(tag).append(">\n")
        }
        append("</rules>\n")
    }

    private const val MARKER = "##FILE "

    /** Splits the combined `cat` output into (file path → content). Tolerates files without a final newline. */
    fun splitFiles(lines: List<String>): Map<String, String> {
        val out = LinkedHashMap<String, StringBuilder>()
        var current: StringBuilder? = null
        for (line in lines) {
            val at = line.indexOf(MARKER)
            if (at >= 0) {
                if (at > 0) current?.append(line, 0, at)?.append('\n')
                current = StringBuilder().also { out[line.substring(at + MARKER.length).trim()] = it }
            } else {
                current?.append(line)?.append('\n')
            }
        }
        return out.mapValues { it.value.toString() }
    }

    /**
     * Our own rules for [pkg] (IFW tag → class names) from [ownFile], and the class
     * names of [pkg] that any other file blocks.
     */
    fun ownAndOthers(lines: List<String>, pkg: String, ownFile: String): Pair<Map<String, Set<String>>, Set<String>> {
        val mine = HashMap<String, Set<String>>()
        val others = HashSet<String>()
        for ((file, xml) in splitFiles(lines)) {
            val rules = parse(xml)
            if (file == ownFile) {
                rules.forEach { (tag, names) -> mine[tag] = names.filter { it.startsWith("$pkg/") }.map { it.substringAfter('/') }.toSet() }
            } else {
                rules.values.flatten().filter { it.startsWith("$pkg/") }.forEach { others += it.substringAfter('/') }
            }
        }
        return mine to others
    }
}

object Components {

    private val DISABLED = PackageManager.MATCH_DISABLED_COMPONENTS.toLong()
    private val FLAGS = PackageManager.GET_ACTIVITIES.toLong() or PackageManager.GET_SERVICES.toLong() or
        PackageManager.GET_RECEIVERS.toLong() or PackageManager.GET_PROVIDERS.toLong()

    /** Reads every IFW file: our own rules for [pkg], and rules for [pkg] from anyone else. */
    private suspend fun readIfw(pkg: String): Pair<Map<String, Set<String>>, Set<String>> {
        // printf puts the marker on its own line even when the previous file has no trailing newline.
        val r = Root.exec("""for f in /data/system/ifw/*.xml; do [ -f "${'$'}f" ] && printf '\n##FILE %s\n' "${'$'}f" && cat "${'$'}f"; done""")
        return IfwRules.ownAndOthers(r.out, pkg, IfwRules.fileFor(pkg))
    }

    suspend fun load(context: Context, pkg: String): List<AppComponent> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val trackers = Trackers.signatures(context)
        val info = packageInfo(pm, pkg) ?: return@withContext emptyList()
        val (mine, others) = readIfw(Root.checkPackage(pkg))

        fun make(type: ComponentType, ci: ComponentInfo, exported: Boolean): AppComponent {
            val state = runCatching { pm.getComponentEnabledSetting(ComponentName(pkg, ci.name)) }
                .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            val disabled = state != PackageManager.COMPONENT_ENABLED_STATE_ENABLED &&
                state != PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            val offByApp = state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && !ci.enabled
            val ours = type.ifwTag?.let { mine[it]?.contains(ci.name) } == true
            return AppComponent(type, ci.name, exported, disabled, offByApp, ours, ci.name in others, trackers.match(ci.name))
        }

        buildList {
            info.activities.forEach { add(make(ComponentType.Activity, it, it.exported)) }
            info.services.forEach { add(make(ComponentType.Service, it, it.exported)) }
            info.receivers.forEach { add(make(ComponentType.Receiver, it, it.exported)) }
            info.providers.forEach { add(make(ComponentType.Provider, it, it.exported)) }
        }.sortedWith(compareBy<AppComponent> { it.type.ordinal }.thenBy { it.shortName.lowercase() })
    }

    private class ComponentLists(
        val activities: List<ComponentInfo>,
        val services: List<ComponentInfo>,
        val receivers: List<ComponentInfo>,
        val providers: List<ComponentInfo>,
    )

    /**
     * All four component lists. Asking for everything in one call can fail for very big apps
     * (Google Play services has thousands of components and the answer doesn't fit through
     * Binder), so on failure each type is asked for on its own.
     */
    private fun packageInfo(pm: PackageManager, pkg: String): ComponentLists? {
        fun get(flags: Long) = pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags or DISABLED))
        runCatching { get(FLAGS) }.getOrNull()?.let { i ->
            return ComponentLists(i.activities.orEmpty().toList(), i.services.orEmpty().toList(), i.receivers.orEmpty().toList(), i.providers.orEmpty().toList())
        }
        // Package gone: no point trying the separate calls.
        runCatching { get(0) }.getOrNull() ?: return null
        return ComponentLists(
            runCatching { get(PackageManager.GET_ACTIVITIES.toLong()).activities.orEmpty().toList() }.getOrDefault(emptyList()),
            runCatching { get(PackageManager.GET_SERVICES.toLong()).services.orEmpty().toList() }.getOrDefault(emptyList()),
            runCatching { get(PackageManager.GET_RECEIVERS.toLong()).receivers.orEmpty().toList() }.getOrDefault(emptyList()),
            runCatching { get(PackageManager.GET_PROVIDERS.toLong()).providers.orEmpty().toList() }.getOrDefault(emptyList()),
        )
    }

    private fun checkClass(name: String): String {
        require(name.matches(Regex("^[A-Za-z0-9_.$]+$"))) { "Invalid class name: $name" }
        return name
    }

    /**
     * Blocks or allows one component. Activities, services and receivers go through
     * our IFW rule file; providers (and anything explicitly disabled) use pm enable/disable.
     */
    suspend fun setBlocked(context: Context, pkg: String, c: AppComponent, block: Boolean): CmdResult {
        val p = Root.checkPackage(pkg)
        val cls = checkClass(c.className)
        // Single quotes: inner class names contain '$', which the shell would expand.
        val tag = c.type.ifwTag
        if (!block) {
            // Allowing undoes every way it was blocked: turned off with pm, and/or our IFW rule.
            // Something the app itself left off in its manifest is not touched.
            if (c.disabled) {
                val r = Root.exec("pm enable --user 0 '$p/$cls'")
                if (!r.isSuccess || tag == null || !c.blockedByUs) return r
            } else if (tag == null) {
                return Root.exec("pm enable --user 0 '$p/$cls'")
            }
        } else if (tag == null) {
            return Root.exec("pm disable --user 0 '$p/$cls'")
        }

        val (mine, _) = readIfw(p)
        val updated = mine.toMutableMap()
        val set = updated[tag].orEmpty().toMutableSet()
        if (block) set += cls else set -= cls
        updated[tag] = set
        return writeRules(p, updated)
    }

    /**
     * Blocks (or allows) several components at once, e.g. all tracker components: one rule file
     * write for activities, services and receivers, pm disable/enable for providers.
     */
    suspend fun setBlockedMany(pkg: String, comps: List<AppComponent>, block: Boolean): CmdResult {
        val p = Root.checkPackage(pkg)
        val errors = mutableListOf<String>()
        for (c in comps) {
            val cls = checkClass(c.className)
            when {
                block && c.type.ifwTag == null && !c.disabled -> Root.exec("pm disable --user 0 '$p/$cls'")
                !block && c.disabled -> Root.exec("pm enable --user 0 '$p/$cls'")
                else -> null
            }?.let { if (!it.isSuccess) errors += it.message }
        }
        val (mine, _) = readIfw(p)
        val updated = mine.toMutableMap()
        for (c in comps) {
            val tag = c.type.ifwTag ?: continue
            val set = updated[tag].orEmpty().toMutableSet()
            if (block) set += c.className else set -= c.className
            updated[tag] = set
        }
        val w = writeRules(p, updated)
        if (!w.isSuccess) errors += w.message
        return if (errors.isEmpty()) CmdResult(0, emptyList(), emptyList()) else CmdResult(1, emptyList(), errors.take(3))
    }

    /** Our own component rules for every app (package → IFW tag → class names), for exporting. */
    suspend fun allOwnRules(): Map<String, Map<String, Set<String>>> {
        val r = Root.exec("for f in /data/system/ifw/litemanager_*.xml; do [ -f \"${'$'}f\" ] && printf '\\n##FILE %s\\n' \"${'$'}f\" && cat \"${'$'}f\"; done")
        return IfwRules.splitFiles(r.out)
            .filterKeys { !it.substringAfterLast('/').startsWith("litemanager_wakeups_") }
            .mapNotNull { (file, xml) ->
                val pkg = file.substringAfterLast("/litemanager_").removeSuffix(".xml")
                val rules = IfwRules.parse(xml).mapValues { (_, names) -> names.map { it.substringAfter('/') }.toSet() }
                if (rules.values.all { it.isEmpty() }) null else pkg to rules
            }.toMap()
    }

    /** Adds [rules] (IFW tag → class names) to our own rule file for [pkg], keeping what's there. */
    suspend fun addRules(pkg: String, rules: Map<String, Set<String>>): CmdResult {
        val p = Root.checkPackage(pkg)
        val (mine, _) = readIfw(p)
        val merged = (mine.keys + rules.keys).associateWith { tag ->
            (mine[tag].orEmpty() + rules[tag].orEmpty()).filter { it.matches(Regex("^[A-Za-z0-9_.$]+$")) }.toSet()
        }
        return writeRules(p, merged)
    }

    private suspend fun writeRules(pkg: String, rules: Map<String, Set<String>>): CmdResult =
        writeIfwFile(IfwRules.fileFor(pkg), if (rules.values.all { it.isEmpty() }) null else IfwRules.build(pkg, rules))

    /** Writes (or with null [xml], removes) a rule file. Android picks up the change right away. */
    internal suspend fun writeIfwFile(file: String, xml: String?): CmdResult {
        if (xml == null) return Root.exec("rm -f $file")
        val b64 = Base64.getEncoder().encodeToString(xml.toByteArray())
        return Root.exec(
            "echo $b64 | base64 -d > $file && chmod 644 $file && chown system:system $file && (restorecon $file 2>/dev/null; true)",
        )
    }

    /** Class names of the exported services and receivers: what other apps can start or wake. */
    internal fun exportedEntryPoints(context: Context, pkg: String): Pair<List<String>, List<String>>? {
        val lists = packageInfo(context.packageManager, pkg) ?: return null
        return lists.services.filter { it.exported }.map { it.name } to lists.receivers.filter { it.exported }.map { it.name }
    }
}
