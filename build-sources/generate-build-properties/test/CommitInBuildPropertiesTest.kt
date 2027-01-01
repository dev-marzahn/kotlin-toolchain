import org.eclipse.jgit.api.Git
import org.jetbrains.amper.jgit.runWithoutGlobalGitConfig
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class CommitInBuildPropertiesTest {

    @TempDir
    private lateinit var repository: Path

    @Test
    fun `a commit doesn't change the properties of a snapshot`() {
        commit()
        val before = generate("1.0-SNAPSHOT")
        commit()

        assertEquals(before, generate("1.0-SNAPSHOT"))
    }

    @Test
    fun `the properties of a version name its commit`() {
        commit()
        val hash = commit()

        assertContains(generate("100.0.0"), "\"${hash.take(7)}")
    }

    private fun commit(): String = runWithoutGlobalGitConfig {
        Git.init().setDirectory(repository.toFile()).call().use { git ->
            git.commit()
                .setMessage("Commit")
                .setAuthor("Test", "test@example.com")
                .setCommitter("Test", "test@example.com")
                .setSign(false)
                .call().name
        }
    }

    private fun generate(version: String): String {
        val outputDir = repository / "generated"
        generateBuildProperties(
            dotGitPath = repository / ".git",
            taskOutputDirectory = outputDir,
            version = version,
            classSimpleName = "Build",
            classPackage = "example",
            addDocumentationUrl = false,
        )
        return (outputDir / "example" / "Build.kt").readText()
    }
}
