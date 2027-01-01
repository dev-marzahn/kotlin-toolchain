import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.test.Test
import kotlin.test.assertEquals

class NativeBuildSettingsTest {

    @TempDir
    private lateinit var tempDir: Path

    @Test
    fun `the tasks that run native-image get what the environment says about the executables`() {
        assertEquals(
            NativeBuildSettings(BuildPurpose.Development),
            settingsThatTasksRead(emptyMap()),
        )
        assertEquals(
            NativeBuildSettings(BuildPurpose.Version),
            settingsThatTasksRead(mapOf("KOTLIN_TOOLCHAIN_VERSION" to "100.0.0")),
        )
        assertEquals(
            NativeBuildSettings(BuildPurpose.Development, optionsOfEnvironment = "--exact-reachability-metadata"),
            settingsThatTasksRead(mapOf("NATIVE_IMAGE_OPTIONS" to "--exact-reachability-metadata")),
        )
    }

    private fun settingsThatTasksRead(environment: Map<String, String>): NativeBuildSettings {
        val settingsFile = tempDir / "settings.json"
        nativeBuildSettings(environment).writeTo(settingsFile)
        return readNativeBuildSettings(settingsFile)
    }
}
