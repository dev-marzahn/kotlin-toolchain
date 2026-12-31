/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.compose.reload

import org.jetbrains.amper.frontend.dr.resolver.AmperResolutionSettings

/**
 * Project context for [HotReloadLoop] needs.
 */
interface HotReloadProjectContext {
    val resolutionSettings: AmperResolutionSettings
}
