package org.jetbrains.amper.nativecompiler

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class SourceFragmentsTest {

    private val fragments = SourceFragments(
        sourcesByFragment = mapOf(
            "common" to listOf(File("Common.kt")),
            "shared" to listOf(File("Shared.kt")),
            "jvm" to listOf(File("Jvm.kt"), File("OtherJvm.kt")),
        ),
        refinedByFragment = mapOf("shared" to listOf("common"), "jvm" to listOf("shared")),
    )

    @Test
    fun `finds the sources of all fragments that refine a source directly or indirectly`() {
        assertEquals(
            setOf(File("Shared.kt"), File("Jvm.kt"), File("OtherJvm.kt")),
            fragments.sourcesRefining(listOf(File("Common.kt"))),
        )
        assertEquals(
            setOf(File("Jvm.kt"), File("OtherJvm.kt")),
            fragments.sourcesRefining(listOf(File("Shared.kt"))),
        )
    }

    @Test
    fun `finds nothing for sources of a leaf fragment or of no fragment`() {
        assertEquals(emptySet(), fragments.sourcesRefining(listOf(File("Jvm.kt"), File("Unknown.kt"))))
    }
}
