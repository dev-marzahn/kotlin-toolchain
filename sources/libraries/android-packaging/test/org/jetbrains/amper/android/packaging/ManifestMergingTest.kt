package org.jetbrains.amper.android.packaging

import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.w3c.dom.Element
import java.nio.file.Path
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

private const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"

class ManifestMergingTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `a variant's manifest adds to, replaces and removes parts of the app's`() {
        val variantManifest = manifest(
            "variant.xml",
            """
            <uses-permission android:name="android.permission.INTERNET" />
            <uses-permission android:name="android.permission.CAMERA" tools:node="remove" />
            <application android:label="Smoke" tools:replace="android:label">
                <activity android:name=".DemoActivity" />
            </application>
            """,
        )

        val merged = mergeIntoApp(variantManifest)

        assertEquals(["android.permission.INTERNET"], merged.attributesOf("uses-permission", "name"))
        assertEquals(["Smoke"], merged.attributesOf("application", "label"))
        assertEquals(["true"], merged.attributesOf("application", "allowBackup"))
        assertEquals(
            setOf("com.example.DemoActivity", "com.example.MainActivity"),
            merged.attributesOf("activity", "name").toSet(),
        )
    }

    @Test
    fun `an app whose variant has no manifest keeps its own`() {
        assertEquals(["App"], mergeIntoApp(variantManifest = null).attributesOf("application", "label"))
    }

    @Test
    fun `an invalid rule in a variant's manifest fails with the name of the file`() {
        val variantManifest = manifest("variant.xml", """<application tools:node="unknown" />""")

        val error = assertThrows<AndroidPackagingException> { mergeIntoApp(variantManifest) }

        assertContains(error.message.orEmpty(), "variant.xml")
    }

    @Test
    fun `device tests run in their own process and can see the tested app`() {
        val merged = mergeIntoDeviceTests(testedApplicationId = "com.example.tested", moduleManifest = null)

        assertEquals(["androidx.test.runner.AndroidJUnitRunner"], merged.attributesOf("instrumentation", "name"))
        assertEquals(["com.example.app"], merged.attributesOf("instrumentation", "targetPackage"))
        assertEquals(["com.example.tested"], merged.attributesOf("package", "name"))
    }

    @Test
    fun `the manifest of a device test module is merged in`() {
        val moduleManifest = manifest(
            "module.xml",
            """
            <uses-permission android:name="android.permission.INTERNET" />
            <application><activity android:name=".HostActivity" /></application>
            """,
        )

        val merged = mergeIntoDeviceTests(testedApplicationId = null, moduleManifest)

        assertEquals(["android.permission.INTERNET"], merged.attributesOf("uses-permission", "name"))
        assertEquals(["com.example.HostActivity"], merged.attributesOf("activity", "name"))
        assertEquals(["com.example.app"], merged.attributesOf("instrumentation", "targetPackage"))
        assertEquals([], merged.attributesOf("package", "name"))
    }

    @Test
    fun `the manifest of a device test module cannot move the tests into the tested app`() {
        val moduleManifest = manifest(
            "module.xml",
            """
            <instrumentation
                android:name="androidx.test.runner.AndroidJUnitRunner"
                android:targetPackage="com.example.tested"
                tools:replace="android:targetPackage" />
            """,
        )

        val merged = mergeIntoDeviceTests(testedApplicationId = "com.example.tested", moduleManifest)

        assertEquals(["com.example.app"], merged.attributesOf("instrumentation", "targetPackage"))
    }

    private fun mergeIntoApp(variantManifest: Path?): Element {
        val appManifest = manifest(
            "app.xml",
            """
            <uses-permission android:name="android.permission.CAMERA" />
            <application android:label="App" android:allowBackup="true">
                <activity android:name=".MainActivity" />
            </application>
            """,
        )
        return merge(AppManifests(main = appManifest, overlay = variantManifest))
    }

    private fun mergeIntoDeviceTests(testedApplicationId: String?, moduleManifest: Path?): Element {
        val generated = directory / "generated.xml"
        generated.writeText(deviceTestManifest("com.example.app", testedApplicationId))
        return merge(deviceTestAppManifests(generated, moduleManifest))
    }

    private fun merge(appManifests: AppManifests): Element {
        val output = directory / "merged.xml"
        mergeManifests(
            app = AndroidAppIdentity(
                namespace = "com.example",
                applicationId = "com.example.app",
                versionCode = 1,
                versionName = "1.0",
                minSdk = 26,
                targetSdk = 36,
                debuggable = false,
            ),
            appManifests = appManifests,
            libraryManifests = [],
            output = output,
            originsOfOutput = directory / "origins.txt",
        )
        return DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(output.toFile()).documentElement
    }

    private fun manifest(name: String, content: String): Path {
        val file = directory / name
        file.writeText(
            """
            <manifest xmlns:android="$ANDROID_NAMESPACE" xmlns:tools="http://schemas.android.com/tools">
            $content
            </manifest>
            """.trimIndent()
        )
        return file
    }

    private fun Element.attributesOf(tag: String, attribute: String): List<String> {
        val elements = getElementsByTagName(tag)
        return (0 until elements.length).map { (elements.item(it) as Element).getAttributeNS(ANDROID_NAMESPACE, attribute) }
    }
}
