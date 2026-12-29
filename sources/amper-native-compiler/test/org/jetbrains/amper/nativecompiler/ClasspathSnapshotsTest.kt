package org.jetbrains.amper.nativecompiler

import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectory
import kotlin.io.path.createSymbolicLinkPointingTo
import kotlin.io.path.deleteExisting
import kotlin.io.path.div
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ClasspathSnapshotsTest {

    @TempDir
    lateinit var tempDir: Path

    private val snapshotsDirectory: Path
        get() = tempDir / "snapshots"

    @Test
    @DisabledOnOs(OS.WINDOWS, disabledReason = "Creating symlinks requires privileges on Windows")
    fun `a snapshot that appears after the check for its existence is kept`() {
        val classpathEntry = (tempDir / "classes").createDirectory()
        val snapshots = ClasspathSnapshots(snapshotsDirectory)
        val snapshot = snapshots.of([classpathEntry]).single()
        replaceWithListedButMissingFile(snapshot)

        assertEquals(snapshot, snapshots.of([classpathEntry]).single())
        assertTrue(snapshot.isRegularFile())
    }

    @Test
    fun `the snapshot of an earlier state is deleted`() {
        val changedEntry = (tempDir / "changed").createDirectory()
        val unchangedEntry = (tempDir / "unchanged").createDirectory()
        val snapshots = ClasspathSnapshots(snapshotsDirectory)
        snapshots.of([changedEntry, unchangedEntry])
        (changedEntry / "added.txt").writeText("content")

        val currentSnapshots = snapshots.of([changedEntry, unchangedEntry])

        assertEquals(currentSnapshots.toSet(), snapshotsDirectory.listDirectoryEntries().toSet())
    }

    private fun replaceWithListedButMissingFile(snapshot: Path) {
        snapshot.deleteExisting()
        snapshot.createSymbolicLinkPointingTo(tempDir / "missing")
    }
}
