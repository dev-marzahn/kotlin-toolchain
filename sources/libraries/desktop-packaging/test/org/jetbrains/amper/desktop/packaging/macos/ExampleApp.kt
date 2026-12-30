package org.jetbrains.amper.desktop.packaging.macos

import org.jetbrains.amper.desktop.packaging.DesktopApp
import org.jetbrains.amper.system.info.SystemInfo
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.tools.ToolProvider
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.outputStream
import kotlin.io.path.pathString
import kotlin.io.path.readBytes
import kotlin.io.path.writeText
import kotlin.test.assertEquals

internal const val SKIKO_LIBRARY_OF_OTHER_PLATFORM = "libskiko-linux-x64.so"
internal val skikoLibraryOfThisMac = "libskiko-${SystemInfo.CurrentHost.familyArch}.dylib"

private val mainClassSource = """
    package example;

    import java.nio.file.*;

    public class Main {
        public static void main(String[] args) throws Exception {
            System.getProperties().forEach((key, value) -> System.out.println("property " + key + "=" + value));
            ModuleLayer.boot().modules().forEach(module -> System.out.println("module " + module.getName()));
            for (String name : new String[] {"data.txt", "ui.txt"}) {
                System.out.println("classpath " + name + "=" + (Main.class.getResource("/" + name) != null));
            }
            Path resources = Path.of(System.getProperty("compose.application.resources.dir"));
            try (var files = Files.walk(resources)) {
                files.filter(Files::isRegularFile).forEach(file -> System.out.println("resource " + resources.relativize(file)));
            }
        }
    }
""".trimIndent()

internal fun createExampleApp(
    directory: Path,
    jvmArgs: List<String> = [],
    jdkModules: List<String> = [],
    appResources: Path? = null,
): DesktopApp {
    val nativeLibrary = (Path.of(System.getProperty("java.home")) / "lib/libnet.dylib").readBytes()
    return DesktopApp(
        name = "Gr\u00F6\u00DFe & Co",
        version = "1.2.0",
        mainJar = writeJar(directory / "example.jar", mapOf("example/Main.class" to compileMainClass(directory))),
        dependencyJars = [
            writeJar(directory / "data/utils.jar", mapOf("data.txt" to byteArrayOf())),
            writeJar(directory / "ui/utils.jar", mapOf("ui.txt" to byteArrayOf())),
            writeJar(
                directory / "skiko-awt-runtime-all-0.1.jar",
                mapOf(skikoLibraryOfThisMac to nativeLibrary, SKIKO_LIBRARY_OF_OTHER_PLATFORM to byteArrayOf()),
            ),
        ],
        mainClass = "example.Main",
        jvmArgs = jvmArgs,
        jdkModules = jdkModules,
        appResources = appResources,
    )
}

private fun compileMainClass(directory: Path): ByteArray {
    val source = (directory / "Main.java").createParentDirectories()
    source.writeText(mainClassSource)
    val classes = (directory / "classes").createDirectories()
    val exitCode = ToolProvider.getSystemJavaCompiler()
        .run(null, null, null, "-d", classes.pathString, source.pathString)
    assertEquals(0, exitCode, "The example app should compile")
    return (classes / "example/Main.class").readBytes()
}

private fun writeJar(jar: Path, entries: Map<String, ByteArray>): Path {
    ZipOutputStream(jar.createParentDirectories().outputStream()).use { output ->
        entries.forEach { (key, value) ->
            output.putNextEntry(ZipEntry(key))
            output.write(value)
            output.closeEntry()
        }
    }
    return jar
}
