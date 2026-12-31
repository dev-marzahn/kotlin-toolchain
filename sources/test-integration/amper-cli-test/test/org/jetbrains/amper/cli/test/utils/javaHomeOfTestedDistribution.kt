package org.jetbrains.amper.cli.test.utils

import org.jetbrains.amper.test.JavaHomeMode
import org.jetbrains.amper.test.testedDistributionHasExecutables
import kotlin.io.path.Path

internal val javaHomeOfTestedDistribution: JavaHomeMode =
    if (testedDistributionHasExecutables) JavaHomeMode.Custom(Path("/no-jvm")) else JavaHomeMode.ForceUnset
