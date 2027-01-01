package com.example.counter.tests

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.example.counter.CounterActivity
import com.example.counter.labelOf
import com.example.greeting.greetingFor
import org.junit.Rule
import org.junit.Test

class CounterTest {
    @get:Rule
    val compose = createAndroidComposeRule<CounterActivity>()

    private val firstCount = InstrumentationRegistry.getArguments().getString(FIRST_COUNT)!!.toInt()

    @Test
    fun countsATap() {
        compose.onNodeWithText(greetingFor("Counter")).assertIsDisplayed()
        compose.onNodeWithText(labelOf(firstCount)).assertIsDisplayed()

        compose.onNodeWithText("Count").performClick()

        compose.onNodeWithText(labelOf(firstCount + 1)).assertIsDisplayed()
    }
}
