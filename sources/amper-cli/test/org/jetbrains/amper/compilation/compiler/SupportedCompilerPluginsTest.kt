package org.jetbrains.amper.compilation.compiler

import org.jetbrains.amper.compilation.SCompilerPluginConfig
import org.jetbrains.amper.compilation.SCompilerPluginConfig.MavenCoordinates
import org.jetbrains.amper.test.Dirs
import kotlin.io.path.div
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SupportedCompilerPluginsTest {

    private val supported = SupportedCompilerPlugins(
        kotlinPluginIds = ["org.jetbrains.kotlin.allopen"],
        thirdPartyPlugins = [MavenCoordinates("com.example", "example-plugin", "1.0.0")],
    )

    @Test
    fun `Kotlin plugins are supported in the version of the compiler`() {
        assertTrue(supported.containsAll([plugin("org.jetbrains.kotlin.allopen", "org.jetbrains.kotlin", "allopen", "2.5.0")]))
    }

    @Test
    fun `third-party plugins are supported in the bundled version only`() {
        assertTrue(supported.containsAll([plugin("example", "com.example", "example-plugin", "1.0.0")]))
        assertFalse(supported.containsAll([plugin("example", "com.example", "example-plugin", "1.0.1")]))
    }

    @Test
    fun `one unknown plugin makes the set unsupported`() {
        assertFalse(
            supported.containsAll([
                plugin("example", "com.example", "example-plugin", "1.0.0"),
                plugin("other", "com.example", "other-plugin", "1.0.0"),
            ])
        )
    }

    @Test
    fun `bundled third-party plugins have the versions of the catalog`() {
        val catalog = (Dirs.amperCheckoutRoot / "libs.versions.toml").readText()
        for ([groupId, artifactId, version] in bundledThirdPartyPlugins) {
            assertContains(catalog, "\n${catalog.versionRefOf("$groupId:$artifactId")} = \"$version\"")
        }
    }

    private fun String.versionRefOf(module: String): String {
        val libraryRegex = Regex("""module = "${Regex.escape(module)}", version\.ref = "([^"]+)"""")
        val library = assertNotNull(libraryRegex.find(this), "The catalog has no version.ref for $module")
        return library.groupValues[1]
    }

    private fun plugin(id: String, groupId: String, artifactId: String, version: String) =
        SCompilerPluginConfig(id, options = [], coordinates = MavenCoordinates(groupId, artifactId, version))
}
