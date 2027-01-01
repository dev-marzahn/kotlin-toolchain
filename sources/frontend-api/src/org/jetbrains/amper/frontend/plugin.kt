/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.frontend

import org.jetbrains.amper.plugins.schema.model.PluginData

interface AmperPlugin {
    val source: AmperPluginSource

    /**
     * Plugin ID.
     *
     * Guaranteed to be unique within the project.
     */
    val id: PluginData.Id
}
