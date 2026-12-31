package com.example

import org.jetbrains.amper.plugins.Classpath
import org.jetbrains.amper.plugins.CompilationArtifact
import org.jetbrains.amper.plugins.Input
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.PlatformClasspaths
import org.jetbrains.amper.plugins.PlatformSources
import org.jetbrains.amper.plugins.TaskAction
import java.net.URLClassLoader
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.name
import kotlin.io.path.writeLines

private val classesToFind = listOf(
    "android.app.Activity",
    "androidx.core.app.ActivityCompat",
    "com.example.app.App",
    "com.example.app.R",
    "com.example.lib.Shared",
    "kotlin.test.AssertionsKt",
)

@TaskAction
fun printPlatformClasspaths(@Input classpaths: PlatformClasspaths, @Input sources: PlatformSources) {
    println("elements=${classpaths.classpaths.size}")
    for (classpath in classpaths.classpaths) {
        val directories = sources.sources
            .single { it.platform == classpath.platform && it.compilation == classpath.compilation }
            .sourceDirectories.map { it.name }
        println("${classpath.platform} ${classpath.compilation} $directories has ${classesIn(classpath.resolvedFiles)}")
    }
}

@TaskAction
fun writeClasspathReport(@Input classpaths: PlatformClasspaths, @Output report: Path) {
    println("writing the report")
    report.createParentDirectories().writeLines(classpaths.classpaths.flatMap { classesIn(it.resolvedFiles) })
}

@TaskAction
fun printCompilationArtifact(@Input artifact: CompilationArtifact) {
    println("artifact has ${classesIn(listOf(artifact.artifact))}")
}

@TaskAction
fun printClasspath(@Input classpath: Classpath) {
    println("classpath has ${classesIn(classpath.resolvedFiles)}")
}

private fun classesIn(files: List<Path>): List<String> =
    URLClassLoader(files.map { it.toUri().toURL() }.toTypedArray(), null).use { classLoader ->
        classesToFind.filter { classLoader.findResource("${it.replace('.', '/')}.class") != null }
            .map { it.substringAfterLast('.') }
    }
