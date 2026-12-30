package org.jetbrains.amper.compilation.compiler

import org.jetbrains.amper.cli.lazyload.distributionRootOrNull
import org.jetbrains.amper.frontend.schema.DefaultVersions
import org.jetbrains.amper.frontend.schema.DiscouragedDirectDefaultVersionAccess
import org.jetbrains.amper.frontend.schema.KotlinVersion
import org.jetbrains.amper.system.info.OsFamily
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.exists

@OptIn(DiscouragedDirectDefaultVersionAccess::class)
internal val bundledKotlinVersion = KotlinVersion(DefaultVersions.kotlin)

internal val executablesRunOnThisMachine: Boolean
    get() = !System.getProperty("org.jetbrains.amper.withoutExecutables").toBoolean()

internal fun findBundledExecutable(name: String, distribution: Path? = distributionRootOrNull): Path? {
    if (distribution == null || !executablesRunOnThisMachine) return null
    val fileName = if (OsFamily.current.isWindows) "$name.exe" else name
    return (distribution / "compilers" / name / fileName).takeIf { it.exists() }
}
