package com.example.report

import org.jetbrains.amper.plugins.TaskAction

@TaskAction
fun writeReport(moduleName: String) {
    println("Report of $moduleName")
}
