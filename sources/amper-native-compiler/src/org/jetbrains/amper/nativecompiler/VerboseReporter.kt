package org.jetbrains.amper.nativecompiler

import org.jetbrains.kotlin.build.report.ICReporter.ReportSeverity
import org.jetbrains.kotlin.build.report.ICReporterBase
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity.LOGGING
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import java.io.File

internal class VerboseReporter(private val messageCollector: MessageCollector) : ICReporterBase() {

    override fun report(message: () -> String, severity: ReportSeverity) {
        messageCollector.report(LOGGING, message())
    }

    override fun reportCompileIteration(incremental: Boolean, sourceFiles: Collection<File>, exitCode: ExitCode) {
        sourceFiles.forEach { messageCollector.report(LOGGING, "compiled $it") }
    }
}
