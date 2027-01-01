package org.jetbrains.amper.plugins.published

import org.jetbrains.amper.plugins.schema.model.Defaults
import org.jetbrains.amper.plugins.schema.model.PluginData
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.outputStream
import kotlin.io.path.readBytes
import kotlin.io.path.relativeTo
import kotlin.io.path.walk
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

class PublishedPluginTest {

    @TempDir
    lateinit var tempDir: Path

    private val contentRoot by lazy { (tempDir / "content").createDirectories() }

    @Test
    fun `a plugin is read as it was written`() {
        val plugin = plugin(moduleTemplate = "settings:\n  kotlin:\n    allWarningsAsErrors: true\n")
        plugin.writeForJar(contentRoot, toolchainVersion = "1.0.0")

        assertEquals(PublishedPluginResult.Read(plugin), readPublishedPlugin(jarOfContent(), "1.0.0"))
    }

    @Test
    fun `a plugin without a module template is read as it was written`() {
        val plugin = plugin(moduleTemplate = null)
        plugin.writeForJar(contentRoot, toolchainVersion = "1.0.0")

        assertEquals(PublishedPluginResult.Read(plugin), readPublishedPlugin(jarOfContent(), "1.0.0"))
    }

    @Test
    fun `the version of a plugin from another toolchain is known even if its format is not`() {
        val pluginDir = (contentRoot / "META-INF/amper/plugin").createDirectories()
        (pluginDir / "plugin.json").writeText("""{ "toolchainVersion": "2.0.0", "plugin": { "unknown": [] }, "unknown": 1 }""")

        assertEquals(
            PublishedPluginResult.BuiltWithOtherToolchain("2.0.0"),
            readPublishedPlugin(jarOfContent(), "1.0.0"),
        )
    }

    @Test
    fun `a JAR with a description that is no JSON is no plugin`() {
        val pluginDir = (contentRoot / "META-INF/amper/plugin").createDirectories()
        (pluginDir / "plugin.json").writeText("id: code-check")

        assertEquals(PublishedPluginResult.NotAPlugin, readPublishedPlugin(jarOfContent(), "1.0.0"))
    }

    @Test
    fun `the JAR of a library is no plugin`() {
        (contentRoot / "library.txt").writeText("content")

        assertEquals(PublishedPluginResult.NotAPlugin, readPublishedPlugin(jarOfContent(), "1.0.0"))
    }

    @Test
    fun `a file that is no JAR is no plugin`() {
        val file = tempDir / "file.jar"
        file.writeText("<html>Not found</html>")

        assertEquals(PublishedPluginResult.NotAPlugin, readPublishedPlugin(file, "1.0.0"))
    }

    private fun plugin(moduleTemplate: String?): PublishedPlugin {
        val settingsClass = PluginData.SchemaName("com.example", ["CheckSettings"])
        val filesProperty = PluginData.ClassData.Property(
            name = "files",
            type = PluginData.Type.ListType(PluginData.Type.StringType()),
            default = Defaults.ListDefault([Defaults.StringDefault("src")]),
        )
        return PublishedPlugin(
            info = PublishedPluginInfo(
                id = PluginData.Id("code-check"),
                description = "Checks the code",
                settingsClass = settingsClass,
                declarations = PluginData.Declarations(
                    classes = [PluginData.ClassData(settingsClass, [filesProperty])],
                    tasks = [
                        PluginData.TaskInfo(
                            syntheticType = PluginData.ClassData(PluginData.SchemaName("com.example", ["check"])),
                            jvmFunctionClassName = "com.example.CheckKt",
                            jvmFunctionName = "check",
                        ),
                    ],
                ),
            ),
            pluginYaml = "tasks:\n  check:\n    action: !com.example.check {}\n",
            moduleTemplate = moduleTemplate,
        )
    }

    private fun jarOfContent(): Path {
        val jar = tempDir / "plugin.jar"
        ZipOutputStream(jar.outputStream()).use { zip ->
            contentRoot.walk().forEach { file ->
                zip.putNextEntry(ZipEntry(file.relativeTo(contentRoot).invariantSeparatorsPathString))
                zip.write(file.readBytes())
            }
        }
        return jar
    }
}
