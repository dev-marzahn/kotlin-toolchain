package greeting

import kotlin.experimental.ExperimentalNativeApi

@OptIn(ExperimentalNativeApi::class)
fun greeting(): String = "Hello from Kotlin/Native on ${Platform.osFamily} ${Platform.cpuArchitecture}"
