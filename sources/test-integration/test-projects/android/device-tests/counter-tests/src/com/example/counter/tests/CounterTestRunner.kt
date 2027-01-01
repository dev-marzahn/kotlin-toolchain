package com.example.counter.tests

import android.os.Bundle
import androidx.test.runner.AndroidJUnitRunner

const val FIRST_COUNT = "firstCount"

class CounterTestRunner : AndroidJUnitRunner() {
    override fun onCreate(arguments: Bundle) {
        arguments.putString(FIRST_COUNT, "0")
        super.onCreate(arguments)
    }
}
