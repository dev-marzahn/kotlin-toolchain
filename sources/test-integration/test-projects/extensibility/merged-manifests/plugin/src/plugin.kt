package com.example

import org.jetbrains.amper.plugins.Input
import org.jetbrains.amper.plugins.MergedManifests
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.TaskAction
import org.w3c.dom.Element
import java.nio.file.Path
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.io.path.createParentDirectories
import kotlin.io.path.writeLines
import kotlin.io.path.writeText

private const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"

@TaskAction
fun writeAppVersion(@Output file: Path) {
    file.createParentDirectories().writeText("versionName=1.2.3\nversionCode=1020300")
}

@TaskAction
fun checkPermissions(@Input manifests: MergedManifests, forbidden: List<String>) {
    val violations = manifests.manifests.flatMap { manifest ->
        val found = forbidden intersect readManifest(manifest.file).permissions().toSet()
        found.map { "The variant '${manifest.variant}' has the forbidden permission $it" }
    }
    check(violations.isEmpty()) { violations.joinToString("\n") }
}

@TaskAction
fun writeManifestReport(@Input manifests: MergedManifests, @Output report: Path) {
    println("writing the report")
    report.createParentDirectories().writeLines(
        manifests.manifests.map { manifest ->
            val root = readManifest(manifest.file)
            val version = "${root.android("versionCode")} ${root.android("versionName")}"
            "${manifest.variant}: $version ${root.permissions().sorted()} ${root.namesOf("activity")}"
        }
    )
}

private fun readManifest(file: Path): Element =
    DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        .newDocumentBuilder().parse(file.toFile()).documentElement

private fun Element.permissions(): List<String> = namesOf("uses-permission") + namesOf("uses-permission-sdk-23")

private fun Element.namesOf(tag: String): List<String> {
    val elements = getElementsByTagName(tag)
    return List(elements.length) { (elements.item(it) as Element).android("name") }
}

private fun Element.android(attribute: String): String = getAttributeNS(ANDROID_NAMESPACE, attribute)
