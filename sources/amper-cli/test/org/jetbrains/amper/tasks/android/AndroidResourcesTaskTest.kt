package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.android.sdk.provisioning.AndroidSdkPackageRequest
import org.jetbrains.amper.android.sdk.provisioning.AndroidSdkProvider
import org.jetbrains.amper.android.sdk.provisioning.AndroidSdkResult
import org.jetbrains.amper.android.tools.manifest.findMainLauncherActivity
import org.jetbrains.amper.core.AmperUserCacheRoot
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.ProvidedDependencies
import org.jetbrains.amper.events.sink.NoopEventSink
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.maven.publish.PublicationCoordinatesOverrides
import org.jetbrains.amper.plugins.schema.model.InputOutputMark
import org.jetbrains.amper.plugins.schema.model.PluginData
import org.jetbrains.amper.problems.reporting.NoopProblemReporter
import org.jetbrains.amper.tasks.ResolveExternalDependenciesTask
import org.jetbrains.amper.test.Dirs
import org.jetbrains.amper.test.android.AndroidTools
import org.jetbrains.amper.test.processes.checkExitCodeIsZero
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.deleteExisting
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.outputStream
import kotlin.io.path.pathString
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.minutes

private const val LAUNCHER_FILTER = """
    <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
    </intent-filter>
"""

class AndroidResourcesTaskTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `a launcher activity that a variant removes is not the one to launch`() = runTestWithMdc(timeout = 10.minutes) {
        writeProject()
        writeManifest("src@smoke", """<activity android:name=".First" tools:node="remove" />""")

