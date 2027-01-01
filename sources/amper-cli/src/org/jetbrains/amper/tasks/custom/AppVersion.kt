package org.jetbrains.amper.tasks.custom

import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.engine.TaskDependencyBuilder
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.SchemaBundle
import org.jetbrains.amper.frontend.diagnostics.isMacosVersion
import org.jetbrains.amper.stdlib.properties.readProperties
import org.jetbrains.amper.tasks.ProjectTasksBuilder
import java.nio.file.Path
import kotlin.io.path.deleteExisting
import kotlin.io.path.isRegularFile

private const val VERSION_NAME = "versionName"
private const val VERSION_CODE = "versionCode"
private const val DESKTOP_VERSION = "desktopVersion"

private val allKeys: Set<String> = [VERSION_NAME, VERSION_CODE, DESKTOP_VERSION]

private const val MAX_VERSION_CODE = 2_100_000_000

internal data class AppVersion(
    val versionName: String? = null,
    val versionCode: Int? = null,
    val desktopVersion: String? = null,
)

context(dependencies: TaskDependencyBuilder)
internal fun ProjectTasksBuilder.dependOnAppVersionFile(module: AmperModule): Path? {
    if (!includePluginTasks) return null
    val versionTask = module.tasksFromPlugins.firstOrNull { it.appVersionFile != null } ?: return null
    val _ = dependencies.dependOn(TaskFromPlugin.Name(versionTask))
    return versionTask.appVersionFile?.value
}

internal fun deleteAppVersionOfEarlierRun(file: Path, taskInputs: List<Path>, buildOutputRoot: Path) {
    val isUpdatedInPlace = !file.isInside(buildOutputRoot) && taskInputs.any { file.isInside(it) }
    if (isUpdatedInPlace || !file.isRegularFile()) return
    file.deleteExisting()
}

private fun Path.isInside(other: Path): Boolean = normalize().startsWith(other.normalize())

internal fun readAppVersion(file: Path?): AppVersion {
    if (file == null) return AppVersion()
    if (!file.isRegularFile()) {
        userReadableError("The version file '$file' doesn't exist. The plugin's task that has it as an output must write it")
    }
    val values = file.readValues()
    val unknownKeys = values.keys - allKeys
    if (unknownKeys.isNotEmpty()) {
        userReadableError(
            "The version file '$file' has unknown keys: ${unknownKeys.sorted().joinToString { "'$it'" }}. " +
                    "It can only have ${allKeys.joinToString { "'$it'" }}"
        )
    }
    values.filterValues { it.isBlank() }.keys.minOrNull()?.let { blankKey ->
        userReadableError(
            "The version file '$file' has no value for '$blankKey'. Leave out the key to use the value from module.yaml"
        )
    }
    return AppVersion(
        versionName = values[VERSION_NAME],
        versionCode = values[VERSION_CODE]?.let { parseVersionCode(file, it) },
        desktopVersion = values[DESKTOP_VERSION]?.also { checkDesktopVersion(file, it) },
    )
}

private fun Path.readValues(): Map<String, String> {
    val properties = try {
        readProperties()
    } catch (e: IllegalArgumentException) {
        userReadableError("The version file '$this' is not a valid properties file: ${e.message}", cause = e)
    }
    return properties.stringPropertyNames().associateWith { properties.getProperty(it) }
}

private fun parseVersionCode(file: Path, value: String): Int =
    value.toIntOrNull()?.takeIf { it in 1..MAX_VERSION_CODE } ?: userReadableError(
        "The version file '$file' has an invalid '$VERSION_CODE': '$value'. " +
                "It must be a whole number from 1 to $MAX_VERSION_CODE"
    )

private fun checkDesktopVersion(file: Path, value: String) {
    if (isMacosVersion(value)) return
    val reason = SchemaBundle.message("desktop.app.version.invalid", value)
    userReadableError("The version file '$file' has an invalid '$DESKTOP_VERSION': $reason")
}
