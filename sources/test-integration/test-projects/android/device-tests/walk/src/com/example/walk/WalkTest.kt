package com.example.walk

import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test

private const val TIMEOUT_MILLIS = 10_000L

class WalkTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val launchOfVisibleVariant = listOf("com.example.greeter", "com.example.greeter.debug")
        .firstNotNullOf { instrumentation.context.packageManager.getLaunchIntentForPackage(it) }
    private val testedApp = checkNotNull(launchOfVisibleVariant.`package`)

    @Before
    fun openTheApp() {
        instrumentation.context.startActivity(launchOfVisibleVariant.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))
        assertNotNull(device.wait(Until.findObject(By.pkg(testedApp)), TIMEOUT_MILLIS))
    }

    @Test
    fun greetsAfterATap() {
        device.wait(Until.findObject(By.text("Greet").pkg(testedApp)), TIMEOUT_MILLIS).click()

        assertNotNull(device.wait(Until.findObject(By.textStartsWith("Hello from Greeter")), TIMEOUT_MILLIS))
    }
}
