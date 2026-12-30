package org.jetbrains.amper.android.lint

import java.nio.file.Path

sealed interface LintResult {
    class Completed(val findings: List<LintFinding>, val createdBaseline: Path?, val messages: String) : LintResult
    class Failed(val reason: String, val findings: List<LintFinding> = []) : LintResult
}

data class LintFinding(
    val id: String,
    val severity: LintSeverity,
    val message: String,
    val file: Path,
    val line: Int?,
    val column: Int?,
)

enum class LintSeverity { Fatal, Error, Warning, Hint }
