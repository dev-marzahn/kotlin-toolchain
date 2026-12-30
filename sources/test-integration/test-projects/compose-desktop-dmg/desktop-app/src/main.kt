package com.example.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.singleWindowApplication
import com.example.database.sqliteVersion
import kotlin.io.path.Path
import kotlin.io.path.div
import kotlin.io.path.readText

fun main() {
    val lines = listOf(
        appResource("greeting.txt"),
        appResource("system.txt"),
        "Channel: ${System.getProperty("example.channel")}",
        "SQLite ${sqliteVersion()}",
        "Java from ${System.getProperty("java.home")}",
    )
    singleWindowApplication(title = "Example App") {
        Column(Modifier.padding(24.dp)) {
            lines.forEach { BasicText(it) }
        }
        LaunchedEffect(Unit) {
            withFrameNanos {}
            lines.forEach(::println)
            println("Window shown")
        }
    }
}

private fun appResource(name: String): String =
    (Path(System.getProperty("compose.application.resources.dir")) / name).readText().trim()
