/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.frontend.diagnostics

val AomModelDiagnosticFactories: List<AomModelDiagnosticFactory> = listOf(
    JvmReleaseLowerThanDependencies,
    LocalSwiftPackageOutsideProjectFactory,
    ModuleDependencyLoopFactory,
    PublishingSettingsMissingInDependencies,
    ComposeHotReloadVersionConflictFactory,
)

val AomSingleModuleDiagnosticFactories: List<AomSingleModuleDiagnosticFactory> = listOf(
    AndroidApplicationIdMissingFactory,
    AndroidLintConfigMissingFactory,
    AndroidSettingsCannotBeNullFactory,
    AndroidTestApplicationIdFactory,
    AndroidTestSourcesInTestFolderFactory,
    AndroidTestedAppInDependenciesFactory,
    AndroidTestsInsideAppDesugaringFactory,
    AndroidTestsInsideAppNamespaceFactory,
    AndroidTestsInsideAppWithoutTestedAppFactory,
    AndroidVariantApplicationIdSuffixFactory,
    AndroidVariantBaseFactory,
    AndroidVariantNameFactory,
    AndroidVariantSigningFactory,
    AndroidVariantsOutsideAndroidAppFactory,
    AndroidVersionShouldBeAtLeastMinSdkFactory,
    ApplePlatformsKotlinSupportFactory,
    ComposeVersionWithDisabledCompose,
    DependencyOnAndroidTestFactory,
    DesktopAppSettingsFactory,
    JavaIncrementalCompilationRequiresJava21Factory,
    JdkDistributionRequiresLicenseFactory,
    KotlinIncrementalCompilationMayBehaveIncorrectlyFactory,
    KotlinVersionDoesNotSupportJvmTargetFactory,
    KtorOpenApiSupportDiagnosticFactory,
    KtorOpenApiWithDisabledKtorFactory,
    LocalSwiftPackageInRemotePublicationFactory,
    SerializationVersionWithDisabledSerialization,
    SigningEnabledWithoutPropertiesFileFactory,
    SigningEnvironmentWithPropertiesFileFactory,
    KeystorePropertiesDoesNotContainKeyFactory,
    KlibsIoNotificationCheckingFactory,
    MandatoryFieldInPropertiesFileMustBePresentFactory,
    MavenCentralRequirementsCheckingFactory,
    KeystoreMustExistFactory,
    ModuleDependencyDoesntHaveNeededPlatformsFactory,
    SwiftPMDependencyInNonApplePlatformFactory,
)
