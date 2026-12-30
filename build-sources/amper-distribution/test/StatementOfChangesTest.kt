import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.deleteExisting
import kotlin.io.path.div
import kotlin.io.path.moveTo
import kotlin.io.path.pathString
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class StatementOfChangesTest {

    @TempDir
    private lateinit var repository: Path

    @Test
    fun `the statement names JetBrains' commit and each file that differs from it`() {
        git("init", "--quiet")
        (repository / "kept.txt").writeText("kept")
        (repository / "changed.txt").writeText("as JetBrains wrote it")
        (repository / "removed.txt").writeText("removed")
        (repository / "old name.txt").writeText("a text that only moves\n".repeat(20))
        commitAll()
        git("update-ref", "refs/remotes/origin/main", "HEAD")
        val upstreamCommit = git("rev-parse", "HEAD").trim()

        (repository / "changed.txt").writeText("as we wrote it")
        (repository / "removed.txt").deleteExisting()
        (repository / "old name.txt").moveTo(repository / "new näme.txt")
        (repository / "added.txt").writeText("added")
        commitAll()

        assertEquals(
            """

            It is based on this commit of JetBrains:
                $upstreamCommit

            Files of JetBrains that were changed: 2
                changed.txt
                new näme.txt

            Files of JetBrains that were removed: 1
                removed.txt

            Files that were added: 1
                added.txt

            """.trimIndent(),
            describeChangesSinceUpstream(repository),
        )
    }

    @Test
    fun `a checkout without JetBrains' branch says what is missing`() {
        git("init", "--quiet")
        (repository / "file.txt").writeText("file")
        commitAll()

        val failure = assertFailsWith<IllegalStateException> { describeChangesSinceUpstream(repository) }

        assertContains(failure.message.orEmpty(), "origin/main")
    }

    private fun commitAll() {
        git("add", "--all")
        git("commit", "--quiet", "--message", "Commit")
    }

    private fun git(vararg arguments: String): String {
        val command = listOf(
            "git", "-C", repository.pathString,
            "-c", "user.name=Test", "-c", "user.email=test@example.com", "-c", "commit.gpgSign=false",
            "-c", "core.hooksPath=/dev/null",
            *arguments,
        )
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        val output = process.inputStream.readAllBytes().decodeToString()
        assertEquals(0, process.waitFor(), output)
        return output
    }
}
