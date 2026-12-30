/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class VersionCalculationTest {
    @Test
    fun `majorAndMinorVersion for release`() {
        assertEquals("0.9", extractMajorAndMinorVersion("0.9.1"))
    }

    @Test
    fun `majorAndMinorVersion for dev version`() {
        assertEquals("0.9", extractMajorAndMinorVersion("0.9.1-dev-123"))
    }

    @Test
    fun `majorAndMinorVersion for two-part version`() {
        assertEquals("1.0", extractMajorAndMinorVersion("1.0"))
    }

    @Test
    fun `majorAndMinorVersion for snapshot`() {
        assertEquals("1.0", extractMajorAndMinorVersion("1.0-SNAPSHOT"))
    }

    @Test
    fun `a canary's version keeps its build number out of the user agent`() {
        assertEquals("100.0.0", extractVersionForUserAgent("100.0.0+5.abc1234"))
    }

    @Test
    fun `a version that would break download addresses is refused`() {
        listOf("100.0", "v100.0.0", "100.0.0-dev-5", "100.0.0+5", "100.0.0 ").forEach { version ->
            assertFailsWith<IllegalArgumentException>(version) { versionGivenFromOutside(version) }
        }
    }

    @Test
    fun `a release's and a canary's version are taken as given`() {
        listOf("100.0.0", "100.0.0+5.abc1234").forEach { version ->
            assertEquals(version, versionGivenFromOutside(version))
        }
    }

    @Test
    fun `a build given no version keeps its own`() {
        assertNull(versionGivenFromOutside(null))
    }
}
