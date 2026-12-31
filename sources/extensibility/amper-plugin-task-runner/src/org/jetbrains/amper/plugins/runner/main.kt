package org.jetbrains.amper.plugins.runner

import java.io.IOException
import java.net.UnixDomainSocketAddress
import java.nio.channels.SocketChannel
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    Runtime.getRuntime().addShutdownHook(thread(start = false, block = ::endChildProcesses))
    val connection = PluginTaskConnection(SocketChannel.open(UnixDomainSocketAddress.of(args.single())))
    try {
        runRequestedTasks(connection)
    } catch (_: IOException) {
        exitProcess(0)
    } catch (e: Throwable) {
        e.printStackTrace()
        exitProcess(1)
    }
}

private fun runRequestedTasks(connection: PluginTaskConnection): Nothing {
    val events = PluginTaskEvents(connection)
    while (true) {
        val request = connection.receive(PluginTaskRequest.serializer())
        val _ = thread(name = request.taskId) {
            events.send(runPluginTask(request, onOutput = events::send))
        }
    }
}

private fun endChildProcesses() {
    val processes = ProcessHandle.current().descendants().toList()
    processes.forEach { it.destroy() }
    val allEnded = CompletableFuture.allOf(*processes.map { it.onExit() }.toTypedArray())
    val _ = allEnded.completeOnTimeout(null, 1, TimeUnit.SECONDS).join()
    processes.forEach { it.destroyForcibly() }
}
