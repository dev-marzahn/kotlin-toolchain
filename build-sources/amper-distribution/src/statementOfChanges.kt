import org.jetbrains.amper.plugins.ExecutionAvoidance
import org.jetbrains.amper.plugins.Input
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.TaskAction
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.exists
import kotlin.io.path.pathString
import kotlin.io.path.readText
import kotlin.io.path.writeText

private const val upstreamBranch = "origin/main"

@TaskAction(ExecutionAvoidance.Disabled)
fun writeStatementOfChanges(@Input introduction: Path, @Output statement: Path) {
    val text = introduction.readText() + describeChangesSinceUpstream(repository = introduction.parent)
    val isUpToDate = statement.exists() && statement.readText() == text
    if (!isUpToDate) statement.createParentDirectories().writeText(text)
}

internal fun describeChangesSinceUpstream(repository: Path): String {
    val upstreamCommit = git(repository, "merge-base", "HEAD", upstreamBranch).trim()

    fun section(title: String, changeTypes: String): String {
        val files = git(
            repository, "diff", "--name-only", "-z", "--find-renames", "--diff-filter=$changeTypes", upstreamCommit,
        ).split('\u0000').filter { it.isNotEmpty() }
        return "\n$title: ${files.size}\n" + files.joinToString("") { "    $it\n" }
    }

    return "\nIt is based on this commit of JetBrains:\n    $upstreamCommit\n" +
            section("Files of JetBrains that were changed", changeTypes = "MRT") +
            section("Files of JetBrains that were removed", changeTypes = "D") +
            section("Files that were added", changeTypes = "A")
}

private fun git(repository: Path, vararg arguments: String): String {
    val command = listOf("git", "-C", repository.pathString, *arguments)
    val process = ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start()
    val output = process.inputStream.readAllBytes().decodeToString()
    val exitCode = process.waitFor()
    check(exitCode == 0) {
        "CHANGES.txt can't list what differs from JetBrains' version: '${command.joinToString(" ")}' failed with exit " +
                "code $exitCode. It needs the whole history and JetBrains' branch as $upstreamBranch"
    }
    return output
}
