import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jetbrains.amper.plugins.ExecutionAvoidance
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.TaskAction
import java.nio.file.Path
import kotlin.io.path.readText

internal enum class BuildPurpose {
    Development,
    Version,
}

@Serializable
internal data class NativeBuildSettings(val purpose: BuildPurpose, val optionsOfEnvironment: String = "")

@TaskAction(ExecutionAvoidance.Disabled)
fun writeNativeBuildSettings(@Output settingsFile: Path) {
    nativeBuildSettings(System.getenv()).writeTo(settingsFile)
}

internal fun nativeBuildSettings(environment: Map<String, String>): NativeBuildSettings {
    val isVersion = !environment["KOTLIN_TOOLCHAIN_VERSION"].isNullOrEmpty()
    return NativeBuildSettings(
        purpose = if (isVersion) BuildPurpose.Version else BuildPurpose.Development,
        optionsOfEnvironment = environment["NATIVE_IMAGE_OPTIONS"].orEmpty(),
    )
}

internal fun NativeBuildSettings.writeTo(settingsFile: Path) {
    settingsFile.writeTextIfChanged(Json.encodeToString(this))
}

internal fun readNativeBuildSettings(settingsFile: Path): NativeBuildSettings =
    Json.decodeFromString(settingsFile.readText())
