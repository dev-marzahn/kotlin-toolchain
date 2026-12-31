package recipes.check

import org.jetbrains.amper.plugins.Input
import org.jetbrains.amper.plugins.ModuleSources
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.TaskAction
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.readLines
import kotlin.io.path.walk
import kotlin.io.path.writeText

private const val longestLine = 120

@TaskAction
fun checkCodeStyle(@Input sources: ModuleSources, @Output report: Path) {
    val files = sources.sourceDirectories
        .filter { it.exists() }
        .flatMap { directory -> directory.walk().filter { it.extension == "kt" } }
    val findings = files.flatMap(::findingsIn)
    check(findings.isEmpty()) { findings.joinToString("\n") }
    report.createParentDirectories().writeText("${files.size} files checked\n")
}

private fun findingsIn(file: Path): List<String> = file.readLines().flatMapIndexed { index, line ->
    buildList {
        if (line.length > longestLine) add("$file:${index + 1}: longer than $longestLine characters")
        if (line.startsWith("import ") && line.endsWith(".*")) add("$file:${index + 1}: imports a whole package")
    }
}
