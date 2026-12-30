package com.android.tools.lint

import java.util.concurrent.locks.LockSupport

internal const val CRASH_OF_STAND_IN = "The stand-in for Lint crashed"

class Main {
    fun run(arguments: Array<String>): Int {
        Thread { while (true) LockSupport.park() }.start()
        error("$CRASH_OF_STAND_IN, started with ${arguments.toList()}")
    }
}
