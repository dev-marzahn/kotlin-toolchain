package org.jetbrains.amper.test

import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable

private const val executablesVariable = "KOTLIN_TOOLCHAIN_TEST_EXECUTABLES"

const val EXECUTABLES_TAG = "executables"

val testedDistributionHasExecutables: Boolean = System.getenv(executablesVariable) == "true"

internal val publishTestedDistribution: String =
    if (testedDistributionHasExecutables) "uploadNativeDistributionLocal" else "uploadAmperDistributionLocal"

@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
@Tag(EXECUTABLES_TAG)
@EnabledIfEnvironmentVariable(named = executablesVariable, matches = "true")
annotation class NeedsExecutables
