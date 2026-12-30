package org.jetbrains.amper.test

import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.test.assertTrue

const val launcherStartedByReleasedScripts = "bin/launcher.sh"

val filesStartedByReleasedScripts: Set<String> =
    [launcherStartedByReleasedScripts, "bin/busybox64a.exe", "bin/busybox64u.exe"]

fun assertReleasedScriptsFindTheirFiles(unpackedArchive: Path) {
    filesStartedByReleasedScripts.forEach { file ->
        assertTrue((unpackedArchive / file).exists(), whatReleasedScriptsNeed("$file in the archive"))
    }
}

fun whatReleasedScriptsNeed(need: String): String =
    "Released scripts need $need. Renovate moves only their pins, so without it the builds of projects break, " +
            "and ./kotlin update can't repair them."
