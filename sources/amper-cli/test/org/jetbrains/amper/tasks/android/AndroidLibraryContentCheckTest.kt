package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.frontend.TaskId
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidLibraryContentCheckTest {
    @TempDir
    lateinit var tempDir: Path

    private val project by lazy { AndroidTestProject(tempDir) }
    private val checkOfCore = TaskId(":core:checkLibraryContentAndroid")
    private val checkOfFeature = TaskId(":feature:checkLibraryContentAndroid")

    @BeforeTest
    fun writeProject() {
        project.write("project.yaml", "modules: [ app, core, feature, unused, walk ]")
        project.write("core/module.yaml", "product: { type: kmp/lib, platforms: [ android ] }")
        project.write("unused/module.yaml", "product: { type: kmp/lib, platforms: [ android ] }")
        project.write(
            "feature/module.yaml",
            """
            product: { type: kmp/lib, platforms: [ android ] }
            dependencies: [ ../core ]
            """,
        )
        project.write(
            "app/module.yaml",
            """
            product: android/app
            settings:
              android:
                applicationId: com.example.app
            dependencies: [ ../feature ]
            """,
        )
        project.write(
            "walk/module.yaml",
            """
            product: android/test
            settings:
              android:
                namespace: com.example.walk
            dependencies: [ ../feature ]
            """,
        )
    }

    @Test
    fun `each build of an app or of device tests checks the libraries it reaches`() = runTestWithMdc {
        val graph = project.backend().taskGraph

        [":app:buildAndroidDebug", ":app:buildAndroidRelease", ":app:bundleAndroid", ":walk:buildAndroidDebug"].forEach { build ->
            assertEquals(
                setOf(checkOfCore, checkOfFeature),
                graph.withDependencies(TaskId(build)).filterTo(mutableSetOf()) { "checkLibraryContent" in it.value },
                build,
            )
        }
    }

    @Test
    fun `each build warns about the folders of a library that are not packaged`() = runTestWithMdc {
        ["res", "assets", "jniLibs", "resources", "src"].forEach { (tempDir / "core" / it).createDirectories() }
        val warnings = ["res", "assets", "jniLibs"].map { folderWarning(it, folderOfApp = it) }

        project.backend().runTask(checkOfCore)
        assertEquals(warnings, loggedWarnings<AndroidLibraryContentCheckTask>())

        project.backend().runTask(checkOfCore)
        assertEquals(warnings + warnings, loggedWarnings<AndroidLibraryContentCheckTask>())
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            """<manifest><uses-permission name="android.permission.INTERNET" /></manifest>""",
            """<manifest><application><service name=".Sync" /></application></manifest>""",
            "",
            """<?xml version="1.0" encoding="utf-8"?>""",
            "<!-- Declares nothing. -->",
            "<manifest",
            "<manifest>",
            "<manifest>&#xZZ;</manifest>",
            "not XML",
        ]
    )
    fun `a library's manifest that declares something or is not valid causes a warning`(manifest: String) = runTestWithMdc {
        project.write("core/src/AndroidManifest.xml", manifest)

        project.backend().runTask(checkOfCore)

        assertEquals([manifestWarning("src/AndroidManifest.xml")], loggedWarnings<AndroidLibraryContentCheckTask>())
    }

    @Test
    fun `each build warns about folders and manifests whose qualifier includes Android`() = runTestWithMdc {
        project.write(
            "core/module.yaml",
            """
            product: { type: kmp/lib, platforms: [ android, jvm, iosArm64 ] }
            aliases:
              - mobile: [ android, iosArm64 ]
              - phone: [ android, iosArm64 ]
              - other: [ jvm, iosArm64 ]
            """,
        )
        ["", "@android", "@mobile", "@phone", "@ios", "@other"].forEach { qualifier ->
            ["res", "assets", "jniLibs"].forEach { (tempDir / "core" / "$it$qualifier").createDirectories() }
            project.write("core/src$qualifier/AndroidManifest.xml", "<manifest><application /></manifest>")
        }

        project.backend().runTask(checkOfCore)

        assertEquals(
            ["", "@android", "@mobile", "@phone"].flatMap { qualifier ->
                ["res", "assets", "jniLibs"].map { folderWarning("$it$qualifier", folderOfApp = it) } +
                        manifestWarning("src$qualifier/AndroidManifest.xml")
            },
            loggedWarnings<AndroidLibraryContentCheckTask>(),
        )
    }

    @Test
    fun `a library without such folders whose manifest declares nothing causes no warning`() = runTestWithMdc {
        project.write(
            "core/src/AndroidManifest.xml",
            """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.example.core">
                <!-- <uses-permission android:name="android.permission.INTERNET" /> -->
            </manifest>
            """,
        )
        val backend = project.backend()

        backend.runTask(checkOfCore)
        backend.runTask(checkOfFeature)

        assertEquals([], loggedWarnings<AndroidLibraryContentCheckTask>())
    }

    private fun folderWarning(folder: String, folderOfApp: String) =
        "The folder '$folder' of the library module 'core' is not packaged into the Android app. " +
                "Move its content to the folder '$folderOfApp' of the app module (android/app or android/test)."

    private fun manifestWarning(manifest: String) =
        "The file '$manifest' of the library module 'core' is not merged into the manifest of the Android app. " +
                "Move its content to the file 'src/AndroidManifest.xml' of the app module (android/app or android/test)."
}
