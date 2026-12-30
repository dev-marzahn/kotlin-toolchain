package com.example.greeting.tests

import com.example.greeting.greetingFor
import org.junit.Assert.assertEquals
import org.junit.Test

class GreetingTest {
    @Test
    fun greetsByName() {
        assertEquals("Hello from Ada", greetingFor("Ada"))
    }

    @Test
    fun greetsWithoutName() {
        assertEquals("Hello", greetingFor(""))
    }
}
