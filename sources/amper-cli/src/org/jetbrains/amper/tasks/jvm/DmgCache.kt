package org.jetbrains.amper.tasks.jvm

import kotlinx.serialization.json.Json
import org.jetbrains.amper.desktop.packaging.DesktopApp
import org.jetbrains.amper.desktop.packaging.listAppResources
import org.jetbrains.amper.desktop.packaging.macos.MacosSettings
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.incrementalcache.executeForFiles
import java.nio.file.Path

internal suspend fun IncrementalCache.executeForDmg(
    key: String,
    app: DesktopApp,
    settings: MacosSettings,
    jdkHome: Path,
    buildDmg: suspend () -> Path,
): Path {
    val appResources = app.listAppResources()
    return executeForFiles(
        key = key,
        inputValues = mapOf(
            "app" to Json.encodeToString(app),
            "appResources" to Json.encodeToString(appResources),
            "macosSettings" to Json.encodeToString(settings),
        ),
        inputFiles = buildList {
            add(app.mainJar)
            addAll(app.dependencyJars)
            add(jdkHome.toRealPath())
            addAll(appResources.filterNot { it.isDirectory }.map { it.realPath })
            settings.icon?.let { add(it) }
        },
    ) {
        [buildDmg()]
    }.single()
}
