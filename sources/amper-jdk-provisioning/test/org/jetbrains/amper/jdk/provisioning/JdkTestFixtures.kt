/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.jdk.provisioning

import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.test.Dirs
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createFile
import kotlin.io.path.div
import kotlin.io.path.writeText

internal fun createTestJdkProvider(tempDir: Path): JdkProvider = JdkProvider(
    userCacheRoot = AmperUserCacheRoot(Dirs.userCacheRoot),
    incrementalCache = IncrementalCache(
        stateRoot = tempDir / "jdk-provisioning-cache",
        codeVersion = "1",
    ),
)

internal fun createFakeJavaHome(javaHome: Path, releaseFileContent: String, executables: List<String>): Path {
    val binDir = (javaHome / "bin").createDirectories()
    executables.forEach { (binDir / it).createFile() }
    (javaHome / "release").writeText(releaseFileContent)
    return javaHome
}
