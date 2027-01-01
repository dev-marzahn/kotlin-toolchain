package org.jetbrains.amper.tasks.custom

import org.jetbrains.amper.cli.UserReadableError
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppVersionTest {
    @TempDir
    lateinit var tempDir: Path

    private val file: Path
        get() = tempDir / "version.properties"

    @Test
    fun `each value of the version file is optional`() {
        assertEquals(
            AppVersion(versionName = "1.2.3-canary.4", versionCode = 2100000000, desktopVersion = "1.2.3"),
            read("versionName=1.2.3-canary.4\nversionCode=2100000000\ndesktopVersion=1.2.3"),
        )
        assertEquals(AppVersion(versionCode = 1), read("versionCode=1"))
        assertEquals(AppVersion(), read(""))
    }

    @Test
    fun `a wrong version file is refused with its path and the key`() {
        val refused = mapOf(
            "versioncode=1" to "'versioncode'",
            "versionName=" to "'versionName'",
            "versionCode=\\u0020" to "'versionCode'",
            "desktopVersion" to "'desktopVersion'",
            "versionCode=0" to "'versionCode'",
            "versionCode=2100000001" to "'versionCode'",
            "versionCode=99999999999" to "'versionCode'",
            "versionCode=1.0" to "'versionCode'",
            "desktopVersion=0.1.0" to "'desktopVersion'",
            "desktopVersion=1.2.3-canary" to "'desktopVersion'",
            "versionName=\\u12" to "not a valid properties file",
        )
        for ([content, named] in refused) {
            val message = assertFailsWith<UserReadableError>("For $content") { read(content) }.message
            assertContains(message, "'$file'")
            assertContains(message, named)
        }
    }

    @Test
    fun `a version file that the task didn't write is an error`() {
        assertContains(assertFailsWith<UserReadableError> { readAppVersion(file) }.message, "'$file' doesn't exist")
    }

    @Test
    fun `a version file that the task updates in place is kept for it to read`() {
        for (input in [file, tempDir, tempDir / "." / "version.properties"]) {
            file.writeText("versionCode=1")

            deleteAppVersionOfEarlierRun(file, taskInputs = [input], buildOutputRoot = tempDir / "build")

            assertTrue(file.exists(), "With the input $input")
        }
    }

    @Test
    fun `a version file in the build directory is deleted also if the task reads the whole project`() {
        val generated = (tempDir / "build" / "version.properties").createParentDirectories()
        generated.writeText("versionCode=1")

        deleteAppVersionOfEarlierRun(generated, taskInputs = [tempDir], buildOutputRoot = tempDir / "build")

        assertFalse(generated.exists())
    }

    private fun read(content: String): AppVersion = readAppVersion(file.apply { writeText(content) })
}
