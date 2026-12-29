package org.jetbrains.amper.nativecompiler

import org.jetbrains.kotlin.cli.common.arguments.CommonCompilerArguments
import java.io.File

internal class SourceFragments(
    private val sourcesByFragment: Map<String, List<File>>,
    private val refinedByFragment: Map<String, List<String>>,
) {
    private val fragmentBySource: Map<File, String> =
        sourcesByFragment.flatMap { [fragment, sources] -> sources.map { it to fragment } }.toMap()

    fun sourcesRefining(sources: Collection<File>): Set<File> = sources
        .mapNotNullTo(mutableSetOf()) { fragmentBySource[it] }
        .flatMapTo(mutableSetOf(), ::fragmentsRefining)
        .flatMapTo(mutableSetOf()) { sourcesByFragment[it].orEmpty() }

    fun isRefined(source: File): Boolean = fragmentBySource[source]?.let(::fragmentsRefining).orEmpty().isNotEmpty()

    private fun fragmentsRefining(fragment: String): Set<String> {
        val direct = refinedByFragment.filterValues { fragment in it }.keys
        return direct + direct.flatMap(::fragmentsRefining)
    }

    companion object {
        fun from(arguments: CommonCompilerArguments): SourceFragments = SourceFragments(
            sourcesByFragment = groupByPrefix(arguments.fragmentSources).mapValues { it.value.map(::File) },
            refinedByFragment = groupByPrefix(arguments.fragmentRefines),
        )

        private fun groupByPrefix(values: Array<String>?): Map<String, List<String>> =
            values.orEmpty().groupBy({ it.substringBefore(':') }, { it.substringAfter(':') })
    }
}