        assertEquals("com.example.app.Second", findMainLauncherActivity(prepareSmoke().mergedManifest))
    }

    @Test
    fun `a variant that removes all activities launches its own`() = runTestWithMdc(timeout = 10.minutes) {
        writeProject()
        writeManifest(
            "src@smoke",
            """
            <activity tools:node="removeAll" />
            <activity android:name=".Smoke" android:exported="true">$LAUNCHER_FILTER</activity>
            """,
        )

        assertEquals("com.example.app.Smoke", findMainLauncherActivity(prepareSmoke().mergedManifest))
    }

    @Test
    fun `a variant's style replaces the module's style of the same name`() = runTestWithMdc(timeout = 10.minutes) {
        writeProject()
        writeLabelStyle("res", item = "fromModule")
        writeLabelStyle("res@smoke", item = "fromSmoke")

        assertEquals(["fromSmoke"], itemsOfLabelStyle(prepareSmoke().linkedResources.archive))
    }

    @Test
    fun `an app is prepared again with the application ID of its variant after the ending changed`() =
        runTestWithMdc(timeout = 10.minutes) {
            writeProject()
            writeManifest(
                "src",
                $$"""
                <activity android:name=".First" android:exported="true">$$LAUNCHER_FILTER</activity>
                <provider android:name=".Files" android:authorities="${applicationId}.files" />
                """,
            )
            writeGoogleServices(
                mapOf("com.example.smoke" to "1:23:android:1", "com.example.smoke.internal" to "1:23:android:2"),
            )
            val withoutSuffix = PreparedApp(
                manifestPackage = "com.example.smoke",
                providerOfApp = "com.example.smoke.files",
                permissionOfLibrary = "com.example.smoke.LIBRARY",
                launcherActivity = "com.example.app.First",
                googleAppId = "1:23:android:1",
            )
            val withSuffix = PreparedApp(
                manifestPackage = "com.example.smoke.internal",
                providerOfApp = "com.example.smoke.internal.files",
                permissionOfLibrary = "com.example.smoke.internal.LIBRARY",
                launcherActivity = "com.example.app.First",
                googleAppId = "1:23:android:2",
            )

            assertEquals(withoutSuffix, prepareSmokeWithLibrary())
            writeApp(applicationId = "com.example.smoke", suffix = ".internal")
            assertEquals(withSuffix, prepareSmokeWithLibrary())
            writeApp(applicationId = "com.example.smoke")
            assertEquals(withoutSuffix, prepareSmokeWithLibrary())
        }

    @Test
    fun `device tests without a manifest of their own see the tested app also after its application ID changed`() =
        runTestWithMdc(timeout = 10.minutes) {
            writeProject()
            writeDeviceTests()
            val before = prepare(":walk:prepareAndroidSmoke").mergedManifest.readText()
            writeApp(applicationId = "com.example.renamed", suffix = ".internal")
            val after = prepare(":walk:prepareAndroidSmoke").mergedManifest.readText()

            assertContains(before, """<package android:name="com.example.smoke" />""")
            assertContains(after, """<package android:name="com.example.renamed.internal" />""")
            assertContains(after, """android:targetPackage="com.example.walk"""")
        }

    @Test
    fun `tests are prepared again for the process of the tested app and another runner after these settings changed`() =
        runTestWithMdc(timeout = 10.minutes) {
            writeProject()
            writeDeviceTests()
            val before = prepare(":walk:prepareAndroidSmoke").mergedManifest.readText()
            writeDeviceTests("deviceTests: { insideApp: true, runner: com.example.walk.Runner }")
            val after = prepare(":walk:prepareAndroidSmoke").mergedManifest.readText()

            assertContains(before, """android:targetPackage="com.example.walk"""")
            assertContains(before, """android:name="androidx.test.runner.AndroidJUnitRunner"""")
            assertContains(after, """android:targetPackage="com.example.smoke"""")
            assertContains(after, """android:name="com.example.walk.Runner"""")
        }

    @Test
    fun `Lint gets the Google services resources only of an app that has them, also from the cache`() =
        runTestWithMdc(timeout = 10.minutes) {
            writeProject()

            assertEquals([], googleServicesStringsForLint(prepareSmoke()))
            assertEquals([], googleServicesStringsForLint(prepareSmokeFromCache()))

            writeGoogleServices(mapOf("com.example.smoke" to "1:23:android:45"))
            val strings = [
                """<string name="google_app_id" translatable="false">1:23:android:45</string>""",
                """<string name="gcm_defaultSenderId" translatable="false">23</string>""",
            ]
            assertEquals(strings, googleServicesStringsForLint(prepareSmoke()))
            val cached = prepareSmokeFromCache()
            assertEquals(strings, googleServicesStringsForLint(cached))

            assertNotNull(cached.googleServicesResources).deleteRecursively()
            assertEquals(strings, googleServicesStringsForLint(prepareSmoke()))

            (tempDir / "app/google-services.json").deleteExisting()
            assertEquals([], googleServicesStringsForLint(prepareSmoke()))
        }

    @Test
    fun `a value in the version file of a plugin wins over module yaml, and the app is prepared again only for another one`() =
        runTestWithMdc(timeout = 10.minutes) {
            writeProject()
            writeVersionPlugin()

            writeVersionFile("versionName=2.0")
            val first = prepareSmokeWithVersionPlugin()
            assertEquals(["versionCode=\"7\"", "versionName=\"2.0\""], first.versionAttributes())

            val writtenAt = first.getLastModifiedTime()
            writeVersionFile("versionName=2.0")
            assertEquals(writtenAt, prepareSmokeWithVersionPlugin().getLastModifiedTime())

            writeVersionFile("versionCode=8")
            assertEquals(
                ["versionCode=\"8\"", "versionName=\"1.0\""],
                prepareSmokeWithVersionPlugin().versionAttributes(),
            )
        }

    private fun Path.versionAttributes(): List<String> =
        Regex("version(Code|Name)=\"[^\"]*\"").findAll(readText()).map { it.value }.toList()

    private suspend fun prepareSmokeWithVersionPlugin(): Path =
        prepare(":app:prepareAndroidSmoke", pluginData = [versionPlugin()]).mergedManifest

    private fun writeVersionFile(content: String) =
        AndroidTestProject(tempDir).write("app/version.properties", content)

    private fun writeVersionPlugin() {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app, version-plugin ]\nplugins: [ ./version-plugin ]")
        project.write(
            "app/module.yaml",
            """
            product: android/app
            settings:
              android:
                applicationId: com.example.smoke
                namespace: com.example.app
                versionCode: 7
                versionName: 1.0
            variants:
              smoke:
                basedOn: debug
            plugins:
              version-plugin: enabled
            """,
        )
        project.write("version-plugin/module.yaml", "product: jvm/amper-plugin")
        project.write(
            "version-plugin/plugin.yaml",
            $$"""
            tasks:
              version:
                action: !com.example.writeVersion
                  output: ${module.rootDir}/version.properties
            generated:
              appVersion: ${tasks.version.action.output}
            """,
        )
    }

    private fun versionPlugin() = PluginData(
        id = PluginData.Id("version-plugin"),
        source = PluginData.Source.Local(tempDir / "version-plugin"),
        declarations = PluginData.Declarations(
            tasks = [
                PluginData.TaskInfo(
                    syntheticType = PluginData.ClassData(
                        name = PluginData.SchemaName("com.example", ["writeVersion"]),
                        properties = [
                            PluginData.ClassData.Property(
                                name = "output",
                                type = PluginData.Type.PathType(),
                                inputOutputMark = InputOutputMark.Output,
                            ),
                        ],
                    ),
                    jvmFunctionClassName = "com.example.PluginKt",
                    jvmFunctionName = "writeVersion",
                ),
            ],
        ),
    )

    private suspend fun prepareSmokeFromCache(): AndroidResourcesTask.Result {
        val manifestWrittenAt = prepareSmoke().mergedManifest.getLastModifiedTime()
        val prepared = prepareSmoke()
        assertEquals(manifestWrittenAt, prepared.mergedManifest.getLastModifiedTime())
        return prepared
    }

    private suspend fun googleServicesStringsForLint(prepared: AndroidResourcesTask.Result): List<String> {
        val module = AndroidTestProject(tempDir).modules().single()
        val app = AndroidApp(module, module.androidVariants.single { it.name == "smoke" })
        val dependencies = ProvidedDependencies()
        val target = LintedAndroidApp(app, dependencies.provide(AndroidResourcesTask.Name(app.compilation), prepared))
        return with(testExecutionContext(dependencies.results)) { target.generate(directory = tempDir / "lint") }.resources
            .flatMap { (it / "values/values.xml").readLines() }
            .map { it.trim() }
            .filter { it.startsWith("<string ") }
    }

    private fun writeGoogleServices(googleAppIdsByApplicationId: Map<String, String>) {
        val clients = googleAppIdsByApplicationId.entries.joinToString { [applicationId, googleAppId] ->
            """
            {
              "client_info": {
                "mobilesdk_app_id": "$googleAppId",
                "android_client_info": { "package_name": "$applicationId" }
              }
            }
            """
        }
        AndroidTestProject(tempDir).write(
            "app/google-services.json",
            """{ "project_info": { "project_number": "23" }, "client": [ $clients ] }""",
        )
    }

    private data class PreparedApp(
        val manifestPackage: String,
        val providerOfApp: String,
        val permissionOfLibrary: String,
        val launcherActivity: String?,
        val googleAppId: String,
    )

    private suspend fun prepareSmokeWithLibrary(): PreparedApp {
        val library = tempDir / "library.aar"
        if (!library.exists()) writeLibraryWithPermission(library)
        val prepared = prepare(":app:prepareAndroidSmoke", libraries = [library])
        val manifest = prepared.mergedManifest.readText()
        return PreparedApp(
            manifestPackage = manifest.firstValueOf("package"),
            providerOfApp = manifest.firstValueOf("android:authorities"),
            permissionOfLibrary = manifest.substringAfter("<permission").firstValueOf("android:name"),
            launcherActivity = findMainLauncherActivity(prepared.mergedManifest),
            googleAppId = googleServicesStringsForLint(prepared).first().substringAfter('>').substringBefore('<'),
        )
    }

    private fun String.firstValueOf(attribute: String): String =
        substringAfter("$attribute=\"").substringBefore('"')

    private fun writeLibraryWithPermission(library: Path) = ZipOutputStream(library.outputStream()).use { zip ->
        zip.putNextEntry(ZipEntry("AndroidManifest.xml"))
        zip.write(
            $$"""
            <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.example.library">
                <permission android:name="${applicationId}.LIBRARY" />
            </manifest>
            """.trimIndent().toByteArray()
        )
    }

    private suspend fun prepareSmoke(): AndroidResourcesTask.Result = prepare(":app:prepareAndroidSmoke")

    private suspend fun prepare(
        taskName: String,
        pluginData: List<PluginData> = [],
        libraries: List<Path> = [],
    ): AndroidResourcesTask.Result {
        val project = AndroidTestProject(tempDir)
        val task = project.backend(pluginData).taskGraph.tasks
            .filterIsInstance<AndroidResourcesTask>()
            .single { it.taskName.id.value == taskName }
        val modules = project.modules(pluginData)
        val module = modules.single { taskName.startsWith(":${it.userReadableName}:") }
        val settings = module.androidMainFragment().settings.android
        val compileSdk = settings.compileSdk
        val sdk = AndroidSdkProvider(
            userCacheRoot = AmperUserCacheRoot(Dirs.userCacheRoot),
            incrementalCache = IncrementalCache(tempDir / "sdk.state", codeVersion = "1"),
            sdkRoot = AndroidTools.prepareForTests().androidSdkHome,
        )
        val platform = sdk.locationOf(
            AndroidSdkPackageRequest.Platform(
                apiLevel = compileSdk.apiLevel.versionNumber,
                minorApiLevel = compileSdk.minorApiLevel,
                sdkExtension = compileSdk.sdkExtension,
            ),
        )
        val buildTools = sdk.locationOf(AndroidSdkPackageRequest.BuildTools(settings.buildToolsVersion))
        val compilation = Compilation(module, Platform.ANDROID)
        val dependencies = ProvidedDependencies().apply {
            val _ = provide(GetAndroidPlatformJarTask.Name(compilation), GetAndroidPlatformJarTask.Result([platform / "android.jar"]))
            val _ = provide(
                GetAndroidPlatformFileFromPackageTask.InstallBuildToolsTaskName(compilation),
                GetAndroidPlatformFileFromPackageTask.Result([buildTools]),
            )
            modules.forEach {
                val _ = provide(
                    ResolveExternalDependenciesTask.Name(Compilation(it, Platform.ANDROID)),
                    ResolveExternalDependenciesTask.Result([], if (it == module) libraries else [], PublicationCoordinatesOverrides()),
                )
            }
        }
        return with(testExecutionContext(dependencies.results)) { task.run() }
    }

    private suspend fun AndroidSdkProvider.locationOf(request: AndroidSdkPackageRequest): Path =
        context(NoopProblemReporter, NoopEventSink) {
            assertIs<AndroidSdkResult.Success>(provision(request)).androidPackage.location
        }

    private suspend fun itemsOfLabelStyle(resources: Path): List<String> = AndroidTools.prepareForTests()
        .aapt2("dump", "resources", resources.pathString)
        .checkExitCodeIsZero().stdout.lines()
        .dropWhile { !it.endsWith(" style/Label") }
        .drop(1)
        .takeWhile { " resource " !in it }
        .filter { "=" in it && "size=" !in it }
        .map { it.trim().substringBefore('(') }

    private fun writeLabelStyle(folder: String, item: String) = AndroidTestProject(tempDir).write(
        "app/$folder/values/styles.xml",
        """
        <resources>
            <attr name="$item" format="string" />
            <style name="Label"><item name="$item">text</item></style>
        </resources>
        """,
    )

    private fun writeManifest(folder: String, activities: String) = AndroidTestProject(tempDir).write(
        "app/$folder/AndroidManifest.xml",
        """
        <manifest xmlns:android="http://schemas.android.com/apk/res/android" xmlns:tools="http://schemas.android.com/tools">
            <application>$activities</application>
        </manifest>
        """,
    )

    private fun writeProject() {
        AndroidTestProject(tempDir).write("project.yaml", "modules: [ app ]")
        writeApp(applicationId = "com.example.smoke")
        writeManifest(
            "src",
            """
            <activity android:name=".First" android:exported="true">$LAUNCHER_FILTER</activity>
            <activity android:name=".Second" android:exported="true">$LAUNCHER_FILTER</activity>
            """,
        )
    }

    private fun writeApp(applicationId: String, suffix: String = "") = AndroidTestProject(tempDir).write(
        "app/module.yaml",
        """
        product: android/app
        settings:
          android:
            applicationId: $applicationId
            namespace: com.example.app
        variants:
          smoke:
            basedOn: debug
            applicationIdSuffix: "$suffix"
        """,
    )

    private fun writeDeviceTests(settings: String = "") {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app, walk ]")
        project.write(
            "walk/module.yaml",
            """
            product: android/test
            testedApp: ../app
            settings:
              android:
                namespace: com.example.walk
                $settings
            """,
        )
    }
}
