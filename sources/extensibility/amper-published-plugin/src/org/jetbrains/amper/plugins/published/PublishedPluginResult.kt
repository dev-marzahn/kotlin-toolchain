package org.jetbrains.amper.plugins.published

sealed interface PublishedPluginResult {
    data class Read(val plugin: PublishedPlugin) : PublishedPluginResult

    data class BuiltWithOtherToolchain(val toolchainVersion: String) : PublishedPluginResult

    data object NotAPlugin : PublishedPluginResult
}
