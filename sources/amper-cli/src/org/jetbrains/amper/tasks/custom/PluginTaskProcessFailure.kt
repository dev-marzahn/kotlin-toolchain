package org.jetbrains.amper.tasks.custom

import org.jetbrains.amper.cli.SoftTaskFailureAggregator
import org.jetbrains.amper.cli.SoftTaskFailureException
import org.jetbrains.amper.cli.UserReadableError

internal class PluginTaskProcessFailure(private val taskId: String, private val reason: String) :
    SoftTaskFailureException() {

    override val message: String get() = reason

    override val aggregator: SoftTaskFailureAggregator = SameReason(reason)

    private data class SameReason(val reason: String) : SoftTaskFailureAggregator {
        override fun aggregate(exceptions: List<SoftTaskFailureException>): UserReadableError {
            val taskIds = exceptions.filterIsInstance<PluginTaskProcessFailure>().map { it.taskId }.sorted()
            val taskOrTasks = if (taskIds.size == 1) "Task" else "Tasks"
            return UserReadableError("$taskOrTasks ${taskIds.joinToString { "'$it'" }} failed: $reason", exitCode = 1)
        }
    }
}
