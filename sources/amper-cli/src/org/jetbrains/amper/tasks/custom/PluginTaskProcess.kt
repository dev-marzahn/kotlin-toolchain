package org.jetbrains.amper.tasks.custom

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.slf4j.MDCContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.amper.ProcessRunner
import org.jetbrains.amper.cli.lazyload.ExtraClasspath
import org.jetbrains.amper.cli.lazyload.distributionRoot
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.jdk.provisioning.Jdk
import org.jetbrains.amper.jdk.provisioning.JdkProvider
import org.jetbrains.amper.jvm.FreestandingJdkProvisioning
import org.jetbrains.amper.jvm.getDefaultJdk
import org.jetbrains.amper.plugins.runner.PluginTaskConnection
import org.jetbrains.amper.plugins.runner.PluginTaskEvent
import org.jetbrains.amper.plugins.runner.PluginTaskRequest
import org.jetbrains.amper.processes.ArgsMode
import org.jetbrains.amper.processes.ExitCode
import org.jetbrains.amper.processes.ProcessInput
import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.processes.runJava
import java.io.IOException
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.channels.ClosedChannelException
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import kotlin.io.path.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.pathString
import kotlin.time.Duration.Companion.seconds

private val timeToEndByItself = 2.seconds
private const val longestDirLengthForSocketPaths = 70

internal class PluginTaskProcesses(private val processRunner: ProcessRunner, private val jdkProvider: JdkProvider) {
    private val mutex = Mutex()
    private val latestProcessByExecutionId = mutableMapOf<String, PluginTaskProcess>()

    context(_: TaskGraphExecutionContext)
    suspend fun run(
        request: PluginTaskRequest,
        onOutput: (PluginTaskEvent.OutputLine) -> Unit,
    ): PluginTaskEvent.Finished {
        val process = try {
            runningProcess()
        } catch (e: IOException) {
            throw PluginTaskProcessFailure(
                taskId = request.taskId,
                reason = "The Java process for the tasks of plugins can't start: ${e.message}",
            )
        }
        return process.run(request, onOutput)
    }

    context(executionContext: TaskGraphExecutionContext)
    private suspend fun runningProcess(): PluginTaskProcess = mutex.withLock {
        val executionId = executionContext.executionUtils.executionId
        latestProcessByExecutionId[executionId]?.takeUnless { it.hasEnded }
            ?: startProcess().also { latestProcessByExecutionId[executionId] = it }
    }

    @OptIn(FreestandingJdkProvisioning::class)
    context(executionContext: TaskGraphExecutionContext)
    private suspend fun startProcess(): PluginTaskProcess {
        val jdk = context(executionContext.problemReporter, executionContext.eventSink) {
            jdkProvider.getDefaultJdk()
        }
        val process = processRunner.startPluginTaskProcess(jdk)
        withContext(NonCancellable) {
            executionContext.executionUtils.addPostGraphExecutionHook(process::stop)
        }
        return process
    }
}

private class StartedTask(val loggingContext: MDCContext, val onOutput: (PluginTaskEvent.OutputLine) -> Unit) {
    val finished = CompletableDeferred<PluginTaskEvent.Finished>()
}

private class PluginTaskProcess(
    private val connection: PluginTaskConnection,
    private val startedTasks: ConcurrentHashMap<String, StartedTask>,
    private val exitCode: Deferred<ExitCode>,
    private val exitCodeAfterLastEvent: Deferred<ExitCode>,
) {
    val hasEnded: Boolean get() = exitCodeAfterLastEvent.isCompleted

    suspend fun run(
        request: PluginTaskRequest,
        onOutput: (PluginTaskEvent.OutputLine) -> Unit,
    ): PluginTaskEvent.Finished {
        val task = StartedTask(MDCContext(), onOutput)
        startedTasks[request.taskId] = task
        try {
            withContext(Dispatchers.IO) { connection.send(PluginTaskRequest.serializer(), request) }
        } catch (_: IOException) {
            throw failureOf(request.taskId)
        }
        return select {
            task.finished.onAwait { it }
            exitCodeAfterLastEvent.onAwait { throw failureOf(request.taskId) }
        }
    }

    private suspend fun failureOf(taskId: String) = PluginTaskProcessFailure(
        taskId = taskId,
        reason = "The Java process for the tasks of plugins ended with exit code ${exitCodeAfterLastEvent.await()}",
    )

    suspend fun stop() {
        withContext(Dispatchers.IO) { connection.close() }
        withTimeoutOrNull(timeToEndByItself) { exitCode.join() }
        exitCode.cancelAndJoin()
        exitCodeAfterLastEvent.join()
    }
}

private suspend fun ProcessRunner.startPluginTaskProcess(jdk: Jdk): PluginTaskProcess {
    val scope = CoroutineScope(
        currentCoroutineContext().minusKey(Job) + Dispatchers.IO + CoroutineName("plugin task process")
    )
    val socketDir = createSocketDir()
    try {
        val address = UnixDomainSocketAddress.of(socketDir / "socket")
        ServerSocketChannel.open(StandardProtocolFamily.UNIX).use { server ->
            server.bind(address)
            val exitCode = scope.async { runPluginTaskRunner(jdk, address) }
            val connection = try {
                PluginTaskConnection(server.acceptUnlessEnded(exitCode))
            } catch (e: Exception) {
                withContext(NonCancellable) { exitCode.cancelAndJoin() }
                throw e
            }
            val startedTasks = ConcurrentHashMap<String, StartedTask>()
            val exitCodeAfterLastEvent = scope.async {
                connection.passOnEvents(startedTasks)
                exitCode.await()
            }
            return PluginTaskProcess(connection, startedTasks, exitCode, exitCodeAfterLastEvent)
        }
    } finally {
        socketDir.deleteRecursively()
    }
}

private fun createSocketDir(): Path {
    val tempDir = Path(System.getProperty("java.io.tmpdir"))
    val parent = if (tempDir.pathString.length <= longestDirLengthForSocketPaths) tempDir else Path("/tmp")
    return createTempDirectory(parent, "kt")
}

private suspend fun ProcessRunner.runPluginTaskRunner(jdk: Jdk, address: UnixDomainSocketAddress): ExitCode = runJava(
    jdk = jdk,
    workingDir = Path("."),
    mainClass = "org.jetbrains.amper.plugins.runner.MainKt",
    classpath = ExtraClasspath.PLUGIN_TASK_RUNNER.findJarsInDistribution(),
    programArgs = [address.path.pathString],
    argsMode = ArgsMode.CommandLine,
    jvmArgs = ["@${distributionRoot / "kotlin-cli.args"}"],
    outputMode = ProcessOutputMode.Inherit,
    input = ProcessInput.Inherit,
).exitCode

private suspend fun ServerSocketChannel.acceptUnlessEnded(exitCode: Deferred<ExitCode>): SocketChannel {
    val _ = exitCode.invokeOnCompletion { close() }
    return try {
        runInterruptible(Dispatchers.IO) { accept() }
    } catch (_: ClosedChannelException) {
        currentCoroutineContext().ensureActive()
        throw IOException("it ended with exit code ${exitCode.await()}")
    }
}

private suspend fun PluginTaskConnection.passOnEvents(startedTasks: Map<String, StartedTask>) {
    while (true) {
        val event = try {
            receive(PluginTaskEvent.serializer())
        } catch (_: IOException) {
            return
        }
        val task = startedTasks.getValue(event.taskId)
        when (event) {
            is PluginTaskEvent.OutputLine -> withContext(task.loggingContext) { task.onOutput(event) }
            is PluginTaskEvent.Finished -> task.finished.complete(event)
        }
    }
}
