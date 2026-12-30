package org.jetbrains.amper.cli

import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.div
import kotlin.io.path.pathString

internal fun cliCommand(home: Path, sharedCache: Path, vararg args: String): List<String> = [
    (Path(System.getProperty("java.home")) / "bin/java").pathString,
    "-Duser.home=${home.pathString}",
    "-Dtinylog.configuration=tinylog.properties",
    "org.jetbrains.amper.cli.MainKt",
    "--shared-cache-dir=${sharedCache.pathString}",
] + args
