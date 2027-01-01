package com.example.app

import kotlin.test.Test
import kotlin.test.assertEquals

class GreetingTest {
    @Test
    fun `greeting names the Java version`() {
        println("java.version=${System.getProperty("java.version")}")
        assertEquals("Hello from Java 27", greeting())
    }
}
