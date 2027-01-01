/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.android.packaging

import com.android.manifmerger.ManifestMerger2
import com.android.manifmerger.ManifestMerger2.Invoker.Feature
import com.android.manifmerger.ManifestSystemProperty
import com.android.manifmerger.MergingReport
import com.android.utils.PositionXmlParser
import com.android.utils.StdLogger
import java.nio.file.Path
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.io.path.createParentDirectories
import kotlin.io.path.writeText

private const val FIRST_SDK_LOADING_NATIVE_LIBRARIES_FROM_APK = 23

private val xmlParserLogger: Logger = Logger.getLogger(PositionXmlParser::class.java.name)

data class AndroidAppIdentity(
    val namespace: String,
    val applicationId: String,
    val minSdk: Int,
    val targetSdk: Int,
    val debuggable: Boolean,
) {
    val storesNativeLibrariesUncompressed: Boolean get() = minSdk >= FIRST_SDK_LOADING_NATIVE_LIBRARIES_FROM_APK
}

data class AndroidAppVersion(val code: Int, val name: String)

class LibraryManifest(val libraryName: String, val file: Path)

class AppManifests(val main: Path, val overlay: Path?)

fun mergeManifests(
    app: AndroidAppIdentity,
    version: AndroidAppVersion,
    appManifests: AppManifests,
    libraryManifests: List<LibraryManifest>,
    output: Path,
    originsOfOutput: Path,
) {
    xmlParserLogger.level = Level.WARNING
    originsOfOutput.createParentDirectories()
    val merger = ManifestMerger2
        .newMerger(appManifests.main.toFile(), StdLogger(StdLogger.Level.ERROR), ManifestMerger2.MergeType.APPLICATION)
        .setNamespace(app.namespace)
        .withFeatures(*manifestFeatures(app))
        .setMergeReportFile(originsOfOutput.toFile())
    manifestOverrides(app, version).forEach { [property, value] -> merger.setOverride(property, value) }
    appManifests.overlay?.let { merger.addFlavorAndBuildTypeManifest(it.toFile()) }
    libraryManifests.forEach { merger.addLibraryManifest(it.libraryName, it.file.toFile()) }

    val report = merger.merge()
    if (report.result.isError) {
        throw AndroidPackagingException("Android manifest merging failed:\n${report.errorMessages()}")
    }
    output.createParentDirectories()
    output.writeText(report.getMergedDocument(MergingReport.MergedManifestKind.AAPT_SAFE) ?: report.mergedManifest())
}

private fun MergingReport.mergedManifest(): String =
    checkNotNull(getMergedDocument(MergingReport.MergedManifestKind.MERGED)) { "The merger returned no manifest" }

private fun MergingReport.errorMessages(): String = loggingRecords
    .filter { it.severity == MergingReport.Record.Severity.ERROR }
    .joinToString("\n") { it.toString() }

private fun manifestFeatures(app: AndroidAppIdentity): Array<Feature> = buildList {
    add(Feature.REMOVE_TOOLS_DECLARATIONS)
    add(Feature.MAKE_AAPT_SAFE)
    if (app.debuggable) add(Feature.DEBUGGABLE)
}.toTypedArray()

private fun manifestOverrides(
    app: AndroidAppIdentity,
    version: AndroidAppVersion,
): Map<ManifestSystemProperty, String> = mapOf(
    ManifestSystemProperty.Document.PACKAGE to app.applicationId,
    ManifestSystemProperty.Manifest.VERSION_CODE to version.code.toString(),
    ManifestSystemProperty.Manifest.VERSION_NAME to version.name,
    ManifestSystemProperty.UsesSdk.MIN_SDK_VERSION to app.minSdk.toString(),
    ManifestSystemProperty.UsesSdk.TARGET_SDK_VERSION to app.targetSdk.toString(),
    ManifestSystemProperty.Application.EXTRACT_NATIVE_LIBS to (!app.storesNativeLibrariesUncompressed).toString(),
)

fun writeLibraryManifest(namespace: String, minSdk: Int, output: Path) {
    output.createParentDirectories()
    output.writeText(
        """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$namespace">
                <uses-sdk android:minSdkVersion="$minSdk" />
            </manifest>
        """.trimIndent()
    )
}
