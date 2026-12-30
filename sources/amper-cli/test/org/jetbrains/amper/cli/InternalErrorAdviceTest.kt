package org.jetbrains.amper.cli

import kotlin.io.path.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse

class InternalErrorAdviceTest {

    private val logsDir = Path("project/build/logs/run")

    @Test
    fun `a crash points to the contribution guide of the fork and to no JetBrains tracker`() {
        for (advice in [internalErrorAdvice(logsDir), internalErrorAdvice(logsDir = null)]) {
            assertContains(advice, "https://github.com/dev-marzahn/kotlin-toolchain/blob/no-gradle/CONTRIBUTING.md")
            assertFalse("youtrack.jetbrains.com" in advice, advice)
        }
    }

    @Test
    fun `a crash names the folder with the logs`() {
        assertContains(internalErrorAdvice(logsDir), logsDir.toString())
    }
}
