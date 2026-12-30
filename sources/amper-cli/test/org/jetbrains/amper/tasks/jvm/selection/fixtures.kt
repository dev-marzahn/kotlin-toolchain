package org.jetbrains.amper.tasks.jvm.selection

import org.junit.experimental.runners.Enclosed
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInfo
import org.junit.jupiter.api.TestReporter
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.runner.RunWith
import kotlin.test.Test
import org.junit.Test as JUnit4Test

class Outer {

    @Test
    fun test() = Unit

    class Static {

        @Test
        fun test() = Unit

        @Test
        fun `adds (1 + 1) correctly`() = Unit

        class Deep {

            @Test
            fun test() = Unit
        }
    }

    @Nested
    inner class Inner {

        @Test
        fun test() = Unit

        @Test
        fun test2() = Unit

        @Nested
        inner class Deep {

            @Test
            fun test() = Unit
        }
    }
}

class Other {

    @Test
    fun test() = Unit

    @Nested
    inner class Inner {

        @Test
        fun test() = Unit
    }
}

interface LibraryInterface {

    @Test
    fun fromInterface(testInfo: TestInfo) = check(testInfo.displayName.isNotEmpty())
}

abstract class LibraryClass {

    @Test
    fun fromClass(testInfo: TestInfo) = check(testInfo.displayName.isNotEmpty())

    @Test
    fun test(testInfo: TestInfo, testReporter: TestReporter) = testReporter.publishEntry(testInfo.displayName)
}

class Overloads : LibraryClass(), LibraryInterface {

    @Test
    fun test() = test("not a test")

    @Test
    fun test(testInfo: TestInfo) = test(testInfo.displayName)

    private fun test(name: String) = check(name.isNotEmpty())
}

@RunWith(Enclosed::class)
class Enclosing {

    class First {

        @JUnit4Test
        fun test() = Unit
    }

    class Second {

        @JUnit4Test
        fun test() = Unit
    }
}

class Arrays {

    @ParameterizedTest
    @MethodSource("values")
    fun test(values: Array<String>) = check(values.isNotEmpty())

    companion object {

        @JvmStatic
        fun values(): List<Arguments> = [Arguments.of(arrayOf("value"))]
    }
}
