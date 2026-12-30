package org.jetbrains.amper.desktop.packaging.macos

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.jetbrains.amper.desktop.packaging.DesktopPackagingException
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.div
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val BUSY = "echo 'hdiutil: create failed - Resource busy'; exit 1"

@EnabledOnOs(OS.MAC, OS.LINUX)
class HdiutilTest {

    private lateinit var directory: Path
    private val image get() = directory / "image.dmg"
    private val calls get() = directory / "calls"
    private val attachedImages get() = directory / "attached-images"

    @BeforeEach
    fun resolveDirectory(@TempDir temp: Path) {
        directory = temp.toRealPath()
        attachedImages.writeText("")
    }

    @Test
    fun `tries again while the disk image is busy`() {
        createImage("""[ "$(grep -c '^create' '$calls')" -ge 3 ] || { $BUSY; }""")

        assertEquals(3, numberOfCreations())
    }

    @Test
    fun `fails with the message of hdiutil when the disk image stays busy`() {
        val exception = assertFailsWith<DesktopPackagingException> { createImage(BUSY) }

        assertContains(exception.message, "hdiutil: create failed - Resource busy")
        assertTrue(numberOfCreations() > 1, "should try more than once")
    }

    @Test
    fun `fails with the message of hdiutil at once for any other error`() {
        val exception = assertFailsWith<DesktopPackagingException> {
            createImage("echo 'hdiutil: create failed - No space left on device'; exit 1")
        }

        assertContains(exception.message, "hdiutil: create failed - No space left on device")
        assertEquals(1, numberOfCreations())
    }

    @Test
    fun `ejects the disk image that a failed creation left attached, and no other`() {
        val listing = attachedImagesListing()

        val _ = assertFailsWith<DesktopPackagingException> {
            createImage("cp '$listing' '$attachedImages'; echo 'hdiutil: create failed'; exit 1")
        }

        assertEquals(["detach /dev/disk9 -force"], calls.readLines().filter { it.startsWith("detach") })
    }

    @Test
    fun `ejects the disk image that an earlier build left attached before it makes a new one`() {
        val _ = attachedImagesListing().copyTo(attachedImages, overwrite = true)

        createImage("true")

        val changes = calls.readLines().filterNot { it == "info" }
        assertEquals(["detach /dev/disk9 -force", "create"], changes.map { it.substringBefore(" -srcfolder") })
    }

    @Test
    fun `fails with the message of the creation when hdiutil can't start again to eject the disk image`() {
        val exception = assertFailsWith<DesktopPackagingException> {
            createImage("rm '${directory / "hdiutil"}'; echo 'hdiutil: create failed - No space left on device'; exit 1")
        }

        assertContains(exception.message, "hdiutil: create failed - No space left on device")
    }

    @Test
    fun `ejects the disk image that a cancelled creation left attached`() = runBlocking {
        val listing = attachedImagesListing()
        val hdiutil = standIn("cp '$listing' '$attachedImages.tmp'; mv '$attachedImages.tmp' '$attachedImages'; sleep 600")

        val creation = launch { hdiutil.createImage(image, volumeName = "Example", content = directory) }
        withTimeout(30.seconds) { while (attachedImages.readText().isEmpty()) delay(10.milliseconds) }
        creation.cancelAndJoin()

        assertEquals(["detach /dev/disk9 -force"], calls.readLines().filter { it.startsWith("detach") })
    }

    private fun createImage(creation: String) = runBlocking {
        standIn(creation).createImage(image, volumeName = "Example", content = directory)
    }

    private fun numberOfCreations(): Int = calls.readLines().count { it.startsWith("create") }

    private fun attachedImagesListing(): Path {
        val listing = directory / "listing"
        listing.writeText(
            """
            |framework       : 710.60.3
            |================================================
            |image-path      : $directory/other image.dmg
            |/dev/disk8	Apple_partition_scheme
            |/dev/disk8s2	Apple_HFS	/Volumes/Example
            |================================================
            |image-path      : $image
            |image-type      : read/write
            |/dev/disk9	GUID_partition_scheme
            |/dev/disk9s1	Apple_HFS	/Volumes/Example 1
            |""".trimMargin()
        )
        return listing
    }

    private fun standIn(creation: String): Hdiutil {
        val executable = directory / "hdiutil"
        executable.writeText(
            """
            |#!/bin/sh
            |echo "$@" >> '$calls'
            |case $1 in
            |  create) $creation ;;
            |  info) cat '$attachedImages' ;;
            |esac
            |""".trimMargin()
        )
        executable.toFile().setExecutable(true)
        return Hdiutil(executable, pauseWhenBusy = Duration.ZERO)
    }
}
