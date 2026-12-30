package org.jetbrains.amper.desktop.packaging.macos

import kotlinx.coroutines.runBlocking
import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.processes.runProcess
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.readSymbolicLink
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

@EnabledOnOs(OS.MAC)
class DmgTest {

    @Test
    fun `holds the signed app and a link to the Applications folder, also when made over a mounted and a half-made one`(
        @TempDir directory: Path,
    ) {
        val app = createExampleApp(directory / "example")
        val output = (directory.toRealPath() / "output").createDirectories()
        val dmg = output / "${app.name}-1.2.0.dmg"
        createDmg(content = (directory / "old").createDirectories(), volumeName = app.name, dmg = dmg)
        (output / "${dmg.name}.unfinished/image.dmg").createParentDirectories().writeText("half-made")

        withMounted(dmg, mountPoint = directory / "old volume") {
            val built = runBlocking {
                buildDmg(app, MacosSettings(bundleId = "com.example.app"), Path(System.getProperty("java.home")), output)
            }
            assertEquals(dmg, built)
        }

        assertEquals([dmg], output.listDirectoryEntries())
        withMounted(dmg, mountPoint = directory / "volume") { volume ->
            val [bundles, others] = volume.listDirectoryEntries().partition { it.name.endsWith(".app") }
            assertEquals(Path("/Applications"), others.single().readSymbolicLink())
            run("/usr/bin/codesign", "--verify", "--deep", "--strict", bundles.single().pathString)
            run((bundles.single() / "Contents/MacOS").listDirectoryEntries().single().pathString)
        }
    }

    private fun createDmg(content: Path, volumeName: String, dmg: Path) {
        (content / "old.txt").writeText("old")
        run("/usr/bin/hdiutil", "create", "-srcfolder", content.pathString, "-volname", volumeName, dmg.pathString)
    }

    private fun withMounted(dmg: Path, mountPoint: Path, block: (Path) -> Unit) {
        run("/usr/bin/hdiutil", "attach", "-nobrowse", "-readonly", "-mountpoint", mountPoint.pathString, dmg.pathString)
        try {
            block(mountPoint)
        } finally {
            run("/usr/bin/hdiutil", "detach", "-force", mountPoint.pathString)
        }
    }

    private fun run(vararg command: String) = runBlocking {
        val result = runProcess(command = command.toList(), outputMode = ProcessOutputMode.captureMergedStreams())
        assertEquals(0, result.exitCode.value, "${command.first()} should succeed:\n${result.stdoutAndStderr}")
    }
}
