import org.jetbrains.amper.plugins.ExecutionAvoidance
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.TaskAction
import java.nio.file.Path
import kotlin.io.path.readText

internal enum class BuildPurpose {
    Development,
    Version,
}

@TaskAction(ExecutionAvoidance.Disabled)
fun writeBuildPurpose(@Output purposeFile: Path) {
    val isVersion = !System.getenv("KOTLIN_TOOLCHAIN_VERSION").isNullOrEmpty()
    val purpose = if (isVersion) BuildPurpose.Version else BuildPurpose.Development
    purposeFile.writeTextIfChanged(purpose.name)
}

internal fun readBuildPurpose(purposeFile: Path): BuildPurpose = BuildPurpose.valueOf(purposeFile.readText())
