package org.jetbrains.amper.android.devicetests

import kotlin.time.Duration

data class TestRun(val results: List<TestResult>, val failure: RunFailure?)

data class RunFailure(val reason: Reason, val message: String) {
    enum class Reason { TestsFailed, NoTestRan, ProcessCrashed, DeviceLost, EndedEarly }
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

sealed interface TestEvent {
    data class Started(val test: TestId) : TestEvent
    data class Finished(val result: TestResult) : TestEvent
}
