export type SlowTestClass = { name: string; modulePath: string; keptTests: string[] };

export const slowTestClasses: SlowTestClass[] = [
  {
    name: "org.jetbrains.amper.dependency.resolution.BuildGraphTest",
    modulePath: "sources/dependency-resolution",
    keptTests: [
      "maven profile jdk activation org_xmlunit xmlunit-core 2_10_3 java 11",
      "resolving unspecified versions of android dependencies from BOM",
      "androidx_sqlite sqlite 2_5_0-alpha11 android",
      "resolving multiplatform library for unsupported set of platforms",
    ],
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
    name: "org.jetbrains.amper.frontend.dr.resolver.DiagnosticsTest",
    modulePath: "sources/frontend/dr",
    keptTests: [
      "overridden version for BOM version is not displayed for unspecified versions",
      "JVM-only library declared directly in a native module is reported as an error",
      "platform-specific module of a directly declared KMP library is not transitive",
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
    name: "org.jetbrains.amper.frontend.dr.resolver.DependencyInsightsTest",
    modulePath: "sources/frontend/dr",
    keptTests: ["test jvm-dependency-insights - G"],
  },
];
