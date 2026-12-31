package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.android.devicetests.TestSelection
import org.jetbrains.amper.android.devicetests.TestSelector
import org.jetbrains.amper.engine.TestTask
import org.jetbrains.amper.test.FilterMode
import org.jetbrains.amper.test.TestFilter
import org.jetbrains.amper.test.binaryClassName
import org.jetbrains.amper.test.slashToDollar
import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("org.jetbrains.amper.tasks.android.deviceTestSelection")

internal fun List<TestTask<*>>.withoutUnselectedDeviceTests(selectedModules: Set<String>?): List<TestTask<*>> {
    val [leftOut, testsToRun] = partition {
        it is AndroidDeviceTestTask && it.module.userReadableName !in selectedModules.orEmpty()
    }
    if (leftOut.isNotEmpty()) {
        val modules = leftOut.map { it.module.userReadableName }.distinct().sorted().joinToString()
        logger.info("Device tests run only in modules selected with -m. Left out: $modules")
    }
    return testsToRun
}

internal fun List<TestFilter>.toDeviceTestSelection(): TestSelection {
    val [exclusions, inclusions] = filterIsInstance<TestFilter.SuitePattern>().partition { it.mode == FilterMode.Exclude }
    return TestSelection(
        included = filterIsInstance<TestFilter.SpecificTestInclude>().map { it.toSelector() } +
                filterIsInstance<TestFilter.SpecificSuiteInclude>().map {
                    TestSelector.ByClass(it.fullyQualifiedName.slashToDollar())
                } +
                inclusions.map { it.toSelector() },
        excluded = exclusions.map { it.toSelector() },
    )
}

private fun TestFilter.SpecificTestInclude.toSelector(): TestSelector {
    if (paramTypes != null) {
        logger.warn("The parameter types of $binaryClassName.$testName are ignored: device tests are selected by name only")
    }
    return TestSelector.ByMethod(binaryClassName, testName)
}

private fun TestFilter.SuitePattern.toSelector() = TestSelector.ByClassPattern(pattern.slashToDollar())
