package org.jetbrains.amper.dependency.resolution

import org.jetbrains.gradle.module.metadata.format.Capability
import org.jetbrains.gradle.module.metadata.format.Variant

private val legacyGroups = mapOf("org.apache.groovy" to "org.codehaus.groovy")

internal fun Variant.declaresLegacyGroupOf(library: Capability): Boolean {
    val legacyGroup = legacyGroups[library.group] ?: return false
    return library in capabilities && library.copy(group = legacyGroup) in capabilities
}
