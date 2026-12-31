package org.jetbrains.amper.plugins.runner

import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors

internal class PluginTaskEvents(private val connection: PluginTaskConnection) {
    private val threadThatPluginsCannotInterrupt = Executors.newSingleThreadExecutor(
        Thread.ofPlatform().daemon().name("plugin task events").inheritInheritableThreadLocals(false).factory()
    )

    fun send(event: PluginTaskEvent) {
        val _ = CompletableFuture.runAsync({ sendOrPrint(event) }, threadThatPluginsCannotInterrupt).join()
    }

    private fun sendOrPrint(event: PluginTaskEvent) = try {
        connection.send(PluginTaskEvent.serializer(), event)
    } catch (_: IOException) {
        printOutputOf(event)
    }
}

private fun printOutputOf(event: PluginTaskEvent) = when (event) {
    is PluginTaskEvent.StdoutLine -> println(event.line)
    is PluginTaskEvent.StderrLine -> System.err.println(event.line)
    is PluginTaskEvent.Finished -> Unit
}
