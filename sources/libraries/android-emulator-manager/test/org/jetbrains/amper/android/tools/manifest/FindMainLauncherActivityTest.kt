package org.jetbrains.amper.android.tools.manifest

import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FindMainLauncherActivityTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `activities with other intent filters are skipped`() {
        val launcher = findLauncherIn(
            """
                <application>
                    <activity android:name="com.example.WithoutCategory">
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                        </intent-filter>
                    </activity>
                    <activity android:name="com.example.DeepLink">
                        <intent-filter>
                            <action android:name="android.intent.action.VIEW" />
                            <category android:name="android.intent.category.DEFAULT" />
                            <category android:name="android.intent.category.BROWSABLE" />
                        </intent-filter>
                    </activity>
                    <activity android:name="com.example.Launcher">
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                            <category android:name="android.intent.category.DEFAULT" />
                        </intent-filter>
                    </activity>
                </application>
            """
        )

        assertEquals("com.example.Launcher", launcher)
    }

    @Test
    fun `a disabled activity is skipped`() {
        val launcher = findLauncherIn(
            """
                <application>
                    <activity android:name="com.example.Disabled" android:enabled="false">
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                        </intent-filter>
                    </activity>
                    <activity android:name="com.example.Enabled" android:enabled="@bool/enabled">
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                        </intent-filter>
                    </activity>
                </application>
            """
        )

        assertEquals("com.example.Enabled", launcher)
    }

    @Test
    fun `a manifest without an application has no launcher activity`() {
        assertNull(findLauncherIn("""<uses-permission android:name="android.permission.INTERNET" />"""))
    }

    private fun findLauncherIn(manifestContent: String): String? {
        val manifest = directory / "AndroidManifest.xml"
        manifest.writeText(
            """<manifest xmlns:android="http://schemas.android.com/apk/res/android">$manifestContent</manifest>"""
        )
        return findMainLauncherActivity(manifest)
    }
}
