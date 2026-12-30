package org.jetbrains.amper.android.packaging

import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.zip.ZipFile
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class StaticContentTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `a variant's file wins over the app's file of the same name`() {
        write("assets@smoke/demo.txt", "smoke")
        write("assets@smoke/config/server.txt", "smoke")
        write("assets/config/server.txt", "app")
        write("assets/about.txt", "app")
        write("jniLibs@smoke/arm64-v8a/libengine.so", "smoke")
        write("jniLibs/arm64-v8a/libengine.so", "app")
        write("jniLibs/x86_64/libengine.so", "app")

        assertEquals(
            mapOf(
                "assets/about.txt" to "app",
                "assets/config/server.txt" to "smoke",
                "assets/demo.txt" to "smoke",
                "lib/arm64-v8a/libengine.so" to "smoke",
                "lib/x86_64/libengine.so" to "app",
            ),
            packageContent(),
        )
    }

    @Test
    fun `a native library that differs between a variant and a dependency is refused`() {
        write("jniLibs@smoke/arm64-v8a/libengine.so", "smoke")
        write("dependency/arm64-v8a/libengine.so", "dependency")

        val error = assertThrows<AndroidPackagingException> { packageContent() }

        assertContains(error.message.orEmpty(), "lib/arm64-v8a/libengine.so")
    }

    private fun packageContent(): Map<String, String> {
        val output = directory / "content.zip"
        packageStaticContent(
            StaticContentRequest(
                assetDirectoriesByDecreasingPriority = [directory / "assets@smoke", directory / "assets"],
                appNativeLibraryDirectoriesByDecreasingPriority = [directory / "jniLibs@smoke", directory / "jniLibs"],
                dependencyNativeLibraryDirectories = [directory / "dependency"],
                jars = [],
                abiFilters = emptySet(),
                storeNativeLibrariesUncompressed = true,
            ),
            output,
        )
        return ZipFile(output.toFile()).use { zip ->
            zip.entries().asSequence().associate { it.name to zip.getInputStream(it).reader().readText() }
        }
    }

    private fun write(path: String, content: String) {
        (directory / path).createParentDirectories().writeText(content)
    }
}
