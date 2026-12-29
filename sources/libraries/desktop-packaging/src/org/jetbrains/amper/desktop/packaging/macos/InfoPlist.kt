package org.jetbrains.amper.desktop.packaging.macos

import org.jetbrains.amper.desktop.packaging.DesktopApp
import java.time.Year

internal fun infoPlist(app: DesktopApp, bundleId: String): String {
    val entries = mapOf(
        "LSMinimumSystemVersion" to "10.13",
        "CFBundleDevelopmentRegion" to "English",
        "CFBundleAllowMixedLocalizations" to "true",
        "CFBundleExecutable" to app.name,
        "CFBundleIconFile" to "${app.name}.icns",
        "CFBundleIdentifier" to bundleId,
        "CFBundleInfoDictionaryVersion" to "6.0",
        "CFBundleName" to app.name,
        "CFBundlePackageType" to "APPL",
        "CFBundleShortVersionString" to app.version,
        "LSApplicationCategoryType" to "Unknown",
        "CFBundleVersion" to app.version,
        "NSHumanReadableCopyright" to "Copyright (C) ${Year.now()}",
        "NSSupportsAutomaticGraphicsSwitching" to "true",
        "NSHighResolutionCapable" to "true",
    )
    return plist(entries.mapValues { "<string>${it.value.escapeXml()}</string>" })
}

internal fun plist(xmlValues: Map<String, String>): String = buildString {
    appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
    appendLine("""<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "https://www.apple.com/DTDs/PropertyList-1.0.dtd">""")
    appendLine("""<plist version="1.0">""")
    appendLine("  <dict>")
    xmlValues.forEach { (key, value) ->
        appendLine("    <key>$key</key>")
        appendLine("    $value")
    }
    appendLine("  </dict>")
    appendLine("</plist>")
}

private fun String.escapeXml(): String = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
