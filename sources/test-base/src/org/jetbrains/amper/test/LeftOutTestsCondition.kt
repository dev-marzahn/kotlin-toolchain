package org.jetbrains.amper.test

import org.junit.jupiter.api.extension.ConditionEvaluationResult
import org.junit.jupiter.api.extension.ExecutionCondition
import org.junit.jupiter.api.extension.ExtensionContext
import kotlin.jvm.optionals.getOrNull

class LeftOutTestsCondition : ExecutionCondition {

    private val leftOutTests = System.getenv("KOTLIN_TOOLCHAIN_TESTS_LEFT_OUT").orEmpty().lines().toSet()

    override fun evaluateExecutionCondition(context: ExtensionContext): ConditionEvaluationResult {
        val method = context.testMethod.getOrNull() ?: return ConditionEvaluationResult.enabled("Not a single test")
        val topLevelClass = generateSequence(context.requiredTestClass) { it.enclosingClass }.last()
        return if ("${topLevelClass.name}#${method.name}" in leftOutTests) {
            ConditionEvaluationResult.disabled("Left out of this run")
        } else {
            ConditionEvaluationResult.enabled("Part of this run")
        }
    }
}
