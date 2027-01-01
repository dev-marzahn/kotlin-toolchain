package org.jetbrains.amper.android.packaging

import java.nio.file.Path

fun deviceTestManifest(runner: String, targetApplicationId: String, testedApplicationId: String?): String {
    val queries = testedApplicationId?.let { """<queries><package android:name="$it" /></queries>""" }.orEmpty()
    return """
        <?xml version="1.0" encoding="utf-8"?>
        <manifest xmlns:android="http://schemas.android.com/apk/res/android">
            $queries
            <application />
            <instrumentation android:name="$runner" android:targetPackage="$targetApplicationId" />
        </manifest>
    """.trimIndent()
}

fun deviceTestAppManifests(generatedManifest: Path, moduleManifest: Path?): AppManifests =
    if (moduleManifest == null) {
        AppManifests(main = generatedManifest, overlay = null)
    } else {
        AppManifests(main = moduleManifest, overlay = generatedManifest)
    }
