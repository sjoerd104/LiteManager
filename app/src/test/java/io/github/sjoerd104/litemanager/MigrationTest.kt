package io.github.sjoerd104.litemanager

import io.github.sjoerd104.litemanager.root.Migration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MigrationTest {
    @Test fun testBuildLooksForOldTestBuildFirst() {
        assertEquals(
            listOf("io.github.sjoerd104.litemanager.debug", "io.github.sjoerd104.litemanager"),
            Migration.candidates("io.github.litemanager.debug"),
        )
    }

    @Test fun releaseLooksForOldReleaseFirst() {
        assertEquals(
            listOf("io.github.sjoerd104.litemanager", "io.github.sjoerd104.litemanager.debug"),
            Migration.candidates("io.github.litemanager"),
        )
    }

    @Test fun oldIdItselfNeverMigrates() {
        assertTrue(Migration.candidates("io.github.sjoerd104.litemanager.debug").isEmpty())
    }
}
