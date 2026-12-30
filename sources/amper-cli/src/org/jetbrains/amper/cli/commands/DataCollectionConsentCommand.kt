/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.cli.commands

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.core.terminal

private const val NO_STATISTICS_MESSAGE = "This build of the Kotlin Toolchain sends no usage statistics."

internal class DataCollectionConsentCommand : AmperSubcommand(name = "data-collection-consent") {

    override val hiddenFromHelp: Boolean = true

    init {
        subcommands(["give", "revoke", "show"].map(::NoStatisticsCommand))
    }

    override fun help(context: Context): String = NO_STATISTICS_MESSAGE

    override suspend fun run() = Unit
}

private class NoStatisticsCommand(name: String) : AmperSubcommand(name) {

    override fun help(context: Context): String = NO_STATISTICS_MESSAGE

    override suspend fun run() {
        terminal.println(NO_STATISTICS_MESSAGE)
    }
}
