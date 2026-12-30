package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.android.devicetests.TestResult
import org.jetbrains.amper.android.devicetests.TestStatus
import org.jetbrains.amper.events.sink.EventSink
import org.jetbrains.amper.testevents.TestDescriptor
import org.jetbrains.amper.testevents.TestEvent
import org.jetbrains.amper.testevents.TestFinished
import org.jetbrains.amper.testevents.TestId
import org.jetbrains.amper.testevents.TestLocationHint
import org.jetbrains.amper.testevents.TestStarted
import kotlin.uuid.Uuid
import org.jetbrains.amper.android.devicetests.TestEvent as DeviceTestEvent
import org.jetbrains.amper.android.devicetests.TestId as DeviceTestId

internal class DeviceTestReporter(private val eventSink: EventSink<TestEvent>) {
    private val testRunId = Uuid.random()

    fun report(event: DeviceTestEvent) = eventSink.emit(
        when (event) {
            is DeviceTestEvent.Started -> TestStarted(event.test.describe())
            is DeviceTestEvent.Finished -> event.result.toFinishedEvent()
        }
    )

    private fun DeviceTestId.describe() = TestDescriptor(
        id = eventId(),
        parentId = null,
        displayName = toString(),
        location = methodName?.let { TestLocationHint.Method(className, it) } ?: TestLocationHint.Class(className),
    )

    private fun TestResult.toFinishedEvent(): TestFinished {
        val id = test.eventId()
        return when (val status = status) {
            TestStatus.Passed -> TestFinished.Succeeded(id, duration)
            is TestStatus.Failed -> failedEvent(details = status.stackTrace)
            is TestStatus.Error -> failedEvent(details = status.description)
            is TestStatus.Skipped -> TestFinished.Aborted(id, duration, abortMessage = status.reason ?: "Ignored")
        }
    }

    private fun TestResult.failedEvent(details: String) = TestFinished.Failed(
        testId = test.eventId(),
        duration = duration,
        failureMessage = details.lineSequence().first(),
        stackTrace = details.takeIf { '\n' in it },
    )

    private fun DeviceTestId.eventId() = TestId(testRunId, toString())
}
