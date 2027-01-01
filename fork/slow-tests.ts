export type SlowTestClass = { name: string; modulePath: string };

export const slowTestClasses: SlowTestClass[] = [
  {
    name: "org.jetbrains.amper.cli.analytics.KtorFusHttpClientTest",
    modulePath: "sources/amper-cli",
  },
  {
    name: "org.jetbrains.amper.cli.analytics.NoUsageStatisticsTest",
    modulePath: "sources/amper-cli",
  },
  {
    name: "org.jetbrains.amper.cli.commands.UpdateToForkReleaseTest",
    modulePath: "sources/amper-cli",
  },
  {
    name: "org.jetbrains.amper.resolver.MavenResolverTest",
    modulePath: "sources/amper-cli",
  },
  {
    name: "org.jetbrains.amper.tasks.android.AndroidAppSigningTest",
    modulePath: "sources/amper-cli",
  },
  {
    name: "org.jetbrains.amper.tasks.android.AndroidForbiddenDependenciesTest",
    modulePath: "sources/amper-cli",
  },
  {
    name: "org.jetbrains.amper.tasks.android.AndroidResourcesTaskTest",
    modulePath: "sources/amper-cli",
  },
  {
    name: "org.jetbrains.amper.tasks.android.AndroidVariantDependenciesTest",
    modulePath: "sources/amper-cli",
  },
  {
    name: "org.jetbrains.amper.tasks.jvm.JvmCompileTaskTest",
    modulePath: "sources/amper-cli",
  },
  {
    name: "org.jetbrains.amper.tasks.native.FilterKLibsTest",
    modulePath: "sources/amper-cli",
  },
  {
    name: "org.jetbrains.amper.nativecompiler.IncrementalKotlinCompilerTest",
    modulePath: "sources/amper-native-compiler",
  },
  {
    name: "org.jetbrains.amper.nativecompiler.KoinIncrementalCompilationTest",
    modulePath: "sources/amper-native-compiler",
  },
  {
    name: "org.jetbrains.amper.android.lint.AndroidLintTest",
    modulePath: "sources/android-integration/amper-android-lint-test",
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.BuildGraphIncrementalCacheTest",
    modulePath: "sources/dependency-resolution",
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.BuildGraphTest",
    modulePath: "sources/dependency-resolution",
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.ConflictResolutionTest",
    modulePath: "sources/dependency-resolution",
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.DRConcurrencyTest",
    modulePath: "sources/dependency-resolution",
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.DependencyFileTest",
    modulePath: "sources/dependency-resolution",
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.DownloadTest",
    modulePath: "sources/dependency-resolution",
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.JarUtilTest",
    modulePath: "sources/dependency-resolution",
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.KarTest",
    modulePath: "sources/dependency-resolution",
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.KmpLibraryTest",
    modulePath: "sources/dependency-resolution",
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.LocalRepositoryTest",
    modulePath: "sources/dependency-resolution",
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.ResolveFromMavenLocalTest",
    modulePath: "sources/dependency-resolution",
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.ResolverTest",
    modulePath: "sources/dependency-resolution",
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.files.KotlinArchiveExtractionTest",
    modulePath: "sources/dependency-resolution",
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.maven.PomResolveTest",
    modulePath: "sources/dependency-resolution",
  },
  {
    name: "org.jetbrains.amper.android.sdk.provisioning.AndroidSdkProviderTest",
    modulePath: "sources/android-integration/amper-android-sdk-provisioning",
  },
  {
    name: "org.jetbrains.amper.jdk.provisioning.JdkProviderTest",
    modulePath: "sources/amper-jdk-provisioning",
  },
  {
    name: "org.jetbrains.amper.frontend.dr.resolver.BomTest",
    modulePath: "sources/frontend/dr",
  },
  {
    name: "org.jetbrains.amper.frontend.dr.resolver.DependencyCoordinatesTest",
    modulePath: "sources/frontend/dr",
  },
  {
    name: "org.jetbrains.amper.frontend.dr.resolver.DependencyInsightsTest",
    modulePath: "sources/frontend/dr",
  },
  {
    name: "org.jetbrains.amper.frontend.dr.resolver.DiagnosticsTest",
    modulePath: "sources/frontend/dr",
  },
  {
    name: "org.jetbrains.amper.frontend.dr.resolver.ExcludedDependenciesTest",
    modulePath: "sources/frontend/dr",
  },
  {
    name: "org.jetbrains.amper.frontend.dr.resolver.GraphConsistencyTest",
    modulePath: "sources/frontend/dr",
  },
  {
    name: "org.jetbrains.amper.frontend.dr.resolver.GraphSerializationTest",
    modulePath: "sources/frontend/dr",
  },
  {
    name: "org.jetbrains.amper.frontend.dr.resolver.ModuleDependenciesGraphMultiplatformTest",
    modulePath: "sources/frontend/dr",
  },
  {
    name: "org.jetbrains.amper.frontend.dr.resolver.ModuleDependenciesGraphTest",
    modulePath: "sources/frontend/dr",
  },
];
