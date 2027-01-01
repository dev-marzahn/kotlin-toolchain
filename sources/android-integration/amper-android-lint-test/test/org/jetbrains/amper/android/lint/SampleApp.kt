package org.jetbrains.amper.android.lint

import org.jetbrains.amper.android.packaging.AndroidAppIdentity
import org.jetbrains.amper.android.packaging.AndroidAppVersion
import org.jetbrains.amper.android.packaging.AppManifests
import org.jetbrains.amper.android.packaging.mergeManifests
import java.net.URI
import java.nio.file.FileSystems
import java.nio.file.Path
import kotlin.io.path.copyToRecursively
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.writeText

internal const val EXPERIMENTAL_ANNOTATIONS = "androidx.annotation:annotation-experimental:1.5.1"

internal class SampleApp(private val project: Path) {
    val directory = project / "app"
    val kotlinFile = directory / "src/com/example/app/Storage.kt"
    val javaFile = directory / "src/com/example/app/Driver.java"
    val layout = directory / "res/layout/main.xml"
    val manifest = directory / "src/AndroidManifest.xml"
    val buildFile = directory / "build.gradle.kts"
    val classes = project / "build/classes"

    fun write() {
        classes.createDirectories()
        kotlinFile.write(
            """
            package com.example.app

            val downloads = "/sdcard/Download"
            """,
        )
        (directory / "src/com/example/app/Engine.java").write(
            """
            package com.example.app;

            import androidx.annotation.RequiresOptIn;

            class Engine {
                @RequiresOptIn
                @interface Unfinished {}

                @Unfinished
                void start() {}
            }
            """,
        )
        javaFile.write(
            """
            package com.example.app;

            import android.content.Context;

            class Driver {
                void drive(Context context, Engine engine) {
                    context.getMainExecutor();
                    engine.start();
                }
            }
            """,
        )
        layout.write(
            """
            <TextView xmlns:android="http://schemas.android.com/apk/res/android"
                android:layout_width="wrap_content"
                android:layout_height="wrap_content"
                android:text="Hello" />
            """,
        )
        manifest.write(
            """
            <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                <application
                    android:debuggable="true" />
            </manifest>
            """,
        )
        buildFile.write(
            """
            dependencies {
                implementation("androidx.core:core:1.0.0")
                implementation("androidx.collection:collection:1.+")
            }
            """,
        )
    }

    fun lintModule(
        libraries: List<LintLibrary> = [],
        type: LintModuleType = LintModuleType.Application,
        variant: String = "debug",
        classes: List<Path> = [this.classes],
        mergedManifest: Path = manifest,
        manifestOrigins: Path? = null,
        sources: LintSources = LintSources(
            manifests = [manifest],
            code = [directory / "src"],
            resources = [directory / "res"],
        ),
    ) = LintModule(
        name = "app",
        type = type,
        directory = directory,
        buildDirectory = project / "build",
        variant = variant,
        namespace = "com.example.app",
        applicationId = "com.example.app",
        sdkLevels = LintSdkLevels(min = 24, target = COMPILE_SDK, compilePlatform = "android-$COMPILE_SDK"),
        javaVersion = 17,
        sources = sources,
        mergedManifest = mergedManifest,
        classes = classes,
        compileClasspath = libraries,
        runtimeClasspath = libraries,
        debuggable = true,
        manifestOrigins = manifestOrigins,
    )

    fun lintModuleWithMergedManifest(): LintModule {
        val mergedManifest = project / "build/AndroidManifest.xml"
        val manifestOrigins = project / "build/manifest-origins.txt"
        mergeManifests(
            app = AndroidAppIdentity(
                namespace = "com.example.app",
                applicationId = "com.example.app",
                minSdk = 24,
                targetSdk = COMPILE_SDK,
                debuggable = true,
            ),
            version = AndroidAppVersion(code = 1, name = "1.0"),
            appManifests = AppManifests(main = manifest, overlay = null),
            libraryManifests = [],
            output = mergedManifest,
            originsOfOutput = manifestOrigins,
        )
        return lintModule(mergedManifest = mergedManifest, manifestOrigins = manifestOrigins)
    }

    fun experimentalAnnotations(aar: Path): LintLibrary.ExtractedAar {
        val extracted = project / "build/aars/annotation-experimental"
        extracted.createParentDirectories()
        FileSystems.newFileSystem(URI("jar:${aar.toUri()}"), emptyMap<String, Any>()).use { archive ->
            archive.getPath("/").copyToRecursively(extracted, followLinks = false)
        }
        return LintLibrary.ExtractedAar(EXPERIMENTAL_ANNOTATIONS, extracted, jars = [extracted / "classes.jar"])
    }
}

internal fun Path.write(text: String) {
    createParentDirectories()
    writeText(text.trimIndent() + "\n")
}
