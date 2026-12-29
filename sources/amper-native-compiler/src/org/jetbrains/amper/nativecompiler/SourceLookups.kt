package org.jetbrains.amper.nativecompiler

import org.jetbrains.kotlin.config.Services
import org.jetbrains.kotlin.incremental.LookupStorage
import org.jetbrains.kotlin.incremental.LookupTrackerImpl
import org.jetbrains.kotlin.incremental.components.LookupTracker
import java.io.File

internal fun interface SourceLookups {
    fun sourcesLookingUp(symbols: DeclaredSymbols): Sequence<File>
}

internal class RecordedLookups(private val storage: LookupStorage) : SourceLookups {
    override fun sourcesLookingUp(symbols: DeclaredSymbols): Sequence<File> =
        symbols.visibleByName.asSequence().flatMap(storage::get).map(::File)
}

internal class TrackedLookups(services: Services) : SourceLookups {
    private val lookups = (services[LookupTracker::class.java] as LookupTrackerImpl).lookups

    override fun sourcesLookingUp(symbols: DeclaredSymbols): Sequence<File> =
        lookups.entrySet().asSequence().filter { it.key in symbols }.flatMap { it.value }.map(::File)
}
