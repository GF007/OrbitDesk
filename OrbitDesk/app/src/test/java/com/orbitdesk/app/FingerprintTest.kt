package com.orbitdesk.app

import com.orbitdesk.app.ui.groupFingerprint
import org.junit.Assert.assertEquals
import org.junit.Test

class FingerprintTest {
    @Test fun certificateRowsKeepAllBytesInOrder() {
        val fingerprint = (0..31).joinToString(":") { it.toString(16).padStart(2, '0') }
        val lines = groupFingerprint(fingerprint).lines()
        assertEquals(4, lines.size)
        lines.forEach { assertEquals(8, it.split(':').size) }
        assertEquals(fingerprint, lines.joinToString(":"))
    }

    @Test fun unfamiliarFormatsAreDisplayedVerbatim() {
        listOf("", "nonstandard", "aa:bb:cc", "00:".repeat(31) + "zz",
            "55:".repeat(31) + "-1").forEach { assertEquals(it, groupFingerprint(it)) }
    }
}
