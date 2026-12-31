import org.apache.maven.artifact.versioning.ComparableVersion
import org.jetbrains.amper.test.Dirs
import kotlin.io.path.div
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals

private val scriptNames: List<String> = ["kotlin", "kotlin.bat"]

class ExampleScriptsTest {

    @Test
    fun `every example has the scripts of the newest released version`() {
        val newestRelease = (Dirs.amperCheckoutRoot / "sources/amper-wrapper/testResources/released-scripts")
            .listDirectoryEntries("v*")
            .maxBy { ComparableVersion(it.name.removePrefix("v")) }
        val examples = Dirs.examplesRoot.listDirectoryEntries().filter { it.isDirectory() }

        examples.forEach { example ->
            scriptNames.forEach { script ->
                assertEquals(
                    (newestRelease / script).readText(),
                    (example / script).readText(),
                    "examples/${example.name}/$script must be a copy of the one in ${newestRelease.name}",
                )
            }
        }
    }
}
