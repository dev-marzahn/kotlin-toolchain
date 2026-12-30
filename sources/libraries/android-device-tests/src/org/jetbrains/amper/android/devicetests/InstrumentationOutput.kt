package org.jetbrains.amper.android.devicetests

import org.jetbrains.amper.android.devicetests.RunFailure.Reason
import org.jetbrains.amper.processes.output.ProcessOutputListener
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val STATUS = "INSTRUMENTATION_STATUS: "
private const val STATUS_CODE = "INSTRUMENTATION_STATUS_CODE: "
private const val RESULT = "INSTRUMENTATION_RESULT: "
private const val END_CODE = "INSTRUMENTATION_CODE: "
private const val ENDED_NORMALLY = "-1"
private const val RUNNER_SUMMARY = "stream"

internal class InstrumentationOutput(private val onEvent: (TestEvent) -> Unit) : ProcessOutputListener {

    private val values = mutableMapOf<String, String>()
    private var lastKey: String? = null
    private val otherStdout = StringBuilder()
    private val stderr = StringBuilder()

    private var announcedTests = 0
    private var running: RunningTest? = null
    private val results = mutableListOf<TestResult>()
    private var crashStackTrace: String? = null
    private var endCode: String? = null

    val hasEnded: Boolean get() = endCode != null

    override fun onStdoutLine(line: String, pid: Long) {
        when {
            line.startsWith(STATUS) -> readValue(line.removePrefix(STATUS))
            line.startsWith(RESULT) -> readValue(line.removePrefix(RESULT))
            line.startsWith(STATUS_CODE) -> {
                readStatus(line.removePrefix(STATUS_CODE).trim())
                values.clear()
                lastKey = null
            }
            line.startsWith(END_CODE) -> endCode = line.removePrefix(END_CODE).trim()
            else -> readContinuation(line)
        }
    }

    override fun onStderrLine(line: String, pid: Long) {
        stderr.appendLine(line)
    }

    private fun readValue(assignment: String) {
        val key = assignment.substringBefore('=')
        values[key] = assignment.substringAfter('=')
        lastKey = key
    }

    private fun readContinuation(line: String) {
        val key = lastKey
        if (key == null) {
            otherStdout.appendLine(line)
        } else {
            values[key] += "\n$line"
        }
    }

    private fun readStatus(code: String) {
        val stackTrace = values["stack"].orEmpty().trim()
        val processCrashed = values["stream"].orEmpty().trimStart().startsWith("Process crashed")
        if (processCrashed) {
            crashStackTrace = stackTrace
        }
        val className = values["class"]
        val methodName = values["test"]
        if (className == null || methodName == null) {
            values["Error"]?.let(otherStdout::appendLine)
            return
        }
        val test = TestId(className, methodName.takeUnless { it == METHOD_NAME_OF_WHOLE_CLASS })
        when (code) {
            "1" -> start(test)
            "0" -> finish(test, TestStatus.Passed)
            "-1", "-2" -> finish(
                test,
                if (processCrashed) TestStatus.Error(stackTrace) else TestStatus.Failed(stackTrace),
            )
            "-3" -> finish(test, TestStatus.Skipped(reason = null))
            "-4" -> finish(test, TestStatus.Skipped(values["stack"]))
        }
    }

    private fun start(test: TestId) {
        announcedTests = values["numtests"]?.toIntOrNull() ?: announcedTests
        running = RunningTest(test, TimeSource.Monotonic.markNow())
        onEvent(TestEvent.Started(test))
    }

    private fun finish(test: TestId, status: TestStatus) {
        val started = running?.takeIf { it.test == test } ?: return
        running = null
        val result = TestResult(test, started.startedAt.elapsedNow(), status)
        results += result
        onEvent(TestEvent.Finished(result))
    }

    fun toTestRun(serialNumber: String, deviceIsLost: Boolean): TestRun {
        val interruption = interruption(serialNumber, deviceIsLost)
        val interruptedTest = running
        if (interruption != null && interruptedTest != null) {
            finish(interruptedTest.test, TestStatus.Error(interruption.message))
        }
        return TestRun(results.toList(), interruption ?: verdict())
    }

    private fun interruption(serialNumber: String, deviceIsLost: Boolean): RunFailure? = when {
        deviceIsLost -> RunFailure(
            Reason.DeviceLost,
            "The device $serialNumber went away or stopped answering ${progress()}.",
        )
        "shortMsg" in values || crashStackTrace != null -> RunFailure(
            Reason.ProcessCrashed,
            "The test process crashed ${progress()}. " +
                    "The device's log may say more: adb -s $serialNumber logcat -b crash -d${details()}",
        )
        endCode != ENDED_NORMALLY || running != null || RUNNER_SUMMARY !in values -> RunFailure(
            Reason.EndedEarly,
            "The device ended the run ${progress()}, with ${results.size} of $announcedTests tests finished.${details()}",
        )
        else -> null
    }

    private fun progress(): String {
        val interruptedTest = running?.test ?: results.lastOrNull { it.status is TestStatus.Error }?.test
        return when {
            interruptedTest != null -> "while $interruptedTest was running"
            results.isEmpty() -> "before the first test"
            else -> "after ${results.last().test}"
        }
    }

    private fun details(): String =
        listOfNotNull(values["shortMsg"], values["longMsg"], crashStackTrace, "$otherStdout", "$stderr")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString("") { "\n$it" }

    private fun verdict(): RunFailure? {
        val failed = results.filter { it.status is TestStatus.Failed }
        return when {
            failed.isNotEmpty() -> RunFailure(
                Reason.TestsFailed,
                "${failed.size} of ${results.size} tests failed:\n${failed.joinToString("\n") { "- ${it.test}" }}",
            )
            results.isEmpty() -> RunFailure(Reason.NoTestRan, "No test ran: there is none, or none matches the selection.")
            results.all { it.status is TestStatus.Skipped } -> RunFailure(
                Reason.NoTestRan,
                "No test ran: every selected test was skipped by an assumption or @Ignore.",
            )
            else -> null
        }
    }
}

private class RunningTest(val test: TestId, val startedAt: TimeMark)
