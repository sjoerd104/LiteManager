package io.github.sjoerd104.litemanager.root

import android.content.Context
import android.content.pm.PackageManager
import java.nio.ByteBuffer
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * The per-app Android ID (SSAID), like Swift Backup saves it. Some apps tie a login session or
 * a "known device" to it.
 *
 * Android stores it in /data/system/users/<user>/settings_ssaid.xml (binary XML, read and
 * written with Android's own abx2xml / xml2abx), one entry per app uid:
 * `<setting id=".." name="<uid>" value="<16 hex>" package="<pkg>" defaultValue=".." defaultSysSet="false" tag="null" />`.
 * The value is HMAC-SHA256(user key, app signing certificate), so on the same phone a
 * reinstalled app gets the same one back by itself; only after a clean flash (new user key) is
 * it different, and that's when the restore writes the old one back.
 *
 * Android keeps this table in memory and writes it back when it changes, so after a restore
 * the phone must be rebooted before the app is opened; otherwise Android may overwrite it.
 */
object Ssaid {

    data class Entry(val id: Long, val name: String, val value: String, val pkg: String)

    private val SETTING = Regex("""<setting id="(\d+)" name="([^"]*)" value="([^"]*)" package="([^"]*)"""")
    private val HEX16 = Regex("^[0-9a-f]{16}$")

    /** Note in a restore result when an old SSAID was written; the app shows a Reboot button for it. */
    const val REBOOT_NOTE = "reboot before opening"

    fun file(user: Int) = "/data/system/users/$user/settings_ssaid.xml"

    // ---- pure helpers (unit tested) ----

    fun parse(xml: List<String>): List<Entry> = xml.mapNotNull { line ->
        SETTING.find(line)?.groupValues?.let { Entry(it[1].toLong(), it[2], it[3], it[4]) }
    }

    /**
     * [xml] with [pkg]'s entry set to [value] under [uid]: an existing entry for the package or
     * the uid is replaced, otherwise a new one is added before `</settings>`.
     */
    fun withEntry(xml: List<String>, uid: Int, pkg: String, value: String): List<String> {
        require(HEX16.matches(value)) { "Not an SSAID: $value" }
        val entries = parse(xml)
        val nextId = (entries.maxOfOrNull { it.id } ?: 0) + 1
        val kept = xml.filterNot { line -> parse(listOf(line)).firstOrNull()?.let { it.pkg == pkg || it.name == uid.toString() } ?: false }
        val line = """  <setting id="$nextId" name="$uid" value="$value" package="$pkg" defaultValue="$value" defaultSysSet="false" tag="null" />"""
        val end = kept.indexOfLast { it.trim() == "</settings>" }
        require(end >= 0) { "No </settings> in the SSAID file" }
        return kept.subList(0, end) + line + kept.subList(end, kept.size)
    }

    /** What Android generates for an app with [signature] under [userKeyHex] (AOSP SettingsProvider). */
    fun generated(userKeyHex: String, signature: ByteArray): String {
        val key = userKeyHex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        mac.update(ByteBuffer.allocate(4).putInt(signature.size).array())
        mac.update(signature)
        return mac.doFinal().joinToString("") { "%02x".format(it) }.substring(0, 16)
    }

    // ---- on the phone ----

    private suspend fun readXml(user: Int): List<String>? {
        val r = Root.exec("abx2xml ${file(user)} -")
        return if (r.isSuccess && r.out.any { it.contains("<settings") }) r.out else null
    }

    /** [pkg]'s current SSAID on [user], or null when it has none yet. */
    suspend fun get(pkg: String, user: Int): String? =
        readXml(user)?.let { xml -> parse(xml).firstOrNull { it.pkg == pkg }?.value?.takeIf { HEX16.matches(it) } }

    /**
     * Puts [value] back as [pkg]'s SSAID on [user]. Returns true when the file was changed
     * (a reboot is needed before opening the app), false when Android already gives the app
     * this value (same phone) or it is already set.
     */
    suspend fun restore(context: Context, pkg: String, user: Int, value: String): Boolean {
        val p = Root.checkPackage(pkg)
        val xml = readXml(user) ?: throw IllegalStateException("Can't read the SSAID list")
        val entries = parse(xml)
        if (entries.any { it.pkg == p && it.value == value }) return false
        // Same phone: Android will hand out exactly this value by itself, no need to touch the file.
        val userKey = entries.firstOrNull { it.name == "userkey" }?.value
        val signature = signature(context, p)
        if (userKey != null && signature != null && entries.none { it.pkg == p } &&
            runCatching { generated(userKey, signature) }.getOrNull() == value
        ) return false

        val appId = context.packageManager.getApplicationInfo(p, PackageManager.ApplicationInfoFlags.of(PackageManager.MATCH_UNINSTALLED_PACKAGES.toLong())).uid % 100_000
        val updated = withEntry(xml, user * 100_000 + appId, p, value)
        val f = file(user)
        val label = Root.exec("stat -c %C $f").out.firstOrNull()?.trim().orEmpty()
        if (label.isEmpty() || label.contains("'")) throw IllegalStateException("Can't read the SSAID file's label")
        val tmp = "/data/local/tmp/litemanager_ssaid.xml"
        val b64 = Base64.getEncoder().encodeToString(updated.joinToString("\n", postfix = "\n").toByteArray())
        val r = Root.exec(
            "( umask 077; echo $b64 | base64 -d > $tmp && xml2abx $tmp $f.new && " +
                "chown system:system $f.new && chmod 600 $f.new && chcon '$label' $f.new && mv $f.new $f; r=\$?; rm -f $tmp $f.new; exit \$r )",
        )
        if (!r.isSuccess) throw IllegalStateException(r.message.ifBlank { "Writing the SSAID file failed" })
        return true
    }

    /** The certificate Android uses for the SSAID (the app's original signer). */
    private fun signature(context: Context, pkg: String): ByteArray? = runCatching {
        val info = context.packageManager.getPackageInfo(
            pkg,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
        ).signingInfo ?: return null
        val certs = if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
        certs?.firstOrNull()?.toByteArray()
    }.getOrNull()
}
