package com.example.counter.tests

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

private const val COUNT = "count"

@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class StoredCountTest {
    private val preferences = InstrumentationRegistry.getInstrumentation().targetContext
        .getSharedPreferences("counter", Context.MODE_PRIVATE)

    @Test
    fun aStoresACount() {
        assertTrue(preferences.edit().putInt(COUNT, 1).commit())
    }

    @Test
    fun bFindsNoStoredCount() {
        assertEquals(0, preferences.getInt(COUNT, 0))
    }
}
