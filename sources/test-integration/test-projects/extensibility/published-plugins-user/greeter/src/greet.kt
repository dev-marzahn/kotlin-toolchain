package com.example.greeter

import org.jetbrains.amper.plugins.TaskAction

@TaskAction
fun greet(moduleName: String) {
    println("The project's own plugin greets $moduleName")
}
