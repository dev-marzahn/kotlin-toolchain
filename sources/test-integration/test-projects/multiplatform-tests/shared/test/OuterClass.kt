package com.example.shared

import kotlin.test.Test

class OuterClass {

    class MiddleClass {

        class InnerClass {

            @Test
            fun innerTest() {
                println("running OuterClass.MiddleClass.InnerClass.innerTest")
            }

            @Test
            fun otherInnerTest() {
                println("running OuterClass.MiddleClass.InnerClass.otherInnerTest")
            }
        }
    }
}
