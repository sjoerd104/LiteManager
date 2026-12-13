package io.github.sjoerd104.litemanager.data

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import io.github.sjoerd104.litemanager.root.CmdResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A privacy-relevant group of runtime permissions, as Android's own settings show them. */
data class PermGroup(val id: String, val title: String, val permissions: List<String>) {
    /** Granted when switching the group on: never the "all the time" / "selected only" variants. */
    val grantOnEnable get() = permissions.filterNot { it in NOT_GRANTED_ON_ENABLE }

    companion object {
        private const val P = "android.permission."
        val NOT_GRANTED_ON_ENABLE = setOf(
            "${P}ACCESS_BACKGROUND_LOCATION",
            "${P}BODY_SENSORS_BACKGROUND",
            "${P}READ_MEDIA_VISUAL_USER_SELECTED",
        )

        val ALL = listOf(
            PermGroup("location", "Location", listOf("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "ACCESS_BACKGROUND_LOCATION").map { P + it }),
            PermGroup("camera", "Camera", listOf(P + "CAMERA")),
            PermGroup("microphone", "Microphone", listOf(P + "RECORD_AUDIO")),
            PermGroup("contacts", "Contacts", listOf("READ_CONTACTS", "WRITE_CONTACTS", "GET_ACCOUNTS").map { P + it }),
            PermGroup(
                "phone", "Phone",
                listOf("READ_PHONE_STATE", "READ_PHONE_NUMBERS", "CALL_PHONE", "ANSWER_PHONE_CALLS", "ADD_VOICEMAIL", "USE_SIP", "ACCEPT_HANDOVER").map { P + it },
            ),
            PermGroup("calllog", "Call logs", listOf("READ_CALL_LOG", "WRITE_CALL_LOG", "PROCESS_OUTGOING_CALLS").map { P + it }),
            PermGroup("sms", "SMS", listOf("SEND_SMS", "RECEIVE_SMS", "READ_SMS", "RECEIVE_WAP_PUSH", "RECEIVE_MMS").map { P + it }),
            PermGroup("calendar", "Calendar", listOf(P + "READ_CALENDAR", P + "WRITE_CALENDAR")),
            PermGroup("photos", "Photos and videos", listOf("READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "READ_MEDIA_VISUAL_USER_SELECTED").map { P + it }),
            PermGroup("audio", "Music and audio", listOf(P + "READ_MEDIA_AUDIO")),
            PermGroup("storage", "Files (older apps)", listOf(P + "READ_EXTERNAL_STORAGE", P + "WRITE_EXTERNAL_STORAGE")),
            PermGroup(
                "nearby", "Nearby devices",
                listOf("BLUETOOTH_CONNECT", "BLUETOOTH_SCAN", "BLUETOOTH_ADVERTISE", "NEARBY_WIFI_DEVICES", "UWB_RANGING").map { P + it },
            ),
            PermGroup("activity", "Physical activity", listOf(P + "ACTIVITY_RECOGNITION")),
            PermGroup("sensors", "Body sensors", listOf(P + "BODY_SENSORS", P + "BODY_SENSORS_BACKGROUND")),
            PermGroup("notifications", "Notifications", listOf(P + "POST_NOTIFICATIONS")),
        )

        fun byId(id: String) = ALL.find { it.id == id }
    }
}

/** One app's permissions of one group: what it asks for and what it has. */
data class GroupUse(val pkg: String, val requested: List<String>, val granted: Set<String>) {
    val allowed get() = granted.isNotEmpty()
}

object PermissionOverview {

    /** Uses per group id, for every installed app of the main user. */
    suspend fun load(context: Context): Map<String, List<GroupUse>> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val infos = runCatching {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        }.getOrDefault(emptyList())
        val out = PermGroup.ALL.associate { it.id to ArrayList<GroupUse>() }
        for (info in infos) {
            if (info.packageName == context.packageName) continue
            PermGroup.ALL.forEach { g -> useOf(info, g)?.let { out.getValue(g.id) += it } }
        }
        out
    }

    /** Fresh state of [pkg] for every group (after a change). */
    suspend fun loadOne(context: Context, pkg: String): Map<String, GroupUse?> = withContext(Dispatchers.IO) {
        val info = runCatching {
            context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        }.getOrNull()
        PermGroup.ALL.associate { g -> g.id to info?.let { useOf(it, g) } }
    }

    private fun useOf(info: PackageInfo, g: PermGroup): GroupUse? {
        val names = info.requestedPermissions ?: return null
        val flags = info.requestedPermissionsFlags ?: IntArray(names.size)
        val requested = ArrayList<String>()
        val granted = HashSet<String>()
        names.forEachIndexed { i, name ->
            if (name in g.permissions) {
                requested += name
                if (flags.getOrElse(i) { 0 } and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0) granted += name
            }
        }
        return if (requested.isEmpty()) null else GroupUse(info.packageName, requested, granted)
    }

    /** Short state line, like Android's own permission screens. */
    fun describe(g: PermGroup, u: GroupUse): String {
        fun has(p: String) = "android.permission.$p" in u.granted
        return when {
            !u.allowed -> "Not allowed"
            g.id == "location" && has("ACCESS_BACKGROUND_LOCATION") -> "Allowed all the time"
            g.id == "location" && has("ACCESS_FINE_LOCATION") -> "While in use, precise"
            g.id == "location" -> "While in use, approximate"
            g.id == "photos" && !has("READ_MEDIA_IMAGES") && !has("READ_MEDIA_VIDEO") -> "Selected photos only"
            g.id == "sensors" && has("BODY_SENSORS_BACKGROUND") -> "Allowed all the time"
            else -> "Allowed"
        }
    }

    /**
     * Turns [g] on or off for [u]'s app: off revokes everything it has in the group, on grants
     * what it asks for (except "all the time" and "selected only"). Android closes the app when
     * a permission is revoked.
     */
    suspend fun set(g: PermGroup, u: GroupUse, allow: Boolean): CmdResult {
        val perms = if (allow) u.requested.filter { it in g.grantOnEnable && it !in u.granted } else u.granted.toList()
        var last = CmdResult(0, emptyList(), emptyList())
        for (p in perms) {
            val r = Permissions.setGranted(u.pkg, p, allow)
            if (!r.isSuccess) return r
            last = r
        }
        return last
    }
}
