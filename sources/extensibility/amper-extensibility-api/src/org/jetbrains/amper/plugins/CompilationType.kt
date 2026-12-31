package org.jetbrains.amper.plugins

/**
 * Tells the main code of a module from its tests. Both are compiled for each [Platform] of the module.
 */
enum class CompilationType {
    /**
     * The code in `src`, `src@jvm`, ...
     */
    @EnumValue("main")
    Main,

    /**
     * The code in `test`, `test@jvm`, ...
     */
    @EnumValue("test")
    Test,
}
