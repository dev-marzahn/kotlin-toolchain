package com.example

import org.jetbrains.amper.plugins.Classpath
import org.jetbrains.amper.plugins.CompilationArtifact
import org.jetbrains.amper.plugins.Configurable
import org.jetbrains.amper.plugins.Input
import org.jetbrains.amper.plugins.ModuleSources
import org.jetbrains.amper.plugins.Output
import org.jetbrains.amper.plugins.TaskAction
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import kotlin.concurrent.thread
import kotlin.io.path.createParentDirectories
import kotlin.io.path.exists
import kotlin.io.path.name
import kotlin.io.path.writeText
import kotlin.system.exitProcess

enum class Level { Low, High }

@Configurable
interface Owner {
    val name: String
    val level: Level
    val nickname: String?
    val age: Int get() = 36
}

@Configurable
interface Settings {
    val owner: Owner
}

@TaskAction
fun describe(
    text: String,
    count: Int,
    flag: Boolean,
    names: List<String>,
    ports: Map<String, Int>,
    owner: Owner,
    @Input directory: Path,
    @Input sources: ModuleSources,
    @Input classpath: Classpath,
    @Input jar: CompilationArtifact,
) {
    println("text=${text.lines()} count=${count + 1} flag=$flag names=$names ports=$ports")
    println("owner=${owner.name} ${owner.level == Level.High} ${owner.nickname} ${owner.age} $owner")
    println("same module=${sources.from === sources.from && sources.from == sources.from} ${sources.from != jar.from}")
    println("directory=${directory.name} ${sources.kind}=${sources.sourceDirectories.map { it.name }}")
    println("classpath has the jar=${jar.artifact in classpath.resolvedFiles} jar exists=${jar.artifact.exists()}")
    println("java=${Runtime.version().feature()}")
}

@TaskAction
fun linger() {
    printProcess()
    thread { CountDownLatch(1).await() }
}

@TaskAction
fun lingerAndFail() {
    linger()
    error("Failing on purpose")
}

private const val barrierProperty = "barrier with the left thread"

@TaskAction
fun leaveThread(@Output marker: Path) {
    val barrier = CyclicBarrier(2)
    System.getProperties()[barrierProperty] = barrier
    thread {
        barrier.await()
        Thread.currentThread().interrupt()
        println("printed after the task ended")
        check(Thread.interrupted())
        barrier.await()
    }
    marker.createParentDirectories().writeText("The thread runs")
}

@TaskAction
fun waitForLeftThread(@Input marker: Path) {
    val barrier = System.getProperties()[barrierProperty] as CyclicBarrier
    barrier.await()
    barrier.await()
    println("found ${marker.name}")
}

@TaskAction
fun exit() {
    printProcess()
    exitProcess(3)
}

@TaskAction
fun exitWithChild() {
    println("child process ${ProcessBuilder("sleep", "600").start().pid()}")
    exitProcess(3)
}

@TaskAction
fun waitForever() {
    printProcess()
    CountDownLatch(1).await()
}

private fun printProcess() {
    val process = ProcessHandle.current()
    println("process ${process.pid()} started by ${process.parent().get().pid()}")
}
