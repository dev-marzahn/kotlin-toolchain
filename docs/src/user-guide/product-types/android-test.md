---
description: Learn how to use the `android/test` product type to run tests on an Android device or emulator.
---
# :android-head-flat: Android device tests

Use the `android/test` product type for tests that need an Android device or emulator. Such a module either drives an
application from outside, like a user, or tests libraries on the device. For all other tests, see
[Testing](../testing.md).

## Testing an application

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

The tests run in a process of their own and can't use the application's classes, so the application can't be in
`dependencies` too.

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

## Contents of the test APK

The module is built into an APK of its own, which is debuggable, signed with the debug key of your machine and not shrunk.
Its application ID is `settings.android.applicationId` or, without one, the namespace. It must differ from
the application ID of every variant of the tested application.

| From                     | In the APK                                                                                                      |
|--------------------------|-----------------------------------------------------------------------------------------------------------------|
| the `android/test` module | its classes and the folders `resources/`, `res/`, `assets/` and `jniLibs/`                                     |
| library modules          | classes and Java resources, but [not the folders `res/`, `assets/` and `jniLibs/`](android-app.md#module-layout) |
| AAR dependencies of both | classes, Java resources, Android resources, assets and native libraries                                         |

The module needs a `src/AndroidManifest.xml` only for additions such as a permission.

## Running the tests

Connect a device with USB debugging or start an emulator first: `kotlin test` doesn't start one. Then select the module
with `-m`:

```bash
kotlin test -m walk -v smoke -d emulator-5554
```

- `-v` chooses the [variant](android-app.md#variants) of the tested application, `debug` by default. It must be a signed
  one. A module without `testedApp` has only `debug`, so run it without `-v`.
- `-d` takes the device's serial number, as `adb devices` prints it. You can leave it out if only one device is connected.

Without `-m`, `kotlin test` and `kotlin check` leave out the device tests and print the names of their modules.

To run one class or one test:

```bash
kotlin test -m walk --include-classes com.example.walk.WalkTest
kotlin test -m walk --include-test com.example.walk.WalkTest.greetsAfterATap
```

!!! warning "The application's data is deleted"

    Before each run, the test APK and the tested application are installed and their data on the device is deleted.
    Both stay installed afterwards.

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

## Limitations

- Tests can't run inside the application's own process, as Espresso and Compose UI tests of an application do.
- The [Android Test Orchestrator](https://developer.android.com/training/testing/instrumented-tests/androidx-test-libraries/runner#use-android)
  isn't supported.
- The test runner is always `androidx.test.runner.AndroidJUnitRunner`. You can't set one of your own.
