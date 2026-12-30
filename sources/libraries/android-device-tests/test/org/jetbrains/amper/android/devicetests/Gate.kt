package org.jetbrains.amper.android.devicetests

import java.io.RandomAccessFile
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.io.path.div
import kotlin.io.path.pathString
import kotlin.io.path.readText
import kotlin.test.assertEquals

class Gate(directory: Path) {
    private val scriptWaits = directory / "script-waits"
    private val scriptMayPass = directory / "script-may-pass"

    fun waitInScript(): String {
        val createPipes = ProcessBuilder("mkfifo", scriptWaits.pathString, scriptMayPass.pathString)
        assertEquals(0, createPipes.start().waitFor())
        return "exec 3<> '$scriptMayPass'; echo > '$scriptWaits'; read -r _ <&3"
    }

    fun awaitScript() {
        val _ = CompletableFuture.supplyAsync { scriptWaits.readText() }.get(30, TimeUnit.SECONDS)
    }

    fun open() {
        RandomAccessFile(scriptMayPass.toFile(), "rw").use { it.writeBytes("\n") }
    }
}
