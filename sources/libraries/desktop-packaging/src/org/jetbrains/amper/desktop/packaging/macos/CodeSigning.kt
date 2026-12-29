package org.jetbrains.amper.desktop.packaging.macos

import org.jetbrains.amper.desktop.packaging.runPackagingTool
import java.nio.file.LinkOption
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.div
import kotlin.io.path.isExecutable
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.walk
import kotlin.io.path.writeText

private val entitlementsOfJavaRuntime: List<String> = [
    "com.apple.security.cs.allow-jit",
    "com.apple.security.cs.allow-unsigned-executable-memory",
    "com.apple.security.cs.disable-library-validation",
]

internal suspend fun signAdHoc(app: Path, entitlements: Path) {
    entitlements.writeText(plist(entitlementsOfJavaRuntime.associateWith { "<true/>" }))
    val runtime = app / "Contents/runtime"
    val runtimeBinaries = runtime.walk().filter { it.isSignable() }.map { it.pathString }.sorted()
    val options = listOf("--force", "--sign", "-", "--options", "runtime", "--entitlements", entitlements.pathString)
    val innermostFirst = runtimeBinaries + runtime.pathString + app.pathString
    runPackagingTool(Path("/usr/bin/codesign"), options + innermostFirst)
}

private fun Path.isSignable(): Boolean =
    isRegularFile(LinkOption.NOFOLLOW_LINKS) && (isExecutable() || name.endsWith(".dylib") || name.endsWith(".jnilib"))
