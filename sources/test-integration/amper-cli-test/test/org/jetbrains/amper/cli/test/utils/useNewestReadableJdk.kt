package org.jetbrains.amper.cli.test.utils

import org.jetbrains.amper.test.testedDistributionHasExecutables
import java.nio.file.Path

private val newestJdkReadableByTheKotlinCompiler: Int = if (testedDistributionHasExecutables) 27 else 26

internal fun Path.useNewestReadableJdk() {
    replaceText("{{NEWEST_READABLE_JDK_VERSION}}", newestJdkReadableByTheKotlinCompiler.toString())
}
