package com.jumptool.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun isNewerVersion_handlesSemanticComparisons() {
        assertTrue(UpdateChecker.isNewerVersion("v1.0.2", "1.0.1"))
        assertTrue(UpdateChecker.isNewerVersion("v1.1.0", "1.0.9"))
        assertTrue(UpdateChecker.isNewerVersion("2.0.0", "1.9.9"))
        assertTrue(UpdateChecker.isNewerVersion("v1.0.1.1", "1.0.1"))
        assertTrue(UpdateChecker.isNewerVersion("v1.2.0-beta", "1.1.9"))

        assertFalse(UpdateChecker.isNewerVersion("v1.0.1", "1.0.1"))
        assertFalse(UpdateChecker.isNewerVersion("1.0.1", "v1.0.1"))
        assertFalse(UpdateChecker.isNewerVersion("v1.0.0", "1.0.1"))
        assertFalse(UpdateChecker.isNewerVersion("v0.9.9", "1.0.0"))
        assertFalse(UpdateChecker.isNewerVersion("", "1.0.1"))
    }
}
