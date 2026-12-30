package org.jetbrains.amper.cli.test.utils

import org.jetbrains.amper.test.JavaHomeMode
import kotlin.io.path.Path

internal val noJvmToFallBackTo: JavaHomeMode = JavaHomeMode.Custom(Path("/no-jvm"))
