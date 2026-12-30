package org.jetbrains.amper.tasks.android

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.amper.android.devicetests.Adb
import org.jetbrains.amper.android.devicetests.AndroidDeviceTestsException
import org.jetbrains.amper.android.devicetests.InstallableApp
import org.jetbrains.amper.android.devicetests.TestRun
import org.jetbrains.amper.android.devicetests.writeJUnitReport
import org.jetbrains.amper.cli.context.AmperBuildOutputRoot
import org.jetbrains.amper.cli.logging.infoNoConsole
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.engine.BuildVariantAware
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.CompilationTaskName
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.TestTask
import org.jetbrains.amper.engine.requireSingleDependency
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.stdlib.io.path.clean
import org.jetbrains.amper.system.info.OsFamily
import org.jetbrains.amper.tasks.AndroidDeviceTestRunSettings
import org.jetbrains.amper.tasks.EmptyTaskResult
import org.jetbrains.amper.tasks.TaskResult
import org.jetbrains.amper.test.tagFiltersWouldMatchUntaggedTests
import org.jetbrains.amper.util.BuildVariant
import org.slf4j.LoggerFactory
import java.nio.file.Path
import kotlin.io.path.div

internal class AndroidDeviceTestTask(
    override val taskName: Name,
    private val testApp: AndroidApp,
    private val testedApp: AndroidApp?,
    private val runSettings: AndroidDeviceTestRunSettings,
    private val buildOutputRoot: AmperBuildOutputRoot,
    private val oneRunAtATime: Mutex,
) : TestTask<EmptyTaskResult>, BuildVariantAware {
    override val module: AmperModule
        get() = testApp.module
    override val variant: BuildVariant
        get() = testApp.variant
    override val platform: Platform
        get() = Platform.ANDROID
    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    private val logger = LoggerFactory.getLogger(javaClass)

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(dependenciesResult: List<TaskResult>): EmptyTaskResult {
        val reportsDir = buildOutputRoot.path / "reports" / module.userReadableName / platform.schemaValue
        reportsDir.clean()
        if (!runSettings.testFilters.tagFiltersWouldMatchUntaggedTests()) {
            logger.debug("Skipping the device tests of '${module.userReadableName}': they are untagged, and the tag filters exclude untagged tests")
            return EmptyTaskResult
        }

        logger.infoNoConsole("Testing module '${module.userReadableName}' on an Android device...")
        val testRun = try {
            runTests(dependenciesResult)
        } catch (e: AndroidDeviceTestsException) {
            failTask(e.message)
        }
        testRun.writeJUnitReport(reportsDir, module.userReadableName)
        testRun.failure?.let { failTask(it.message) }
        return EmptyTaskResult
    }

    context(executionContext: TaskGraphExecutionContext)
    private suspend fun runTests(dependenciesResult: List<TaskResult>): TestRun {
        val reporter = DeviceTestReporter(executionContext.eventSink)
        val apks = dependenciesResult.filterIsInstance<AndroidApkTask.Result>()
        return oneRunAtATime.withLock {
            Adb(dependenciesResult.adbExecutable()).chooseDevice(runSettings.deviceId).runTests(
                testApp = testApp.installableFrom(apks),
                testedApp = testedApp?.installableFrom(apks),
                selection = runSettings.testFilters.toDeviceTestSelection(),
                onEvent = reporter::report,
            )
        }
    }

    private fun failTask(reason: String): Nothing =
        userReadableError("Android device tests failed for module '${module.userReadableName}'. $reason")

    class Name(compilation: Compilation) : CompilationTaskName<EmptyTaskResult>(
        compilation = compilation,
        internalName = "test",
        operationMoniker = "testing",
    )
}

private fun AndroidApp.installableFrom(apks: List<AndroidApkTask.Result>) = InstallableApp(
    apk = apks.single { it.module == module }.apk,
    applicationId = identity.applicationId,
)

private fun List<TaskResult>.adbExecutable(): Path {
    val platformTools = requireSingleDependency<GetAndroidPlatformFileFromPackageTask.Result>().outputs.single()
    return platformTools / if (OsFamily.current.isWindows) "adb.exe" else "adb"
}
