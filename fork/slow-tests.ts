export type SlowTestClass = { name: string; modulePath: string; keptTests: string[] };

export const slowTestClasses: SlowTestClass[] = [
  {
    name: "org.jetbrains.amper.cli.analytics.KtorFusHttpClientTest",
    modulePath: "sources/amper-cli",
    keptTests: [
      "post sends the data as JSON to the given url and returns the response",
      "requests in progress are canceled when the client is closed",
      "no request is sent once the client is closed",
    ],
  },
  {
    name: "org.jetbrains.amper.cli.analytics.NoUsageStatisticsTest",
    modulePath: "sources/amper-cli",
    keptTests: [],
  },
  {
    name: "org.jetbrains.amper.cli.commands.UpdateToForkReleaseTest",
    modulePath: "sources/amper-cli",
    keptTests: ["a script that installs JetBrains' version is refused"],
  },
  {
    name: "org.jetbrains.amper.resolver.MavenResolverTest",
    modulePath: "sources/amper-cli",
    keptTests: ["negativeResolveSingleCoordinates"],
  },
  {
    name: "org.jetbrains.amper.tasks.android.AndroidForbiddenDependenciesTest",
    modulePath: "sources/amper-cli",
    keptTests: [
      "a variant may have what the variant it is based on forbids",
      "building and bundling a variant check the dependencies of that variant alone",
    ],
  },
  {
    name: "org.jetbrains.amper.tasks.android.AndroidAppSigningTest",
    modulePath: "sources/amper-cli",
    keptTests: [
      "an unsigned app is explained with the names of the variables",
      "a build with only some of the variables fails with the names of the others",
      "a keystore path that names a folder is explained",
    ],
  },
  {
    name: "org.jetbrains.amper.tasks.android.AndroidResourcesTaskTest",
    modulePath: "sources/amper-cli",
    keptTests: [
      "a launcher activity that a variant removes is not the one to launch",
      "a variant's style replaces the module's style of the same name",
      "a value in the version file of a plugin wins over module yaml, and the app is prepared again only for another one",
    ],
  },
  {
    name: "org.jetbrains.amper.tasks.jvm.JvmCompileTaskTest",
    modulePath: "sources/amper-cli",
    keptTests: ["a variant's resource wins over the module's without incremental compilation"],
  },
  {
    name: "org.jetbrains.amper.tasks.native.FilterKLibsTest",
    modulePath: "sources/amper-cli",
    keptTests: [
      "jar and aar files are dropped",
      "published klib with manifest entry is kept",
      "redirect artifact without klib manifest entry is dropped",
      "mixed classpath keeps only loadable klibs",
    ],
  },
  {
    name: "org.jetbrains.amper.nativecompiler.IncrementalKotlinCompilerTest",
    modulePath: "sources/amper-native-compiler",
    keptTests: [
      "an edit of a signature compiles the files that use it",
      "the classes of a deleted file are deleted",
    ],
  },
  {
    name: "org.jetbrains.amper.nativecompiler.KoinIncrementalCompilationTest",
    modulePath: "sources/amper-native-compiler",
    keptTests: [
      "an edit compiles the Koin modules that provide the class but not the other provided classes",
      "the calls in other files are checked when a definition is removed where Koin starts",
    ],
  },
  {
    name: "org.jetbrains.amper.android.lint.AndroidLintTest",
    modulePath: "sources/android-integration/amper-android-lint-test",
    keptTests: [],
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.BuildGraphTest",
    modulePath: "sources/dependency-resolution",
    keptTests: ["maven profile jdk activation org_xmlunit xmlunit-core 2_10_3 java 11"],
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.ConflictResolutionTest",
    modulePath: "sources/dependency-resolution",
    keptTests: ["every node of the graph is registered as a conflict candidate between waves"],
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.DRConcurrencyTest",
    modulePath: "sources/dependency-resolution",
    keptTests: [],
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.DependencyFileTest",
    modulePath: "sources/dependency-resolution",
    keptTests: ["org_jetbrains_compose_ui ui 1_5_10 kmp library resolution"],
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.ResolveFromMavenLocalTest",
    modulePath: "sources/dependency-resolution",
    keptTests: ["release artifacts are resolved from mavenLocal"],
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.ResolverTest",
    modulePath: "sources/dependency-resolution",
    keptTests: ["invalid version is correctly reported"],
  },
  {
    name: "org.jetbrains.amper.dependency.resolution.maven.PomResolveTest",
    modulePath: "sources/dependency-resolution",
    keptTests: ["maven profile activation condition system property is NOT defined"],
  },
  {
    name: "org.jetbrains.amper.android.sdk.provisioning.AndroidSdkProviderTest",
    modulePath: "sources/android-integration/amper-android-sdk-provisioning",
    keptTests: [
      "installs a fresh package from the remote repository",
      "serves repeated requests for the same package from the in-memory cache",
      "reads an already-installed local package without contacting the network",
      "redownloads and reports a problem when the local package manifest is missing",
      "returns an error when the requested package version does not exist",
      "reuses the persisted repository listing across separate provider instances",
      "system image display name includes abi, api level, and services tag",
    ],
  },
  {
    name: "org.jetbrains.amper.jdk.provisioning.JdkProviderTest",
    modulePath: "sources/amper-jdk-provisioning",
    keptTests: ["provisionJdk_entriesWithLeadingDotDir"],
  },
  {
    name: "org.jetbrains.amper.frontend.dr.resolver.BomTest",
    modulePath: "sources/frontend/dr",
    keptTests: [
      "resolving version of a direct dependency from BOM",
      "repeated module dependency resolves versions from its BOM",
    ],
  },
  {
    name: "org.jetbrains.amper.frontend.dr.resolver.DependencyInsightsTest",
    modulePath: "sources/frontend/dr",
    keptTests: ["test jvm-dependency-insights - G"],
  },
  {
    name: "org.jetbrains.amper.frontend.dr.resolver.DiagnosticsTest",
    modulePath: "sources/frontend/dr",
    keptTests: [
      "overridden version for BOM version is not displayed for unspecified versions",
      "JVM-only library declared directly in a native module is reported as an error",
    ],
  },
  {
    name: "org.jetbrains.amper.frontend.dr.resolver.GraphSerializationTest",
    modulePath: "sources/frontend/dr",
    keptTests: [
      "serializationTestJava",
      "all classes implementing Message are annotated with Serializable and properly registered",
      "all classes implementing DependencyNodePlain are annotated with Serializable and properly registered",
    ],
  },
  {
    name: "org.jetbrains.amper.frontend.dr.resolver.ModuleDependenciesGraphMultiplatformTest",
    modulePath: "sources/frontend/dr",
    keptTests: [
      "test sync empty jvm module",
      "test android transitive module dependencies fallback to jvm",
      "test finding KMP library for platform-specific variant",
    ],
  },
  {
    name: "org.jetbrains.amper.frontend.dr.resolver.ModuleDependenciesGraphTest",
    modulePath: "sources/frontend/dr",
    keptTests: [
      "repeated module dependency keeps its module dependencies",
      "module dependency loop is cut",
      "getExternalDependencies expands shared node once",
    ],
  },
];
