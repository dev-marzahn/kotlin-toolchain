package org.jetbrains.amper.android.devicetests

import org.jetbrains.amper.android.devicetests.RunFailure.Reason
import kotlin.time.Duration

data class TestRun(val results: List<TestResult>, val failure: RunFailure?) {

    internal val wasInterrupted: Boolean
        get() = failure?.reason in [Reason.ProcessCrashed, Reason.DeviceLost, Reason.EndedEarly]

    internal fun resultOf(onlyTest: TestId): TestResult = TestResult(
        test = onlyTest,
        duration = results.fold(Duration.ZERO) { total, result -> total + result.duration },
        status = results.map { it.status }.firstOrNull { it.isProblem }
            ?: failure?.takeIf { wasInterrupted }?.let { TestStatus.Error(it.message) }
            ?: results.firstOrNull { it.test in [onlyTest, onlyTest.copy(methodName = null)] }?.status
            ?: TestStatus.Error("The device listed $onlyTest, but never reported a result for it."),
    )
}

data class RunFailure(val reason: Reason, val message: String) {
    enum class Reason { TestsFailed, NoTestRan, ProcessCrashed, DeviceLost, EndedEarly }
}

internal fun List<TestResult>.verdict(): RunFailure? {
    val failed = filter { it.status.isProblem }
    return when {
        failed.isNotEmpty() -> RunFailure(
            Reason.TestsFailed,
            "${failed.size} of $size tests failed:\n${failed.joinToString("\n") { "- ${it.test}" }}",
        )
        isEmpty() -> RunFailure(Reason.NoTestRan, "No test ran: there is none, or none matches the selection.")
        all { it.status is TestStatus.Skipped } -> RunFailure(
            Reason.NoTestRan,
            "No test ran: every selected test was skipped by an assumption or @Ignore.",
        )
        else -> null
    }
}

data class TestId(val className: String, val methodName: String?) {
    override fun toString(): String = if (methodName == null) className else "$className.$methodName"
}

data class TestResult(val test: TestId, val duration: Duration, val status: TestStatus)

sealed interface TestStatus {
    data object Passed : TestStatus
    data class Failed(val stackTrace: String) : TestStatus
    data class Error(val description: String) : TestStatus
    data class Skipped(val reason: String?) : TestStatus
}

internal val TestStatus.isProblem: Boolean get() = this is TestStatus.Failed || this is TestStatus.Error

sealed interface TestEvent {
    data class Started(val test: TestId) : TestEvent
    data class Finished(val result: TestResult) : TestEvent
}
