import java.io.InputStream
import java.nio.file.Path
import java.util.zip.ZipInputStream
import kotlin.io.path.extension
import kotlin.io.path.inputStream
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.isRegularFile
import kotlin.io.path.relativeTo
import kotlin.io.path.walk

internal const val SCANNED_BLOCK_SIZE = 1 shl 20
private const val SHOWN_CLASSES_PER_FILE = 5

private val libraryPackages = ["com.jetbrains.cidr.", "com.jetbrains.apple.sdk."]
private val libraryClassName =
    Regex(libraryPackages.joinToString("|", prefix = "(?:", postfix = ")") { Regex.escape(it) } + """[\w.$]*""")

internal fun checkNoXcodeLibrary(distributionDir: Path) {
    val findings = distributionDir.walk()
        .filter { it.isRegularFile() }
        .associate { it.relativeTo(distributionDir).invariantSeparatorsPathString to libraryClassesIn(it) }
        .filterValues { it.isNotEmpty() }
    check(findings.isEmpty()) {
        "The archive must not contain JetBrains' Xcode library, which only JetBrains may distribute. Found in " +
                "$distributionDir:\n" + findings.entries.joinToString("\n") { [file, classes] -> describe(file, classes) }
    }
}

private fun describe(file: String, classes: Set<String>): String {
    val shown = classes.take(SHOWN_CLASSES_PER_FILE).joinToString("\n") { "    $it" }
    return "$file, ${classes.size} classes, such as:\n$shown"
}

private fun libraryClassesIn(file: Path): Set<String> = file.inputStream().use {
    if (file.extension == "jar") libraryClassesInJar(it) else libraryClassesInExecutable(it)
}

private fun libraryClassesInJar(jar: InputStream): Set<String> = buildSet {
    val zip = ZipInputStream(jar.buffered())
    for (entry in generateSequence { zip.nextEntry }) {
        val className = entry.name.removeSuffix(".class").replace('/', '.')
        when {
            entry.name.endsWith(".jar") -> addAll(libraryClassesInJar(zip))
            entry.name.endsWith(".class") && libraryPackages.any { it in className } -> add(className)
        }
    }
}

private fun libraryClassesInExecutable(executable: InputStream): Set<String> = buildSet {
    val longestPackage = libraryPackages.maxOf { it.length }
    var endOfPreviousBlock = ""
    for (block in generateSequence { executable.readNBytes(SCANNED_BLOCK_SIZE).takeIf { it.isNotEmpty() } }) {
        val text = endOfPreviousBlock + block.toString(Charsets.ISO_8859_1)
        addAll(libraryClassName.findAll(text).map { it.value })
        endOfPreviousBlock = text.takeLast(longestPackage)
    }
}
