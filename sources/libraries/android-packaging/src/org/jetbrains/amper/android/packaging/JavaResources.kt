package org.jetbrains.amper.android.packaging

import com.android.zipflinger.BytesSource
import com.android.zipflinger.ZipArchive
import java.nio.file.FileSystems
import java.nio.file.Path
import java.nio.file.PathMatcher
import java.util.zip.Deflater
import java.util.zip.ZipFile
import kotlin.io.path.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.isDirectory
import kotlin.io.path.pathString
import kotlin.io.path.readBytes
import kotlin.io.path.relativeTo
import kotlin.io.path.walk

private val defaultExcludes = listOf(
    "/META-INF/LICENSE", "/META-INF/LICENSE.txt", "/META-INF/NOTICE", "/META-INF/NOTICE.txt",
    "/META-INF/MANIFEST.MF", "/META-INF/*.DSA", "/META-INF/*.EC", "/META-INF/*.SF", "/META-INF/*.RSA",
    "/META-INF/maven/**", "/META-INF/proguard/*", "/META-INF/com.android.tools/**",
    "/LICENSE", "/LICENSE.txt", "/NOTICE", "/NOTICE.txt",
    "**/.svn/**", "**/CVS/**", "**/SCCS/**", "**/.*/**", "**/.*", "**/*~", "**/thumbs.db", "**/picasa.ini",
    "**/about.html", "**/package.html", "**/overview.html", "**/_*", "**/_*/**", "**/protobuf.meta",
    "**/*.kotlin_metadata",
)

private val defaultMerges = listOf("/META-INF/services/**", "jacoco-agent.properties")

private val defaultPickFirsts = listOf("/META-INF/*.kotlin_module")

private val nonResourceSuffixes = listOf(".class", ".java", ".so")

data class JavaResourceRules(val excludes: List<String>, val merges: List<String>, val pickFirsts: List<String>) {
    private val excluded = PathPatterns(defaultExcludes + excludes)
    private val merged = PathPatterns(defaultMerges + merges)
    private val pickedFirst = PathPatterns(defaultPickFirsts + pickFirsts)

    internal fun isExcluded(entryName: String) = entryName in excluded
    internal fun isMerged(entryName: String) = entryName in merged
    internal fun isPickedFirst(entryName: String) = entryName in pickedFirst
}

private class PathPatterns(patterns: List<String>) {
    private val matchers: List<PathMatcher> = patterns.map { pattern ->
        val anchored = if (pattern.startsWith("/") || pattern.startsWith("**")) pattern else "/$pattern"
        FileSystems.getDefault().getPathMatcher("glob:$anchored")
    }

    operator fun contains(entryName: String): Boolean {
        val path = Path("/$entryName")
        return matchers.any { it.matches(path) }
    }
}

class JavaResourceMerger(private val rules: JavaResourceRules) {
    private class Entry(val origin: String, val content: ByteArray)

    private val entriesByName = sortedMapOf<String, List<Entry>>()

    fun addAll(root: Path) {
        if (root.isDirectory()) addDirectory(root) else addArchive(root)
    }

    fun add(name: String, origin: String, readContent: () -> ByteArray) {
        if (nonResourceSuffixes.any(name::endsWith) || rules.isExcluded(name)) return
        val existing = entriesByName[name].orEmpty()
        when {
            existing.isEmpty() || rules.isMerged(name) -> entriesByName[name] = existing + Entry(origin, readContent())
            rules.isPickedFirst(name) -> Unit
            else -> throw duplicateResource(name, listOf(existing.first().origin, origin))
        }
    }

    fun writeTo(output: Path) {
        output.createParentDirectories()
        output.deleteIfExists()
        ZipArchive(output).use { archive ->
            entriesByName.forEach { [name, entries] ->
                archive.add(BytesSource(entries.concatenated(), name, Deflater.BEST_SPEED))
            }
        }
    }

    private fun List<Entry>.concatenated(): ByteArray = when (size) {
        1 -> single().content
        else -> joinToString("\n") { it.content.decodeToString().removeSuffix("\n") }.encodeToByteArray()
    }

    private fun addDirectory(root: Path) {
        root.walk().sorted().forEach { file ->
            add(file.relativeTo(root).joinToString("/"), root.pathString) { file.readBytes() }
        }
    }

    private fun addArchive(archive: Path) {
        ZipFile(archive.toFile()).use { zip ->
            zip.entries().asSequence().filterNot { it.isDirectory }.forEach { entry ->
                add(entry.name, archive.pathString) { zip.getInputStream(entry).use { it.readBytes() } }
            }
        }
    }
}

private fun duplicateResource(name: String, origins: List<String>) = AndroidPackagingException(
    "${origins.size} files found with path '$name' from:\n" +
            origins.joinToString("\n") { "  - $it" } +
            "\nAdd the path to 'excludes', 'merges' or 'pickFirsts' in 'settings.android.resourcePackaging'."
)
