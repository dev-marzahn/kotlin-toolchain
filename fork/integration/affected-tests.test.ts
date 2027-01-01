import { expect, test } from "bun:test";
import { exists } from "node:fs/promises";
import { join } from "node:path";
import { affectedTestClasses, areaOf, features, sourcesOfNoTest } from "./affected-tests";
import { readIntegrationTestClasses, repositoryRoot } from "./test-classes";

const everyClass = await readIntegrationTestClasses();

function affectedBy(...files: string[]): string[] {
  return affectedTestClasses(files, everyClass).map(({ name }) => name.split(".").at(-1)!);
}

const cliTests = "sources/test-integration/amper-cli-test/test/org/jetbrains/amper/cli/test";
const cliSources = "sources/amper-cli/src/org/jetbrains/amper";

test("a changed test class runs itself", () => {
  expect(affectedBy(`${cliTests}/core/TypoTest.kt`)).toEqual(["TypoTest"]);
});

test("a changed helper runs the tests of its package, and one that no test class lies beside those of its module", () => {
  const areas = affectedTestClasses([`${cliTests}/android/apkInspection.kt`], everyClass).map(areaOf);
  expect([...new Set(areas)]).toEqual(["android"]);
  expect(affectedBy(`${cliTests}/utils/fileAssertions.kt`)).toEqual(
    everyClass.filter(({ module }) => module === "amper-cli-test").map(({ name }) => name.split(".").at(-1)!),
  );
});

test("a changed test project runs the classes that name it, and an example also the class that builds every example", () => {
  expect(affectedBy("sources/test-integration/test-projects/ktor-openapi/module.yaml")).toEqual(["KtorOpenApiTest"]);
  expect(affectedBy("examples/ktor-simplest-sample/module.yaml")).toEqual(["ExampleProjectsTest"]);
});

test.each([
  [`${cliSources}/tasks/android/A.kt`, ["AndroidProjectsTest", "ComposeResourcesTest", "ShowDependenciesCommandTest"]],
  [`${cliSources}/tasks/ios/A.kt`, ["ComposeResourcesTest", "NativeRuntimeTest", "iOSSimulatorTest"]],
  [`${cliSources}/tasks/js/A.kt`, ["JsPlainObjectsTest", "GradleMetadataGenerationTest", "WasmJsProjectsTest"]],
  [`${cliSources}/tasks/compose/A.kt`, ["WasmJsProjectsTest", "IosProjectsTest", "iOSExamplesSimulatorTest"]],
  ["sources/libraries/desktop-packaging/src/A.kt", ["ComposeDesktopDmgTest", "Jdk27Test", "PluginAppVersionTest"]],
  ["sources/amper-maven-publish/src/A.kt", ["PublishCommandTest", "ComposeResourcesTest", "CommandFusEventsTest"]],
  [`${cliSources}/test/TestFilter.kt`, ["TestFiltersTest", "AmperTestFormatTest", "WasmJsProjectsTest"]],
])("%s runs the classes of every area that use the feature", (file, classes) => {
  expect(affectedBy(file)).toEqual(expect.arrayContaining(classes));
  expect(affectedBy(file)).not.toContain("VersionCatalogTest");
});

test("a feature runs a class whose test projects use it, although the class doesn't name it", () => {
  const compilerPlugins = everyClass.find(({ name }) => name.endsWith(".CompilerPluginsTest"))!;
  expect(compilerPlugins.source).not.toMatch(/android/i);
  expect(affectedBy("sources/libraries/android-packaging/src/A.kt")).toContain("CompilerPluginsTest");
});

test("a feature runs the classes that create their projects, as no settings show what these use", () => {
  expect(affectedBy("sources/analytics/amper-fus-analytics/src/A.kt")).toContain("KtcBootstrapTest");
});

test.each([
  "sources/core/src/A.kt",
  "sources/test-base/src/A.kt",
  "sources/a-new-module/src/A.kt",
  "build-sources/amper-distribution/src/A.kt",
  "build-sources/generate-build-properties/src/A.kt",
  "build-sources/a-new-plugin/src/A.kt",
  "libs.versions.toml",
  "a-new-file",
])("%s, which has no entry, runs every test", (file) => {
  expect(affectedTestClasses([file], everyClass)).toEqual(everyClass);
});

test("a template's own tests are part of the product", () => {
  const template = "sources/amper-project-templates/resources/templates/jvm-cli";
  expect(affectedBy(`${template}/test/WorldTest.kt`)).toEqual(affectedBy(`${template}/src/main.kt`));
  expect(affectedBy(`${template}/test/WorldTest.kt`)).toContain("ProjectTemplatesTest");
});

test.each([
  "README.md",
  "sources/core/README.md",
  "docs/src/index.md",
  "sources/core/test/ATest.kt",
  "sources/frontend/dr/testData/projects/app/module.yaml",
  "fork/check.ts",
])("%s affects no integration test", (file) => {
  expect(affectedBy(file)).toEqual([]);
});

test.each([...features.flatMap(({ sources }) => sources), ...sourcesOfNoTest])("%s, which has an entry, exists", async (source) => {
  expect(await exists(join(repositoryRoot, source)), "update fork/integration/affected-tests.ts").toBe(true);
});
