package org.jetbrains.amper.frontend.schema

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.api.Misnomers
import org.jetbrains.amper.frontend.api.NotBlank
import org.jetbrains.amper.frontend.api.SchemaDoc
import org.jetbrains.amper.frontend.api.SchemaNode
import org.jetbrains.amper.frontend.api.TraceableString
import org.jetbrains.amper.frontend.jvmSettings
import java.nio.file.Path

class DesktopAppSettings : SchemaNode() {

    @Misnomers("packageName")
    @SchemaDoc("The name of the packaged application, which is also its file name. Defaults to the name of the module.")
    @NotBlank
    val name by nullableValue<String>()

    @Misnomers("packageVersion")
    @SchemaDoc("The version of the packaged application: one to three whole numbers separated by dots, the first at least 1")
    @NotBlank
    val version by value("1.0.0")

    @Misnomers("freeJvmArgs")
    @SchemaDoc("The arguments that the packaged application passes to its JVM")
    val jvmArgs by value<List<TraceableString>>(default = [])

    @Misnomers("modules")
    @SchemaDoc("The JDK modules to include in the Java runtime of the packaged application, in addition to the ones " +
            "that are always included")
    val jdkModules by value<List<TraceableString>>(default = [])

    @Misnomers("appResourcesRootDir", "resources")
    @SchemaDoc("The folder with extra files for the packaged application. The files in `common` are packaged for every " +
            "platform, the ones in `macos`, `macos-arm64` and `macos-x64` only for that platform. The application finds " +
            "them in the folder that the system property `compose.application.resources.dir` names.")
    val appResources by nullableValue<Path>()

    @SchemaDoc("Settings that only apply to the macOS application")
    val macos: DesktopAppMacosSettings by nested()
}

class DesktopAppMacosSettings : SchemaNode() {

    @Misnomers("bundleID", "identifier")
    @SchemaDoc("The unique identifier of the application on macOS, for example `com.example.app`. It is required, and may " +
            "contain letters, digits, hyphens and dots.")
    @NotBlank
    val bundleId by nullableValue<String>()

    @Misnomers("iconFile")
    @SchemaDoc("The `.icns` file with the icon of the application. Defaults to the icon of Java.")
    val icon by nullableValue<Path>()
}

val AmperModule.desktopApp: DesktopAppSettings?
    get() = if (type == ProductType.JVM_APP) jvmSettings.desktopApp else null

fun DesktopAppSettings.effectiveName(module: AmperModule): String = name ?: module.userReadableName
