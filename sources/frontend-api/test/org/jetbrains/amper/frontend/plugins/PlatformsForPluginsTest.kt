package org.jetbrains.amper.frontend.plugins

import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.plugins.generated.ShadowPlatform
import kotlin.test.Test
import kotlin.test.assertEquals

class PlatformsForPluginsTest {
    @Test
    fun `plugins can name every platform that a module can have`() {
        assertEquals(Platform.leafPlatforms, ShadowPlatform.entries.map { it.inModel }.toSet())
    }
}
