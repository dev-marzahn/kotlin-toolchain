package org.jetbrains.amper.dependency.resolution

import kotlinx.coroutines.delay
import org.jetbrains.amper.dependency.resolution.diagnostics.DependencyResolutionDiagnostics.UnableToReachURL
import org.jetbrains.amper.dependency.resolution.diagnostics.DiagnosticReporter
import org.jetbrains.amper.dependency.resolution.diagnostics.Message
import org.jetbrains.amper.dependency.resolution.diagnostics.SimpleMessage
import org.jetbrains.amper.dependency.resolution.diagnostics.WithChildMessages
import java.io.IOException
import java.net.ConnectException
import java.net.http.HttpTimeoutException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val pausesBetweenRounds: List<Duration> = [1.seconds, 2.seconds]

internal suspend fun <T : Any> retryWhileRepositoriesFail(
    diagnosticsReporter: DiagnosticReporter,
    askAllRepositories: suspend () -> T?,
): T? {
    for (pause in pausesBetweenRounds) {
        askAllRepositories()?.let { return it }
        if (!isAnotherRoundWorthIt(diagnosticsReporter.getMessages())) return null
        delay(pause)
        diagnosticsReporter.reset()
    }
    return askAllRepositories()
}

private fun isAnotherRoundWorthIt(messages: List<Message>): Boolean {
    val failures = messages.flatMap { it.requestFailures() }
    return failures.none(::isRateLimit) && failures.any(::isTemporary)
}

private fun Message.requestFailures(): List<Throwable> {
    val ownFailure = (this as? SimpleMessage)?.takeIf { it.id == UnableToReachURL.id }?.throwable
    val childMessages = (this as? WithChildMessages)?.childMessages.orEmpty()
    return listOfNotNull(ownFailure) +
            ownFailure?.suppressedExceptions.orEmpty() +
            childMessages.flatMap { it.requestFailures() }
}

private fun isRateLimit(failure: Throwable): Boolean =
    failure is UnexpectedHttpResponseCodeException && failure.code == 429

private fun isTemporary(failure: Throwable): Boolean = when (failure) {
    is UnexpectedHttpResponseCodeException -> failure.code in 500..599
    is ConnectException, is HttpTimeoutException -> false
    else -> failure is IOException
}
