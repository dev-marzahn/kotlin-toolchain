/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.plugins.runner

import java.lang.reflect.InvocationTargetException
import java.net.URLClassLoader
import kotlin.reflect.jvm.kotlinFunction

internal fun runPluginTask(
    request: PluginTaskRequest,
    onOutput: (PluginTaskEvent.OutputLine) -> Unit,
): PluginTaskEvent.Finished = try {
    StandardStreamsCapture.capturing(
        onStdoutLine = { onOutput(PluginTaskEvent.StdoutLine(request.taskId, it)) },
        onStderrLine = { onOutput(PluginTaskEvent.StderrLine(request.taskId, it)) },
    ) {
        callAction(request)
    }
    PluginTaskEvent.Finished(request.taskId, failure = null)
} catch (e: InvocationTargetException) {
    context(request) {
        elideSystemStackTracePart(e.targetException)
    }
    PluginTaskEvent.Finished(request.taskId, failure = e.targetException.stackTraceToString())
} catch (e: Throwable) {
    PluginTaskEvent.Finished(request.taskId, failure = e.stackTraceToString())
}

private fun callAction(request: PluginTaskRequest) {
    val classLoader = URLClassLoader(
        request.taskId,
        request.classpath.map { it.toUri().toURL() }.toTypedArray(),
        ClassLoader.getPlatformClassLoader(),
    )
    Thread.currentThread().contextClassLoader = classLoader

    val actionFacade = classLoader.loadClass(request.actionClassName)
    val action = actionFacade.methods.first { it.name == request.actionFunctionName }.kotlinFunction!!
    val objects = createPluginObjects(request.values, classLoader)
    val _ = action.callBy(
        request.arguments.entries.associate { [name, index] ->
            action.parameters.first { it.name == name } to objects[index]
        }
    )
}

context(request: PluginTaskRequest)
private fun elideSystemStackTracePart(throwable: Throwable) {
    val stackTrace = throwable.stackTrace.toList()

    throwable.stackTrace = stackTrace.subList(
        fromIndex = 0,
        toIndex = stackTrace.indexOfLast { it.classLoaderName == request.taskId } + 1,
    ).map { it.withoutClassloaderName() }.toTypedArray()

    throwable.cause?.let { elideSystemStackTracePart(it) }
}

private fun StackTraceElement.withoutClassloaderName() = StackTraceElement(
    null,
    moduleName,
    moduleVersion,
    className,
    methodName,
    fileName,
    lineNumber,
)
