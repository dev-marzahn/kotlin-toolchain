package org.jetbrains.amper.test

import org.jetbrains.amper.system.info.Arch
import org.jetbrains.amper.system.info.OsFamily
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.condition.EnabledIf

private const val executablesVariable = "KOTLIN_TOOLCHAIN_TEST_EXECUTABLES"

const val EXECUTABLES_TAG = "executables"

val testedDistributionHasExecutables: Boolean = when (val choice = System.getenv(executablesVariable)) {
    null, "" -> OsFamily.current.isMac && Arch.current == Arch.Arm64
    "true" -> true
    "false" -> false
    else -> error("$executablesVariable must be true or false, but is '$choice'")
}

internal val publishTestedDistribution: String =
    if (testedDistributionHasExecutables) "uploadNativeDistributionLocal" else "uploadAmperDistributionLocal"

@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
@Tag(EXECUTABLES_TAG)
@EnabledIf("org.jetbrains.amper.test.TestedDistributionKt#getTestedDistributionHasExecutables")
annotation class NeedsExecutables
