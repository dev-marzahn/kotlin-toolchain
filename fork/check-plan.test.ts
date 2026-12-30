import { expect, test } from "bun:test";
import { planCheck, planEveryTest } from "./check-plan";

const modulePaths = [
  "repository-restrictions",
  "sources/amper-cli",
  "sources/core",
  "sources/core/core-resources",
  "sources/downloads",
  "sources/test-integration/amper-cli-test",
];
const everyFastModule = ["repository-restrictions", "amper-cli", "core", "core-resources", "downloads"];
const slowTestClasses = [
  { name: "com.example.DownloadTest", modulePath: "sources/downloads", keptTests: ["small file"] },
  { name: "com.example.MirrorTest", modulePath: "sources/downloads", keptTests: ["first mirror", "no mirror"] },
];
const nothingKept = { modules: [], tests: [] };

function plan(...changedFiles: string[]) {
  return planCheck(changedFiles, modulePaths, slowTestClasses);
}

test("a change to Markdown only checks nothing", () => {
  expect(plan("README.md", "sources/core/README.md", "sources/downloads/README.md", "fork/notes.md")).toEqual({
    scriptTests: [],
    testedModules: [],
    leftOutClasses: [],
    keptTests: nothingKept,
  });
});

test("the modules that hold a changed file are tested, and the repository's rules with them", () => {
  const { testedModules } = plan("sources/core/src/A.kt", "sources/core/src/B.kt", "README.md");
  expect(testedModules).toEqual(["repository-restrictions", "core"]);
});

test("a file in a nested module belongs to the nested module alone", () => {
  const { testedModules } = plan("sources/core/core-resources/module.yaml");
  expect(testedModules).toEqual(["repository-restrictions", "core-resources"]);
});

test.each([
  "libs.versions.toml",
  "project.yaml",
  "sources/common.module-template.yaml",
  "sources/a-deleted-module/src/A.kt",
])("a change to %s, which no module holds, tests every module but the integration tests", (file) => {
  expect(plan(file).testedModules).toEqual(everyFastModule);
});

test.each([
  "sources/test-integration/amper-cli-test/test/A.kt",
  "sources/test-integration/test-projects/app/module.yaml",
  "examples/app/module.yaml",
])("a change to %s, which no fast test reads, checks the repository's rules only", (file) => {
  expect(plan(file).testedModules).toEqual(["repository-restrictions"]);
});

test("a change to a script or to the rules of the notes runs all tests of the scripts, any other only the one of the slow classes", () => {
  expect(plan("fork/check.ts").scriptTests).toEqual(["./fork"]);
  expect(plan("cliff.toml").scriptTests).toEqual(["./fork"]);
  expect(plan("sources/core/src/A.kt").scriptTests).toEqual(["./fork/slow-tests.test.ts"]);
});

test("the slow classes are left out whole when every module is tested but their own didn't change", () => {
  const { leftOutClasses, keptTests } = plan("libs.versions.toml");
  expect(leftOutClasses).toEqual(["com.example.DownloadTest", "com.example.MirrorTest"]);
  expect(keptTests).toEqual(nothingKept);
});

test("a change in the module of slow classes keeps a few of their tests", () => {
  const { leftOutClasses, keptTests } = plan("sources/downloads/src/A.kt", "libs.versions.toml");
  expect(leftOutClasses).toEqual(["com.example.DownloadTest", "com.example.MirrorTest"]);
  expect(keptTests).toEqual({
    modules: ["downloads"],
    tests: [
      "com.example.DownloadTest.small file",
      "com.example.MirrorTest.first mirror",
      "com.example.MirrorTest.no mirror",
    ],
  });
});

test("a slow class of a module that isn't tested is not named as left out", () => {
  expect(plan("sources/core/src/A.kt").leftOutClasses).toEqual([]);
});

test("every test means the scripts' tests and those of every module, with no class left out", () => {
  expect(planEveryTest(modulePaths)).toEqual({
    scriptTests: ["./fork"],
    testedModules: everyFastModule,
    leftOutClasses: [],
    keptTests: nothingKept,
  });
});
