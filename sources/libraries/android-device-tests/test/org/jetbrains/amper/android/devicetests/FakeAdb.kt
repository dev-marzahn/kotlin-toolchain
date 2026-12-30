package org.jetbrains.amper.android.devicetests

import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createFile
import kotlin.io.path.deleteIfExists
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlin.io.path.writeText

const val SERIAL = "emulator-5554"

val testApp = InstallableApp(Path("walk.apk"), "com.example.walk")
val testedApp = InstallableApp(Path("shop.apk"), "com.example.shop")

const val ONE_PASSING_TEST = """cat <<'EOF'
INSTRUMENTATION_STATUS: class=com.example.walk.WalkTest
INSTRUMENTATION_STATUS: numtests=1
INSTRUMENTATION_STATUS: test=opensTheShop
INSTRUMENTATION_STATUS_CODE: 1
INSTRUMENTATION_STATUS: class=com.example.walk.WalkTest
INSTRUMENTATION_STATUS: numtests=1
INSTRUMENTATION_STATUS: test=opensTheShop
INSTRUMENTATION_STATUS_CODE: 0
INSTRUMENTATION_RESULT: stream=OK (1 test)
INSTRUMENTATION_CODE: -1
EOF"""

const val A_TEST_THAT_NEVER_ENDS = """cat <<'EOF'
INSTRUMENTATION_STATUS: class=com.example.walk.WalkTest
INSTRUMENTATION_STATUS: numtests=1
INSTRUMENTATION_STATUS: test=opensTheShop
INSTRUMENTATION_STATUS_CODE: 1
EOF
sleep 600"""

class FakeAdb(private val directory: Path) {
    val executable: Path = directory / "adb"
    private val calls = directory / "calls"
    private val server = directory / "server-is-running"
    private val instrumentArguments = directory / "instrument-arguments"
    private val stoppedApps = directory / "stopped-apps"

    val serverIsRunning: Boolean get() = server.exists()

    fun stoppedApps(): List<String> = if (stoppedApps.exists()) stoppedApps.readLines() else []

    fun install(
        serverIsRunning: Boolean = true,
        startingServer: String = "true",
        devices: String = "$SERIAL\tdevice",
        devicesAtFirst: String = devices,
        installation: String = "echo Success",
        clearing: String = "echo Success",
        instrumentation: String = ONE_PASSING_TEST,
        check: String = "true",
        stopping: String = "true",
    ): FakeAdb {
        val _ = server.deleteIfExists()
        if (serverIsRunning) {
            val _ = server.createFile()
        }
        calls.writeText("")
        (directory / "devices").writeText("List of devices attached\n$devicesAtFirst\n\n")
        (directory / "devices-later").writeText("List of devices attached\n$devices\n\n")
        executable.writeText(
            """
            |#!/bin/sh
            |echo "$@" >> '$calls'
            |am() {
            |  case $1 in
            |    instrument) printf '%s\n' "$@" > '$instrumentArguments'
            |      $instrumentation
            |      ;;
            |    force-stop) $stopping; echo $2 >> '$stoppedApps' ;;
            |  esac
            |}
            |pm() { $clearing
            |}
            |if [ ! -e '$server' ]; then
            |  echo '* daemon not running; starting now at tcp:5037' >&2
            |  $startingServer
            |  touch '$server'
            |  echo '* daemon started successfully' >&2
            |fi
            |case $1 in
            |  start-server) exit ;;
            |  kill-server) rm '$server'; exit ;;
            |  devices)
            |    cat '${directory / "devices"}'
            |    cp '${directory / "devices-later"}' '${directory / "devices"}'
            |    exit ;;
            |esac
            |shift 2
            |case $1 in
            |  install) $installation ;;
            |  shell)
            |    shift
            |    if [ "$*" = true ]; then $check; else eval "$*"; fi ;;
            |esac
            |""".trimMargin()
        )
        val _ = executable.toFile().setExecutable(true)
        return this
    }

    fun calls(): List<String> = calls.readLines()

    fun callsToDevice(): List<String> = calls().filter { it.startsWith("-s ") }.map { it.removePrefix("-s $SERIAL ") }

    fun instrumentArgument(name: String): String? {
        val arguments = instrumentArguments.readText().lines()
        val index = arguments.indexOf(name)
        return if (index == -1) null else arguments[index + 1]
    }
}
