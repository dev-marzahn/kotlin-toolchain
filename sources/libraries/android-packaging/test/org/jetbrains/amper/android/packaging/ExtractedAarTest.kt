/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.android.packaging

import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

class ExtractedAarTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `root classes jar is included`() {
        assertClassesJars(entries = ["classes.jar"], expected = ["classes.jar"])
    }

    @Test
    fun `all direct libs jars are included in deterministic order`() {
        assertClassesJars(
            entries = ["libs/z.jar", "libs/a.jar", "libs/m.jar"],
            expected = ["libs/a.jar", "libs/m.jar", "libs/z.jar"],
        )
    }

    @Test
    fun `root classes jar precedes libs jars`() {
        assertClassesJars(
            entries = ["classes.jar", "libs/b.jar", "libs/a.jar"],
            expected = ["classes.jar", "libs/a.jar", "libs/b.jar"],
        )
    }

    @Test
    fun `non jar and nested libs entries are ignored`() {
        assertClassesJars(entries = ["libs/a.jar", "libs/readme.txt", "libs/nested/b.jar"], expected = ["libs/a.jar"])
    }

    @Test
    fun `missing class jars produce an empty classpath`() {
        assertClassesJars(entries = [], expected = [])
    }

    private fun assertClassesJars(entries: List<String>, expected: List<String>) {
        entries.forEach { (directory / it).createParentDirectories().writeText("") }
        val aar = ExtractedAar(name = "lib", archive = directory / "lib.aar", directory = directory)
        assertEquals(expected.map { directory / it }, aar.classesJars)
    }
}
