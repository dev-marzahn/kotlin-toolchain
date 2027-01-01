package org.jetbrains.amper.test

import org.junit.platform.engine.ConfigurationParameters
import org.junit.platform.engine.support.hierarchical.ParallelExecutionConfiguration
import org.junit.platform.engine.support.hierarchical.ParallelExecutionConfigurationStrategy

private const val MOST_CLI_RUNS_THAT_ONE_TEST_NEEDS_AT_ONCE = 2
private const val FEWEST_PROCESSORS_WITHOUT_WARNINGS_FROM_ANDROID_TOOLS = 2
private const val CODE_CACHE_FOR_LARGE_BUILDS = "240m"

internal data class CoresOfTestRun(val cliRunsAtOnce: Int, val processorsPerJvm: Int) {

    val jvmOption: String =
        "-XX:ActiveProcessorCount=$processorsPerJvm -XX:TieredStopAtLevel=1 -XX:ReservedCodeCacheSize=$CODE_CACHE_FOR_LARGE_BUILDS"

    val jvmOptionMessage: String = "Picked up JAVA_TOOL_OPTIONS: $jvmOption"

    fun withoutJvmOptionMessage(output: String): String =
        output.lines().filterNot { jvmOptionMessage in it }.joinToString("\n")

    companion object {
        val current: CoresOfTestRun = shareCores(
            cores = System.getenv("BUILD_SLOT_CPUS")?.toInt() ?: Runtime.getRuntime().availableProcessors(),
            testsRunConcurrently = System.getProperty("junit.jupiter.execution.parallel.mode.default") == "concurrent",
        )

        fun shareCores(cores: Int, testsRunConcurrently: Boolean): CoresOfTestRun = CoresOfTestRun(
            cliRunsAtOnce = cores.coerceAtLeast(MOST_CLI_RUNS_THAT_ONE_TEST_NEEDS_AT_ONCE),
            processorsPerJvm = if (testsRunConcurrently) FEWEST_PROCESSORS_WITHOUT_WARNINGS_FROM_ANDROID_TOOLS else cores,
        )
    }
}

class TestsAtOnceByCores : ParallelExecutionConfigurationStrategy {
    override fun createConfiguration(configurationParameters: ConfigurationParameters): ParallelExecutionConfiguration =
        TestsAtOnce(CoresOfTestRun.current.cliRunsAtOnce)
}

private class TestsAtOnce(private val count: Int) : ParallelExecutionConfiguration {
    override fun getParallelism(): Int = count
    override fun getMinimumRunnable(): Int = count
    override fun getCorePoolSize(): Int = count
    override fun getMaxPoolSize(): Int = count + 256
    override fun getKeepAliveSeconds(): Int = 30
}
