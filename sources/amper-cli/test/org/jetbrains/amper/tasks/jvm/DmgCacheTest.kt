package org.jetbrains.amper.tasks.jvm

import kotlinx.coroutines.runBlocking
import org.jetbrains.amper.desktop.packaging.DesktopApp
import org.jetbrains.amper.desktop.packaging.DesktopPackagingException
import org.jetbrains.amper.desktop.packaging.macos.MacosSettings
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.appendText
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.createSymbolicLinkPointingTo
import kotlin.io.path.deleteExisting
import kotlin.io.path.div
import kotlin.io.path.moveTo
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DmgCacheTest {

    @TempDir
    lateinit var directory: Path

    private lateinit var app: DesktopApp
    private lateinit var settings: MacosSettings
    private lateinit var jdkHome: Path

    @BeforeEach
    fun createInputs() {
        app = DesktopApp(
            name = "Example",
            version = "1.0.0",
            mainJar = file("main.jar"),
            dependencyJars = [file("first.jar"), file("second.jar")],
            mainClass = "example.Main",
            jvmArgs = ["-Dfirst=1", "-Dsecond=2"],
            appResources = (directory / "resources").createDirectories(),
        )
        settings = MacosSettings(bundleId = "com.example.app", icon = file("icon.icns"))
        jdkHome = file("jdk/release").parent
        val _ = file("resources/common/notice.txt")
        val _ = isMade()
    }

    @Test
    fun `is not made again without a change`() {
        assertFalse(isMade())
    }

    @Test
    fun `is made again after a change to a file that it holds or is made with`() {
        val files: List<Path> = listOf(
            app.mainJar, app.dependencyJars.last(), settings.icon!!,
            directory / "resources/common/notice.txt", jdkHome / "release",
        )
        files.forEach { file ->
            file.appendText("changed")

            assertTrue(isMade(), "after a change to $file")
        }
    }

    @Test
    @RequiresLinkCreation
    fun `is made again after a change behind a linked folder among the app resources`() {
        val linkedFile = file("elsewhere/linked.txt")
        val _ = (directory / "resources/common/linked").createSymbolicLinkPointingTo(linkedFile.parent)
        assertTrue(isMade())

        linkedFile.appendText("changed")

        assertTrue(isMade())
    }

    @Test
    @RequiresLinkCreation
    fun `is made again after a link among the app resources is renamed`() {
        val link = (directory / "resources/common/old.txt").createSymbolicLinkPointingTo(file("elsewhere/linked.txt"))
        val _ = isMade()

        val _ = link.moveTo(link.resolveSibling("new.txt"))

        assertTrue(isMade())
    }

    @Test
    @RequiresLinkCreation
    fun `is made again after a link to another app resource is added`() {
        val _ = (directory / "resources/common/link.txt")
            .createSymbolicLinkPointingTo(directory / "resources/common/notice.txt")

        assertTrue(isMade())
    }

    @Test
    fun `is made again after an empty folder is added to the app resources or removed`() {
        val folder = (directory / "resources/common/empty").createDirectories()
        assertTrue(isMade(), "after adding $folder")

        folder.deleteExisting()
        assertTrue(isMade(), "after removing $folder")
    }

    @Test
    @RequiresLinkCreation
    fun `is not made again after an editor locks an app resource with a link to nowhere`() {
        val _ = (directory / "resources/common/.#notice.txt").createSymbolicLinkPointingTo(Path("someone@host.123"))

        assertFalse(isMade())
    }

    @Test
    @RequiresLinkCreation
    fun `is refused when an app resource is a link to a missing file`() {
        val link = (directory / "resources/common/settings.txt").createSymbolicLinkPointingTo(Path("missing.txt"))

        val exception = assertFailsWith<DesktopPackagingException> { isMade() }

        assertContains(exception.message, "'$link'")
    }

    @Test
    @RequiresLinkCreation
    fun `is made again after a change to a JDK that is found through a link`() {
        val release = jdkHome / "release"
        jdkHome = (directory / "current-jdk").createSymbolicLinkPointingTo(jdkHome)
        val _ = isMade()

        release.appendText("changed")

        assertTrue(isMade())
    }

    @Test
    fun `is made again after a change to a setting`() {
        val unchangedApp = app
        val changedApps: List<DesktopApp> = listOf(
            app.copy(name = "Other"),
            app.copy(version = "1.0.1"),
            app.copy(mainClass = "example.Other"),
            app.copy(jvmArgs = ["-Dfirst=1, -Dsecond=2"]),
            app.copy(jdkModules = ["java.sql"]),
            app.copy(dependencyJars = app.dependencyJars.reversed()),
        )
        changedApps.forEach { changedApp ->
            app = unchangedApp
            val _ = isMade()
            app = changedApp

            assertTrue(isMade(), "for $changedApp")
        }
        settings = settings.copy(bundleId = "com.example.other")
        assertTrue(isMade(), "for $settings")
    }

    private fun isMade(): Boolean = runBlocking {
        var made = false
        val _ = IncrementalCache(directory / "incremental-cache", codeVersion = "1")
            .executeForDmg(key = "dmg", app, settings, jdkHome) {
                made = true
                file("Example.dmg")
            }
        made
    }

    private fun file(path: String): Path = (directory / path).createParentDirectories().apply { writeText(path) }
}

@DisabledOnOs(OS.WINDOWS, disabledReason = "Creating symlinks requires privileges on Windows")
private annotation class RequiresLinkCreation
