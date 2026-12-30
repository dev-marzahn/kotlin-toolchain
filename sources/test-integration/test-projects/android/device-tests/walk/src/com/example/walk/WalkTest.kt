package com.example.walk

import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test

private const val TESTED_APP = "com.example.greeter"
private const val TIMEOUT_MILLIS = 10_000L

class WalkTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)

    @Before
    fun openTheApp() {
        val context = instrumentation.context
        val launch = checkNotNull(context.packageManager.getLaunchIntentForPackage(TESTED_APP))
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))
        assertNotNull(device.wait(Until.findObject(By.pkg(TESTED_APP)), TIMEOUT_MILLIS))
    }

    @Test
    fun greetsAfterATap() {
        device.wait(Until.findObject(By.text("Greet").pkg(TESTED_APP)), TIMEOUT_MILLIS).click()

        assertNotNull(device.wait(Until.findObject(By.textStartsWith("Hello from Greeter")), TIMEOUT_MILLIS))
    }
}
