/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.frontend.project

import org.jetbrains.amper.problems.reporting.DiagnosticId

/**
 * Diagnostics reported about the project file.
 */
enum class ProjectDiagnosticId : DiagnosticId {
    CatalogNameInvalid,
    CatalogNameTaken,
    DoubleStarNotSupportedInGlobs,
    GlobMatchesNothing,
    ImportedFileIsNoCatalog,
    InvalidGlobPattern,
    MalformedProjectLibraryCatalog,
    ProjectHasNoModules,
    ModuleDirectoryIsNotUnderRoot,
    ModuleDirectoryHasNoModuleFile,
    ModuleListShouldBeSorted,
    ModuleReferenceIsNotDirectory,
    ModuleRootIsIncludedByDefault,
    PluginDependencyNotFound,
    PluginDependencyNotIncludedAsModule,
    PublishedChecksumNotConfirmed,
    PublishedCoordinatesInvalid,
    PublishedFileIsNoPlugin,
    PublishedFileNotInRepository,
    PublishedFileRefused,
    PublishedPluginForOtherToolchain,
    PublishedPluginIdTaken,
    PublishedRepositoryUnavailable,
    PublishedVersionNotExact,
}