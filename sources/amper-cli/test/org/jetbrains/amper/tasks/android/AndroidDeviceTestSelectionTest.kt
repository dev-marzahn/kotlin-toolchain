package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.android.devicetests.TestSelection
import org.jetbrains.amper.android.devicetests.TestSelector
import org.jetbrains.amper.test.FilterMode
import org.jetbrains.amper.test.TestFilter
import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidDeviceTestSelectionTest {

    @Test
    fun `tests and classes are selected by name or pattern, with nested classes under their binary name`() {
        assertEquals(
            TestSelection(
                included = [
                    TestSelector.ByMethod("com.example.WalkTest", "opens the shop"),
                    TestSelector.ByMethod("com.example.WalkTest\$Nested\$Deep", "opens"),
                    TestSelector.ByClass("com.example.WalkTest\$Nested"),
                    TestSelector.ByClassPattern("com.example.*\$Nested"),
                ],
                excluded = [
                    TestSelector.ByClassPattern("com.example.SlowTest\$Nested"),
                    TestSelector.ByClassPattern("*.Flaky*"),
                ],
            ),
            listOf(
                TestFilter.includeTest("com.example.WalkTest.opens the shop"),
                TestFilter.includeTest("com.example.WalkTest/Nested/Deep.opens"),
                TestFilter.includeOrExcludeSuite("com.example.WalkTest/Nested", FilterMode.Include),
                TestFilter.includeOrExcludeSuite("com.example.*/Nested", FilterMode.Include),
                TestFilter.includeOrExcludeSuite("com.example.SlowTest/Nested", FilterMode.Exclude),
                TestFilter.includeOrExcludeSuite("*.Flaky*", FilterMode.Exclude),
            ).toDeviceTestSelection(),
        )
    }

    @Test
    fun `a tag expression that untagged tests match selects every test`() {
        assertEquals(
            TestSelection(),
            listOf(TestFilter.includeOrExcludeTag("slow", FilterMode.Exclude)).toDeviceTestSelection(),
        )
    }
}
