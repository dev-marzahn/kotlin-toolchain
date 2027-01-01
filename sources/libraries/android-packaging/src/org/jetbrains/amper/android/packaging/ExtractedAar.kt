/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.android.packaging

import com.android.ide.common.symbols.getPackageNameFromManifest
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries

class ExtractedAar(val name: String, val archive: Path, val directory: Path) {
    val manifest: Path get() = directory / "AndroidManifest.xml"
    val resources: Path? get() = (directory / "res").takeIf { it.isDirectory() }
    val assets: Path? get() = (directory / "assets").takeIf { it.isDirectory() }
    val nativeLibraries: Path? get() = (directory / "jni").takeIf { it.isDirectory() }
    val symbols: Path? get() = (directory / "R.txt").takeIf { it.exists() }
    val keepRules: Path? get() = (directory / "proguard.txt").takeIf { it.exists() }
    val baselineProfile: Path? get() = (directory / "baseline-prof.txt").takeIf { it.exists() }

    val metadata: Path?
        get() = (directory / "META-INF/com/android/build/gradle/aar-metadata.properties").takeIf { it.exists() }

    val classesJars: List<Path>
        get() = listOf(directory / "classes.jar").filter { it.isRegularFile() } + bundledJars()

    val namespace: String by lazy {
        getPackageNameFromManifest(manifest.toFile())
    }

    private fun bundledJars(): List<Path> {
        val libs = directory / "libs"
        if (!libs.isDirectory()) return []
        return libs.listDirectoryEntries().filter { it.isRegularFile() && it.extension == "jar" }.sorted()
    }
}
