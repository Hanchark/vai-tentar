package app.vaitentar

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {
    @Test
    fun comparesSemanticVersions() {
        assertTrue(AppUpdater.isNewerVersion("v1.9.5", "1.9.4"))
        assertTrue(AppUpdater.isNewerVersion("v1.5.1", "1.5"))
        assertTrue(AppUpdater.isNewerVersion("v2.2.10", "2.2.9"))
        assertTrue(AppUpdater.isNewerVersion("2.0.0", "1.9.9"))
        assertFalse(AppUpdater.isNewerVersion("v1.9.5", "1.9.5"))
        assertFalse(AppUpdater.isNewerVersion("v1.5.0", "1.5"))
        assertFalse(AppUpdater.isNewerVersion("v1.4.4", "1.4.5"))
    }
}
