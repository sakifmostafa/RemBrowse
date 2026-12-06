package com.rembrowser.rembrowse.engine

import org.junit.Assert.assertEquals
import org.junit.Test
import org.mozilla.geckoview.StorageController.ClearFlags

/** What "Clear cookies and site data" asks GeckoView to clear ([GeckoBrowserEngine.SITE_DATA_CLEAR_FLAGS]). */
class SiteDataClearFlagsTest {

    private val flags = GeckoBrowserEngine.SITE_DATA_CLEAR_FLAGS

    private fun has(flag: Long) = flags and flag == flag

    @Test
    fun cookiesStorageLoginsAndCachesAreCleared() {
        listOf(
            "COOKIES" to ClearFlags.COOKIES,
            "DOM_STORAGES" to ClearFlags.DOM_STORAGES,
            "AUTH_SESSIONS" to ClearFlags.AUTH_SESSIONS,
            "NETWORK_CACHE" to ClearFlags.NETWORK_CACHE,
            "IMAGE_CACHE" to ClearFlags.IMAGE_CACHE,
            // SITE_DATA's own bit (media licences), apart from the ones it shares with the others
            "SITE_DATA's own part" to (1L shl 8)
        ).forEach { (name, flag) -> assertEquals("$name is cleared", true, has(flag)) }
    }

    @Test
    fun sitePermissionDecisionsAreKept() {
        assertEquals(0L, flags and ClearFlags.PERMISSIONS)
        assertEquals(0L, flags and ClearFlags.SITE_SETTINGS)
    }

    @Test
    fun historyIsNeverPartOfIt() {
        // ALL would clear history, downloads and everything else Gecko keeps
        assertEquals(0L, flags and ClearFlags.ALL)
        assertEquals(0L, flags and HISTORY)
    }

    private companion object {
        /** StorageController's HISTORY flag (1 << 3), which GeckoView 161 no longer names in Java. */
        const val HISTORY = 1L shl 3
    }
}
