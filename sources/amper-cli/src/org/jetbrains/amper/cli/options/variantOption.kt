/*
 * Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.cli.options

import com.github.ajalt.clikt.core.ParameterHolder
import com.github.ajalt.clikt.parameters.options.option

internal fun ParameterHolder.variantOption(
    help: String,
) = option(
    "-v",
    "--variant",
    metavar = "<variant>",
    help = help,
)