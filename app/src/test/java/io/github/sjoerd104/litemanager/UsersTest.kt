package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.data.Permissions
import io.github.sjoerd104.litemanager.data.RunningApps
import io.github.sjoerd104.litemanager.root.AppOps
import io.github.sjoerd104.litemanager.root.Users
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UsersTest {

    private fun fixture(name: String): List<String> =
        javaClass.getResource("/fixtures/$name")!!.readText().lines()

    /** Real output from a OnePlus 13 with three ColorOS app clones (users 997-999). */
    @Test
    fun parsesUserList() {
        val users = Users.parseList(fixture("users_clones.txt"))
        assertEquals(listOf(0, 997, 998, 999), users.map { it.id })
        assertEquals("Main", users[0].label)
        assertFalse(users[0].isClone)
        assertTrue(users.drop(1).all { it.isClone && it.running })
        assertEquals("Clone 997", users[1].label)
    }

    @Test
    fun parsesPackageList() {
        val pkgs = Users.parsePackages(listOf("package:com.a.b", "package:com.c.d", "", "12", "No operations."))
        assertEquals(setOf("com.a.b", "com.c.d"), pkgs)
    }

    @Test
    fun uidInOtherUser() {
        assertEquals(99_710_344, Users.uidFor(997, 10_344))
        assertEquals(10_344, Users.uidFor(0, 99_910_344))
        assertEquals(998, Users.userOf(99_810_344))
    }

    /** A clone user with no app ops set prints "No operations." */
    @Test
    fun cloneWithoutOps() {
        assertTrue(AppOps.parse(listOf("No operations.", "Default mode: allow")).isEmpty())
    }

    @Test
    fun runningAppsSplitPerUser() {
        val pkg = "com.alibaba.intl.android.apps.poseidon"
        val ps = RunningApps.parsePs(
            listOf(
                "u0_a344 100 50000 $pkg",
                "u997_a344 101 40000 $pkg",
                "u997_a344 102 30000 $pkg:channel",
                "u999_a344 103 20000 $pkg:channel",
            ),
        )
        val apps = RunningApps.group(ps, setOf(pkg))
        assertEquals(setOf(0, 997, 999), apps.map { it.userId }.toSet())
        val clone = apps.single { it.userId == 997 }
        assertEquals(2, clone.processes.size)
        assertEquals(99_710_344, clone.uid)
        assertEquals("$pkg@997", clone.key)
    }

    /**
     * Shape of `dumpsys package` (written by hand, not yet a real dump): install
     * permissions above the user sections must not leak into a user's grants.
     */
    @Test
    fun userGrantsFromDumpsys() {
        val dump = """
            Packages:
              Package [com.example] (abc):
                install permissions:
                  android.permission.INTERNET: granted=true
                User 0: ceDataInode=1 installed=true hidden=false
                  gids=[3003]
                  runtime permissions:
                    android.permission.CAMERA: granted=true, flags=[ USER_SET ]
                    android.permission.RECORD_AUDIO: granted=false, flags=[ ]
                User 997: ceDataInode=2 installed=true hidden=false
                  runtime permissions:
                    android.permission.CAMERA: granted=false, flags=[ ]
                    android.permission.RECORD_AUDIO: granted=true, flags=[ USER_SET ]
            Queries:
              android.permission.CAMERA: granted=true
        """.trimIndent().lines()

        val clone = Permissions.parseUserGrants(dump, 997)!!
        assertEquals(mapOf("android.permission.CAMERA" to false, "android.permission.RECORD_AUDIO" to true), clone)
        assertEquals(true, Permissions.parseUserGrants(dump, 0)!!["android.permission.CAMERA"])
        assertNull(Permissions.parseUserGrants(dump, 998))
    }

    /** Real `dumpsys package` of an app with 3 clones. "User N:" also appears under Queries. */
    @Test
    fun userGrantsFromRealDump() {
        val dump = fixture("dumpsys_package_alibaba.txt")
        val main = Permissions.parseUserGrants(dump, 0)!!
        val clone = Permissions.parseUserGrants(dump, 997)!!
        assertEquals(false, main["android.permission.READ_MEDIA_VIDEO"])
        assertEquals(false, clone["android.permission.READ_MEDIA_VIDEO"])
        // Clone 998 has video access while the main app doesn't.
        assertEquals(true, Permissions.parseUserGrants(dump, 998)!!["android.permission.READ_MEDIA_VIDEO"])
        assertEquals(true, clone["android.permission.ACCESS_LOCAL_NETWORK"])
        // Install permissions sit above the user sections and must not leak in.
        assertNull(clone["android.permission.WAKE_LOCK"])
        assertTrue(Permissions.parseUserGrants(dump, 999)!!.isNotEmpty())
    }
}
