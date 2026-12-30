package org.jetbrains.amper.android.sdk.provisioning

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.events.sink.NoopEventSink
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.problems.reporting.BuildProblem
import org.jetbrains.amper.problems.reporting.NoopProblemReporter
import org.jetbrains.amper.problems.reporting.ProblemReporter
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class AndroidSdkProviderLockTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `a provider waits while another one in the same process works on the same package`() = runTestWithMdc {
        val packageDir = (tempDir / "sdk" / "platform-tools").createDirectories()
        lateinit var waiting: Deferred<AndroidSdkResult>
        val interruptWhileLocked = object : ProblemReporter {
            override fun reportMessage(message: BuildProblem) {
                waiting = async(start = CoroutineStart.UNDISPATCHED) { provisionWithNewProvider(NoopProblemReporter) }
                (packageDir / "package.xml").writeText(PLATFORM_TOOLS_MANIFEST)
                throw InterruptedWhileLocked()
            }
        }

        assertFailsWith<InterruptedWhileLocked> { provisionWithNewProvider(interruptWhileLocked) }

        assertIs<AndroidSdkResult.Success>(waiting.await())
    }

    private suspend fun provisionWithNewProvider(problemReporter: ProblemReporter): AndroidSdkResult {
        val provider = AndroidSdkProvider(
            userCacheRoot = AmperUserCacheRoot(tempDir / "cache"),
            incrementalCache = IncrementalCache(tempDir / "incremental.state", codeVersion = "1"),
            sdkRoot = tempDir / "sdk",
        )
        return context(problemReporter, NoopEventSink) { provider.provision(AndroidSdkPackageRequest.PlatformTools) }
    }

    private class InterruptedWhileLocked : RuntimeException()
}

private val PLATFORM_TOOLS_MANIFEST = """
    <ns2:repository
        xmlns:ns2="http://schemas.android.com/repository/android/common/02"
        xmlns:ns5="http://schemas.android.com/repository/android/generic/02">
        <license id="android-sdk-license" type="text">License</license>
        <localPackage path="platform-tools" obsolete="false">
            <type-details xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xsi:type="ns5:genericDetailsType" />
            <revision><major>37</major><minor>0</minor><micro>1</micro></revision>
            <display-name>Android SDK Platform-Tools</display-name>
            <uses-license ref="android-sdk-license" />
        </localPackage>
    </ns2:repository>
""".trimIndent()
