package org.jetbrains.amper.android.devicetests

data class TestSetup(
    val runner: String = "androidx.test.runner.AndroidJUnitRunner",
    val insideTestedApp: Boolean = false,
    val processPerTest: Boolean = false,
)
