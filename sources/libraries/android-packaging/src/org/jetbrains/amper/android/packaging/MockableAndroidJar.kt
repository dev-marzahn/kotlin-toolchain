package org.jetbrains.amper.android.packaging

import com.android.builder.testing.MockableJarGenerator
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.deleteIfExists

fun writeMockableAndroidJar(androidJar: Path, output: Path) {
    output.createParentDirectories()
    output.deleteIfExists()
    MockableJarGenerator(false).createMockableJar(androidJar.toFile(), output.toFile())
}
