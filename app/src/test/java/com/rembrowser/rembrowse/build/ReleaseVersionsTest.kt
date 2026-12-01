package com.rembrowser.rembrowse.build

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The build numbering in buildSrc's ReleaseVersions, the same file app/build.gradle.kts uses. */
class ReleaseVersionsTest {

    @Test
    fun aVersionsCode_isXYZInTwoDigitSteps() {
        assertEquals(1602, ReleaseVersions.code("0.16.2"))
        assertEquals(10000, ReleaseVersions.code("1.0.0"))
        assertEquals(19999, ReleaseVersions.code("1.99.99"))
    }

    @Test
    fun aStableBuild_isTheReleaseVersionInSlot99() {
        val stable = ReleaseVersions.stable("0.16.3")
        assertEquals("0.16.3", stable.name)
        assertEquals(160399, stable.code)
        assertEquals("stable", stable.channel)
    }

    @Test
    fun aNightly_leadsUpToTheNextPatch() {
        val nightly = ReleaseVersions.nightly("0.16.2", 1)
        assertEquals("0.16.3-nightly.1", nightly.name)
        assertEquals(160301, nightly.code)
        assertEquals("nightly", nightly.channel)
        assertEquals("0.16.3-nightly.98", ReleaseVersions.nightly("0.16.2", 98).name)
        assertEquals(160398, ReleaseVersions.nightly("0.16.2", 98).code)
    }

    @Test
    fun everyBuildInstallsOverTheOnesBeforeIt() {
        // 0.16.2 shipped as versionCode 39, before this numbering
        val order = listOf(
            39,
            ReleaseVersions.nightly("0.16.2", 1).code,
            ReleaseVersions.nightly("0.16.2", 98).code,
            ReleaseVersions.stable("0.16.3").code,
            ReleaseVersions.nightly("0.16.3", 1).code,
            ReleaseVersions.stable("0.17.0").code
        )
        assertEquals(listOf(39, 160301, 160398, 160399, 160401, 170099), order)
        assertEquals(order.sorted(), order)
        assertTrue(order.zipWithNext().all { (a, b) -> a < b })
    }

    @Test
    fun forBuild_readsTheGradleProperties() {
        assertEquals("0.16.2", ReleaseVersions.forBuild("0.16.2", null, null).name)
        assertEquals(160299, ReleaseVersions.forBuild("0.16.2", "", null).code)
        assertEquals("A stable build ignores the number", 160299, ReleaseVersions.forBuild("0.16.2", "stable", "4").code)
        val nightly = ReleaseVersions.forBuild("0.16.2", "nightly", " 4 ")
        assertEquals("0.16.3-nightly.4", nightly.name)
        assertEquals(160304, nightly.code)
    }

    @Test
    fun forBuild_refusesWhatItCannotNumber() {
        fun refused(release: String, channel: String?, number: String?) =
            assertThrows(IllegalArgumentException::class.java) { ReleaseVersions.forBuild(release, channel, number) }

        refused("0.16.2", "beta", null)
        refused("0.16.2", "nightly", null)
        refused("0.16.2", "nightly", "")
        refused("0.16.2", "nightly", "0")
        refused("0.16.2", "nightly", "99")
        refused("0.16.2", "nightly", "seven")
        refused("0.100.0", null, null)
        refused("0.16.100", null, null)
        refused("0.16", null, null)
        refused("0.16.2-rc1", null, null)
        // No next patch to lead up to
        refused("0.16.99", "nightly", "1")
    }
}
