package org.jetbrains.amper.compilation.compiler

import org.jetbrains.amper.cli.lazyload.findDistributionFile
import org.jetbrains.amper.frontend.schema.DefaultVersions
import org.jetbrains.amper.frontend.schema.DiscouragedDirectDefaultVersionAccess
import org.jetbrains.amper.frontend.schema.KotlinVersion
import org.jetbrains.amper.system.info.OsFamily
import java.nio.file.Path

@OptIn(DiscouragedDirectDefaultVersionAccess::class)
internal val bundledKotlinVersion = KotlinVersion(DefaultVersions.kotlin)

internal fun findBundledExecutable(name: String): Path? =
    findDistributionFile("compilers/$name/" + if (OsFamily.current.isWindows) "$name.exe" else name)
