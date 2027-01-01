---
description: Learn how to use the `android/test` product type to run tests on an Android device or emulator.
---
# :android-head-flat: Android device tests

Use the `android/test` product type for tests that need an Android device or emulator. Such a module drives an
application from outside, like a user, runs its tests inside the application, or tests libraries on the device. For all
other tests, see [Testing](../testing.md).

## Testing an application from outside

Name the module of the application in `testedApp`, and add the AndroidX test runner and
[UI Automator](https://developer.android.com/training/testing/other-components/ui-automator):

```yaml title="walk/module.yaml"
product: android/test
testedApp: ../app

dependencies:
  - androidx.test:runner:1.7.0
  - androidx.test.uiautomator:uiautomator:2.3.0

settings:
  android:
    namespace: com.example.walk
```

Put the tests in `src/`, not in `test/`. They use JUnit 4, which the runner brings along. This one opens an application
with the application ID `com.example.greeter` and taps a button:

```kotlin title="walk/src/com/example/walk/WalkTest.kt"
package com.example.walk

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertNotNull
import org.junit.Test

class WalkTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)

    @Test
    fun greetsAfterATap() {
        val context = instrumentation.context
        context.startActivity(context.packageManager.getLaunchIntentForPackage("com.example.greeter"))

        device.wait(Until.findObject(By.text("Greet")), 10_000).click()

        assertNotNull(device.wait(Until.findObject(By.textStartsWith("Hello")), 10_000))
    }
}
```

Open the application by the ID of the variant that you test. If that variant has an
[ending of its own](android-app.md#application-id-of-one-variant), such as `.debug`, the ID here is
`com.example.greeter.debug`.

The tests run in a process of their own and can't use the application's classes. To use them,
[run the tests inside the application](#testing-inside-the-application). Either way, the application can't be in
`dependencies` too.

## Testing inside the application

With `insideApp`, the tests run in the application's process and can use its classes, as Compose UI tests and Espresso
tests do:

```yaml title="app-tests/module.yaml"
product: android/test
testedApp: ../app

dependencies:
  - androidx.test:runner:1.7.0
  - androidx.compose.ui:ui-test-junit4:1.13.0

settings:
  android:
    namespace: com.example.greeter.tests
    deviceTests:
      insideApp: true
```

This test starts the application's `MainActivity`, taps a button and checks the text that appears:

```kotlin title="app-tests/src/com/example/greeter/tests/MainActivityTest.kt"
package com.example.greeter.tests

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.greeter.MainActivity
import org.junit.Rule
import org.junit.Test

class MainActivityTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun greetsAfterATap() {
        compose.onNodeWithText("Greet").performClick()

        compose.onNodeWithText("Hello from Greeter").assertIsDisplayed()
    }
}
```

Only variants of the application with the build type `debug` can be tested this way. The namespace must differ from that
of the application.

### Sharing libraries with the application

The test APK leaves out the modules and libraries that the application already has. The build fails if:

- the tests need another version of a library than the application has. Add the library to the application's `debug`
  variant with the version of the tests. The tests above need this in an application with Compose 1.13.0:

    ```yaml title="app/module.yaml"
    variants:
      debug:
        dependencies:
          - androidx.concurrent:concurrent-futures:1.2.0
    ```

- a class, Java resource, asset or native library of the tests has the same path as one of the application. Files in
  `META-INF/services/` can be in both. Rename or remove the file in the tests. If it is an asset or a native library from
  a library that only the tests use, add that library to the application's `debug` variant as above.
- only the tests enable [core library desugaring](../../reference/module.md#settingsandroiddesugaring). Enable it in the
  application and not in the tests.

### Testing `internal` code

Tests inside the application can use the `internal` declarations of the `android/app` module.

Those of a library module stay out of reach for every `android/test` module. To test such code:

- Test it through the public declarations that use it.
- If the test needs no device, put it in the library's own `test/` folder, where `internal` is visible.
- Make the declaration public and mark it with an annotation that
  [requires opt-in](https://kotlinlang.org/docs/opt-in-requirements.html). Only code that opts in can then use it
  without an error. The test module opts in with [`settings.kotlin.optIns`](../../reference/module.md#settingskotlin).

## Testing a library

Leave out `testedApp`, and add the library and the runner to `dependencies`. The tests in `src/` call the library
directly.

```yaml title="greeting-tests/module.yaml"
product: android/test

dependencies:
  - ../greeting
  - androidx.test:runner:1.7.0

settings:
  android:
    namespace: com.example.greeting.tests
```

## Choosing the test runner

The tests run with `androidx.test.runner.AndroidJUnitRunner`. To use a runner of your own, for example to start the
tests with another `Application` class, extend that one and name it in `runner`:

```yaml
settings:
  android:
    deviceTests:
      runner: com.example.greeter.tests.GreeterTestRunner
```

```kotlin title="app-tests/src/com/example/greeter/tests/GreeterTestRunner.kt"
package com.example.greeter.tests

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner

class GreeterTestRunner : AndroidJUnitRunner() {
    override fun newApplication(loader: ClassLoader, className: String, context: Context): Application =
        super.newApplication(loader, TestApplication::class.java.name, context)
}

class TestApplication : Application()
```

## Running each test in a process of its own

All tests of a run share one process, and what one test stores is there for the next. To separate them, set
`processPerTest`:

```yaml
settings:
  android:
    deviceTests:
      processPerTest: true
```

Before each test, the data of the tested application and of the test APK is deleted, and the test starts in a new
process. A test that crashes its process fails, and the remaining tests still run. In return, a run takes longer. The
[Android Test Orchestrator](https://developer.android.com/training/testing/instrumented-tests/androidx-test-libraries/runner#use-android)
isn't needed for this.

The run starts the runner once more at the beginning, to list the tests. A listed test that reports no result fails. This
happens, for example, to a parameterized test whose name differs from one process to the next.

## Contents of the test APK

The module is built into an APK of its own, which is debuggable and not shrunk. It is signed with the debug key of your
machine or, for tests inside the application, with the key of the tested variant.
Its application ID is `settings.android.applicationId` or, without one, the namespace. It must differ from the
application ID of every variant of the tested application.

| From                     | In the APK                                                                                                      |
|--------------------------|-----------------------------------------------------------------------------------------------------------------|
| the `android/test` module | its classes and the folders `resources/`, `res/`, `assets/` and `jniLibs/`                                     |
| library modules          | classes and Java resources, but [not the folders `res/`, `assets/` and `jniLibs/`](android-app.md#module-layout) |
| AAR dependencies of both | classes, Java resources, Android resources, assets and native libraries                                         |

The APK of tests inside the application has only those modules and libraries that the application
[doesn't have](#sharing-libraries-with-the-application). It also has the Android resources of the application's AAR
dependencies.

The module needs a `src/AndroidManifest.xml` only for additions such as a permission.

## Running the tests

Connect a device with USB debugging or start an emulator first: `kotlin test` doesn't start one. Then select the module
with `-m`:

```bash
kotlin test -m walk -v smoke -d emulator-5554
```

- `-v` chooses the [variant](android-app.md#variants) of the tested application, `debug` by default. It must be a signed
  one and, for tests inside the application, have the build type `debug`. A module without `testedApp` has
  only `debug`, so run it without `-v`.
- `-d` takes the device's serial number, as `adb devices` prints it. You can leave it out if only one device is connected.

Without `-m`, `kotlin test` and `kotlin check` leave out the device tests and print the names of their modules.

To run one class or one test:

```bash
kotlin test -m walk --include-classes com.example.walk.WalkTest
kotlin test -m walk --include-test com.example.walk.WalkTest.greetsAfterATap
```

!!! warning "The application's data is deleted"

    Before each run, the test APK and the tested application are installed and their data on the device is deleted. With
    `processPerTest`, it is deleted before each test. Both stay installed afterwards.

The adb server keeps running after the tests, because other tools may use it.

A run fails if:

- no device is connected and ready, the device given with `-d` isn't, or several devices are and you left out `-d`.
- the test APK or the tested application can't be installed, for example because the variant is unsigned.
- one of the two is already installed with another signature. The error names the one to uninstall.
- a test fails, the test process crashes or the run ends early.
- no test ran, because there is none, all were skipped, or none matches `--include-classes`, `--exclude-classes` and
  `--include-test`.
- the device is disconnected or stops answering. A test that hangs while the device still answers isn't stopped.

Device tests count as untagged. If `--include-tag` or `--exclude-tag` rules out untagged tests, they are left out. The
command then fails only if it finds no test in the other selected modules either.

The JUnit XML report is in `build/reports/<module>/android/TEST-<module>.xml`.

## Running the tests in CI

Start the emulator in an earlier step, wait until it has booted, and run the tests. Give the job a time limit, because
`kotlin test` doesn't stop a test that hangs while the device still answers. For example, in GitHub Actions:

```yaml
jobs:
  device-tests:
    runs-on: ubuntu-latest
    timeout-minutes: 30
    steps:
      # check out the project and start an emulator here
      - name: Wait for the emulator
        run: adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 1; done'
      - name: Test the app
        run: ./kotlin test -m walk -v smoke
      - name: Test the library
        run: ./kotlin test -m greeting-tests
```
