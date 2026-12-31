package org.jetbrains.amper.plugins

import java.nio.file.Path

/**
 * Use to get the compile classpaths of a [module][from] for its JVM and Android code, of the main code and of the
 * tests. Code for other platforms has no compile classpath.
 *
 * With only [from] set, it covers every compile classpath that the module has.
 */
@Configurable
interface PlatformClasspaths {
    /**
     * Module to get compile classpaths for.
     */
    val from: Dependency.Local

    /**
     * Platforms to get compile classpaths for: `jvm`, `android` or both. If empty, those that the [module][from] has.
     * The task fails if this list has a platform that the module has no compile classpath for.
     */
    val platforms: List<Platform> get() = emptyList()

    /**
     * Whether to get the classpath of the main code, of the tests or both. If empty, both.
     */
    val compilations: List<CompilationType> get() = emptyList()

    /**
     * The compile classpaths, with one element for each requested platform and compilation.
     * The source directories it belongs to are in the element of [PlatformSources.sources] with the same platform and
     * compilation.
     */
    @Provided
    val classpaths: List<CompilationClasspath>
}

/**
 * The compile classpath that belongs to one [platform], either to its main code or to its tests.
 * Only comes from [PlatformClasspaths.classpaths], a plugin can't use it in its own configuration.
 *
 * @see PlatformClasspaths
 */
@Configurable
interface CompilationClasspath {
    @Provided
    val platform: Platform

    @Provided
    val compilation: CompilationType

    /**
     * JARs and directories with the classes of all dependencies, also of other modules in the project.
     *
     * For tests, this includes the main classes of the module.
     * For Android, this includes the classes of the Android platform. All classes, also those of libraries, are
     * the ones that the `debug` variant uses. Sources in the folders of other variants may need classes that are
     * missing here.
     */
    @Provided
    val resolvedFiles: List<Path>
}
