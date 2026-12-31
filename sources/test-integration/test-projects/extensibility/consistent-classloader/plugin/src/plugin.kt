/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

import org.jetbrains.amper.plugins.*
import javax.lang.model.type.TypeMirror
import java.net.http.HttpClient

class MyClass

@TaskAction
fun task() {
    val typeMirrorClass = TypeMirror::class.java  // from platform classloader
    val httpClientClass = HttpClient::class.java  // from platform classloader
    val classLoader = MyClass::class.java.classLoader
    if (classLoader !== Thread.currentThread().contextClassLoader) {
        error("ClassLoader mismatch!")
    }
    checkNotAccessible(classLoader, "org.jetbrains.amper.tasks.custom.TaskFromPlugin")
    checkNotAccessible(classLoader, "org.jetbrains.amper.plugins.runner.MainKt")
    println("Everything is in order")
}

private fun checkNotAccessible(classLoader: ClassLoader, className: String) {
    val isAccessible = try {
        classLoader.loadClass(className)
        true
    } catch (_: ClassNotFoundException) {
        false
    }
    check(!isAccessible) { "$className should not be accessible!" }
}
