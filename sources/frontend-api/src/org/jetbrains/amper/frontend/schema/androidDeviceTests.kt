package org.jetbrains.amper.frontend.schema

import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.api.NotBlank
import org.jetbrains.amper.frontend.api.SchemaDoc
import org.jetbrains.amper.frontend.api.SchemaNode

const val DEFAULT_DEVICE_TEST_RUNNER = "androidx.test.runner.AndroidJUnitRunner"

class AndroidDeviceTestSettings : SchemaNode() {
    @SchemaDoc("Runs the tests in the process of the app that `testedApp` names, so that they can use its classes, " +
            "`internal` ones included. The APK of the tests then contains only what the APK of the app doesn't. " +
            "Only the variants of the app with the build type `debug` can be tested this way.")
    val insideApp by value(false)

    @SchemaDoc("The full name of the instrumentation class that runs the tests.")
    @NotBlank
    val runner by value(DEFAULT_DEVICE_TEST_RUNNER)

    @SchemaDoc("Runs each test in a process of its own, and clears the data of the tested app and of the APK of the " +
            "tests before each test.")
    val processPerTest by value(false)
}

val AmperModule.hostApp: AmperModule?
    get() = testedApp?.takeIf { leafFragments.single { !it.isTest }.settings.android.deviceTests.insideApp }

fun AndroidSettings.testApplicationId(testModule: AmperModule): String =
    applicationId ?: effectiveNamespace(testModule)
