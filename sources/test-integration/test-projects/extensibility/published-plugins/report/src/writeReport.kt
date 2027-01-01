package com.example.report

import com.example.wording.reportOf
import org.jetbrains.amper.plugins.TaskAction

@TaskAction
fun writeReport(moduleName: String) {
    println("${reportOf(moduleName)} from process ${ProcessHandle.current().pid()}")
}
