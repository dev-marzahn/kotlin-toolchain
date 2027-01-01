/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.cli

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.schema.desktopApp
import org.jetbrains.amper.system.info.OsFamily

private const val ONLY_FOR_DESKTOP_APPS =
    "The 'dmg' package format is only supported for modules with the 'settings.jvm.desktopApp' setting"

internal fun checkDmgPackagingIsPossible(projectModules: List<AmperModule>, explicitModules: Set<AmperModule>?) {
    val otherModule = explicitModules?.firstOrNull { it.desktopApp == null }
    if (otherModule != null) {
        userReadableError("$ONLY_FOR_DESKTOP_APPS, but module '${otherModule.userReadableName}' doesn't have it.")
    }
    if (projectModules.none { it.desktopApp != null }) {
        userReadableError("$ONLY_FOR_DESKTOP_APPS, but there are no such modules in the project.")
    }
    if (!OsFamily.current.isMac) {
        userReadableError("The 'dmg' package format requires macOS. A DMG can't be made on ${OsFamily.current}.")
    }
}
