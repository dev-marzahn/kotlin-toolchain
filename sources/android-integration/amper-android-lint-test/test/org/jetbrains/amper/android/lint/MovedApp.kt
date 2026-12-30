package org.jetbrains.amper.android.lint

import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.exists

internal class MovedFile(val inGradle: String, val inToolchain: String, val content: String)

private const val VARIANT = "smoke"
private const val CODE_WITH_FINDING = """val downloads = "/sdcard/Download""""
private const val JAVA_CODE_WITH_FINDING = """{ String downloads = "/sdcard/Download"; }"""
private const val NATIVE_LIBRARY = "\u007FELF"
private const val ICON = """<shape xmlns:android="http://schemas.android.com/apk/res/android" />"""
private const val DIMENSIONS = """<resources><dimen name="title">12dp</dimen></resources>"""
private const val DEBUGGABLE_MANIFEST = """
    <manifest xmlns:android="http://schemas.android.com/apk/res/android">
        <application android:debuggable="true" />
    </manifest>
"""

internal fun layoutWithFindings(text: String, textSize: String = "@dimen/title") = """
    <TextView xmlns:android="http://schemas.android.com/apk/res/android"
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:textSize="$textSize"
        android:text="$text" />
"""

internal val filesOfAndroidApp = [
    MovedFile("src/main/kotlin/com/example/Main.kt", "src/com/example/Main.kt", CODE_WITH_FINDING),
    MovedFile("src/main/java/com/example/Driver.java", "src/com/example/Driver.java", "class Driver $JAVA_CODE_WITH_FINDING"),
    MovedFile("src/main/AndroidManifest.xml", "src/AndroidManifest.xml", DEBUGGABLE_MANIFEST),
    MovedFile("src/main/res/layout/main.xml", "res/layout/main.xml", layoutWithFindings("src/main/java")),
    MovedFile("src/main/assets/libmain.so", "assets/libmain.so", NATIVE_LIBRARY),
    MovedFile("src/smoke/kotlin/Smoke.kt", "src@smoke/Smoke.kt", CODE_WITH_FINDING),
    MovedFile("src/smoke/java/SmokeDriver.java", "src@smoke/SmokeDriver.java", "class SmokeDriver $JAVA_CODE_WITH_FINDING"),
    MovedFile("src/smoke/AndroidManifest.xml", "src@smoke/AndroidManifest.xml", DEBUGGABLE_MANIFEST),
    MovedFile("src/smoke/res/layout/smoke.xml", "res@smoke/layout/smoke.xml", layoutWithFindings("Hello")),
    MovedFile("src/smoke/res/drawable-hdpi/dot.png", "res@smoke/drawable-hdpi/dot.png", ""),
    MovedFile("src/smoke/assets/libsmoke.so", "assets@smoke/libsmoke.so", NATIVE_LIBRARY),
    MovedFile("src/main/java/Tools.java", "src/main/java/Tools.java", "class Tools $JAVA_CODE_WITH_FINDING"),
]

private val filesInSameFoldersOfAppAndLibrary = [
    MovedFile("src/commonMain/kotlin/Common.kt", "src/Common.kt", CODE_WITH_FINDING),
    MovedFile("src/androidMain/AndroidManifest.xml", "src/AndroidManifest.xml", DEBUGGABLE_MANIFEST),
    MovedFile("src/androidMain/res/layout/platform.xml", "res/layout/platform.xml", layoutWithFindings("Hello")),
    MovedFile("src/androidMain/assets/libplatform.so", "assets/libplatform.so", NATIVE_LIBRARY),
]

internal val filesOfMultiplatformApp = filesInSameFoldersOfAppAndLibrary + listOf(
    MovedFile("src/jvmSharedMain/kotlin/Shared.kt", "src/Shared.kt", CODE_WITH_FINDING),
    MovedFile("src/androidMain/kotlin/Platform.kt", "src/Platform.kt", CODE_WITH_FINDING),
    MovedFile("src/androidSmoke/kotlin/Smoke.kt", "src@smoke/Smoke.kt", CODE_WITH_FINDING),
    MovedFile("src/androidSmoke/res/layout/smoke.xml", "res@smoke/layout/smoke.xml", layoutWithFindings("Hello")),
)

internal val filesOfMultiplatformLibrary = filesInSameFoldersOfAppAndLibrary + listOf(
    MovedFile("src/jvmSharedMain/kotlin/Shared.kt", "src@jvmShared/Shared.kt", CODE_WITH_FINDING),
    MovedFile("src/androidMain/kotlin/Platform.kt", "src@android/Platform.kt", CODE_WITH_FINDING),
)

private val resourcesOfMainInGradle = [
    MovedFile("src/main/res/values/dimens.xml", "res/values/dimens.xml", DIMENSIONS),
    MovedFile("src/main/res/drawable/logo.xml", "res/drawable/logo.xml", ICON),
    MovedFile("src/main/res/drawable-mdpi/logo.png", "res/drawable-mdpi/logo.png", ""),
]

internal fun SampleApp.writeInFoldersOfGradle(files: List<MovedFile>): LintModule {
    classes.createDirectories()
    (files + resourcesOfMainInGradle).forEach { (directory / it.inGradle).write(it.content) }
    val sourceSets = ["main", "smoke", "commonMain", "jvmSharedMain", "androidMain", "androidSmoke"]
        .map { directory / "src" / it }
    val manifests = sourceSets.map { it / "AndroidManifest.xml" }.filter { it.exists() }
    return lintModule(
        variant = VARIANT,
        mergedManifest = manifests.first(),
        sources = LintSources(
            manifests = manifests,
            code = sourceSets.flatMap { [it / "kotlin", it / "java"] },
            resources = sourceSets.map { it / "res" },
            assets = sourceSets.map { it / "assets" },
        ),
    )
}

internal fun SampleApp.writeInFoldersOfToolchain(files: List<MovedFile>): LintModule {
    classes.createDirectories()
    (files + resourcesOfMainInGradle).forEach { (directory / it.inToolchain).write(it.content) }
    return lintModule(
        variant = VARIANT,
        sources = LintSources(
            manifests = ["src", "src@smoke"].map { directory / it / "AndroidManifest.xml" }.filter { it.exists() },
            code = ["src", "src@smoke"].map { directory / it },
            resources = ["res", "res@smoke", "generated/res"].map { directory / it },
            assets = ["assets", "assets@smoke"].map { directory / it },
        ),
    )
}

internal fun SampleApp.writeLibraryInFoldersOfToolchain(files: List<MovedFile>): LintModule {
    classes.createDirectories()
    (files + resourcesOfMainInGradle).forEach { (directory / it.inToolchain).write(it.content) }
    return lintModule(
        type = LintModuleType.Library,
        variant = VARIANT,
        sources = LintSources(
            manifests = [manifest],
            code = ["src", "src@jvmShared", "src@android"].map { directory / it },
            resources = [directory / "res"],
            assets = [directory / "assets"],
        ),
    )
}
