package dev.roboct.cleanroot.am.root

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class CleanRootProfileTest {
    private val g74 = "5.10.252-g74b2e12baa96"
    private val g069 = "5.10.252-g069503b55c4a"
    private val k488 = "5.10.246-gd018cc32fc4f"
    private val g74Builds = listOf(
        "52641960013400520", "52641960018200520", "52641960020000520",
        "52641960021500520", "52641960026500520", "52641960028000520",
        "52641960030600520", "52641960031600520",
    )

    @Test fun profile488() {
        val p = CleanRoot.profileFor(k488, "eureka", "52433670048800520")
        assertNotNull(p)
        assertEquals("timer", p!!.timerAsset)
        assertEquals("488", p.label)
    }

    @Test fun profileV29AllNineBuilds() {
        assertEquals(8, g74Builds.size)
        for (b in g74Builds) {
            val p = CleanRoot.profileFor(g74, "eureka", b)
            assertNotNull("g74b2 build $b", p)
            assertEquals("timer_v29", p!!.timerAsset)
        }
        val p069 = CleanRoot.profileFor(g069, "eureka", "52641960034500520")
        assertNotNull(p069)
        assertEquals("timer_v29", p069!!.timerAsset)
        assertEquals(1, CleanRoot.PROFILES.count { it.kernels.contains(g069) })
    }

    @Test fun rejectsMismatchedPairsAndPublicLanternKernels() {
        assertNull(CleanRoot.profileFor(g74, "eureka", "52433670048800520"))
        assertNull(CleanRoot.profileFor(k488, "eureka", "52641960031600520"))
        assertNull(CleanRoot.profileFor(g74, "panther", "52641960031600520"))
        // Patched builds and the g3da kernel (different exploit) are excluded.
        assertNull(CleanRoot.profileFor("5.10.252-g6deb404545b9", "eureka", "53145330034700520"))
        assertNull(CleanRoot.profileFor("5.10.252-g5f77d6a0d7d3", "panther", "4183210022500610"))
        assertNull(CleanRoot.profileFor("5.10.252-g3da587732ff5", "eureka", "53145330037100520"))
        assertNull(CleanRoot.profileFor("5.10.252-g3da587732ff5", "eureka", "4183210024500610"))
        assertNull(CleanRoot.profileFor("5.10.246-gd018cc32fc4f", "eureka", "53145330037100520"))
    }

    @Test fun publicLanternProfilesQ3AndQ3S() {
        for (b in listOf("53145330026600520", "53145330033300520", "53145330037100520")) {
            assertEquals("timer_public", CleanRoot.profileFor("5.10.252-g6deb404545b9", "eureka", b)?.timerAsset)
            assertEquals("timer_public", CleanRoot.profileFor("5.10.252-g5f77d6a0d7d3", "eureka", b)?.timerAsset)
        }
        for (b in listOf("4183210021300610", "4183210012200610")) {
            assertEquals("timer_public_3s", CleanRoot.profileFor("5.10.252-g5f77d6a0d7d3", "panther", b)?.timerAsset)
            assertEquals("timer_public_3s", CleanRoot.profileFor("5.10.252-g6deb404545b9", "panther", b)?.timerAsset)
        }
        // Quest 3S 2250: g3da uses the CVE-2026-52910 reuseport chain (timer_public_3s).
        assertEquals("timer_public_3s", CleanRoot.profileFor("5.10.252-g3da587732ff5", "panther", "4183210024500610")?.timerAsset)
    }

    @Test fun gateBypassIsOffByDefaultAndRespectsDevOverride() {
        assertNull(CleanRoot.resolveProfile("5.10.999-test", "eureka", "999", allowUnsupported = false))
        val auto = CleanRoot.resolveProfile("5.10.999-test", "eureka", "999", allowUnsupported = true)
        assertNotNull(auto)
        assertEquals("timer_v29", auto!!.timerAsset)
        val forced = CleanRoot.resolveProfile("5.10.999-test", "eureka", "999", true, "timer")
        assertEquals("timer", forced!!.timerAsset)
        assertEquals("timer_v29", CleanRoot.resolveProfile("5.10.999-test", "eureka", "999", true, "timer_v29")!!.timerAsset)
        // Known pair wins over the dev override.
        assertEquals("timer", CleanRoot.resolveProfile(k488, "eureka", "52433670048800520", true, "timer_v29")!!.timerAsset)
    }

    @Test fun assetsExistForBothProfiles() {
        val dir = listOf(File("src/main/assets/cleanroom"), File("app/src/main/assets/cleanroom"))
            .firstOrNull { it.isDirectory }
        assertNotNull("cleanroom assets dir", dir)
        for (p in CleanRoot.PROFILES) {
            val f = File(dir, p.timerAsset)
            assertEquals("$f should be a non-empty binary", true, f.isFile && f.length() > 1_000_000)
        }
    }
}
