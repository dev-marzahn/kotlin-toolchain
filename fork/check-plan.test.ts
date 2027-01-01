import { expect, test } from "bun:test";
import { planCheck, planEveryTest } from "./check-plan";

const modulePaths = [
  "build-sources/amper-distribution",
  "repository-restrictions",
  "sources/amper-cli",
  "sources/core",
  "sources/core/core-resources",
  "sources/downloads",
  "sources/test-integration/amper-backend-test",
  "sources/test-integration/amper-cli-test",
];
const everyFastModule = ["amper-distribution", "repository-restrictions", "amper-cli", "core", "core-resources", "downloads"];
const everyModule = [...everyFastModule, "amper-backend-test", "amper-cli-test"];
const testedForEveryChange = ["repository-restrictions", "amper-cli"];
const slowTestClasses = [
  { name: "com.example.DownloadTest", modulePath: "sources/downloads", keptTests: ["small file"] },
  { name: "com.example.MirrorTest", modulePath: "sources/downloads", keptTests: ["first mirror", "no mirror"] },
  { name: "com.example.UpdateTest", modulePath: "sources/amper-cli", keptTests: ["newest version"] },
];
const nothingCompiledOnly = { modules: [], classes: [] };
const nothingKept = { modules: [], tests: [] };

function plan(...changedFiles: string[]) {
  return planWithLimit(Infinity, changedFiles);
}

function planWithLimit(changedModuleLimit: number, changedFiles: string[]) {
  return planCheck(changedFiles, modulePaths, slowTestClasses, changedModuleLimit);
}

test("a change to Markdown only checks nothing", () => {
  expect(plan("README.md", "sources/core/README.md", "sources/downloads/README.md", "fork/notes.md")).toEqual({
    scriptTests: [],
    builtModules: [],
    testedModules: [],
    compiledOnly: nothingCompiledOnly,
    leftOutModules: [],
    leftOutClasses: [],
    keptTests: nothingKept,
  });
});

test("the modules that hold a changed file are tested, next to those tested for every change", () => {
  const { testedModules } = plan("sources/core/src/A.kt", "sources/core/src/B.kt", "README.md");
  expect(testedModules).toEqual([...testedForEveryChange, "core"]);
});

test("a file in a nested module belongs to the nested module alone", () => {
  const { testedModules } = plan("sources/core/core-resources/module.yaml");
  expect(testedModules).toEqual([...testedForEveryChange, "core-resources"]);
});

test.each([
  "project.yaml",
  "CHANGES.txt",
  "sources/common.module-template.yaml",
  "sources/a-deleted-module/src/A.kt",
  "sources/test-integration/test-projects/app/module.yaml",
  "examples/app/module.yaml",
])("a change to %s, which no module holds, tests no further module", (file) => {
  expect(plan(file).testedModules).toEqual(testedForEveryChange);
});

test("a change to libs.versions.toml tests the module whose tests read it", () => {
  expect(plan("libs.versions.toml").testedModules).toEqual([...testedForEveryChange, "amper-distribution"]);
});

test.each(["sources/core/src/A.kt", "libs.versions.toml", "fork/check.ts"])(
  "a change to %s compiles every module, in the build or with the tests",
  (file) => {
    const { builtModules, testedModules, compiledOnly } = plan(file);
    expect([...new Set([...builtModules, ...testedModules, ...compiledOnly.modules])].sort()).toEqual(everyModule.toSorted());
  },
);

test("the modules at the end of the longest chain are compiled with the tests, not in the build", () => {
  const { builtModules, testedModules, compiledOnly } = plan("sources/amper-cli/src/A.kt");
  expect(builtModules).not.toContain("amper-cli");
  expect(builtModules).not.toContain("amper-backend-test");
  expect(testedModules).toEqual(testedForEveryChange);
  expect(compiledOnly).toEqual({ modules: ["amper-backend-test"], classes: ["org.jetbrains.amper.backend.test.*"] });
});

test("a changed module of integration tests is named as left out", () => {
  const { testedModules, leftOutModules } = plan("sources/test-integration/amper-cli-test/test/A.kt");
  expect(testedModules).toEqual(testedForEveryChange);
  expect(leftOutModules).toEqual(["amper-cli-test"]);
});

test("above the limit, the modules with the most changed files are tested and the others named as left out", () => {
  const { builtModules, testedModules, leftOutModules, leftOutClasses, keptTests } = planWithLimit(2, [
    "libs.versions.toml",
    "sources/core/core-resources/src/A.kt",
    "sources/core/core-resources/src/B.kt",
    "sources/core/src/A.kt",
    "sources/core/src/B.kt",
    "sources/core/src/C.kt",
    "sources/downloads/src/A.kt",
    "sources/test-integration/amper-cli-test/test/A.kt",
  ]);
  expect(testedModules).toEqual([...testedForEveryChange, "core", "core-resources"]);
  expect(leftOutModules).toEqual(["amper-distribution", "downloads", "amper-cli-test"]);
  expect(leftOutClasses).toEqual(["com.example.UpdateTest"]);
  expect(keptTests).toEqual(nothingKept);
  expect(builtModules).toContain("downloads");
});

test("the modules tested for every change don't count towards the limit", () => {
  const { testedModules, leftOutModules, keptTests } = planWithLimit(1, [
    "repository-restrictions/test/A.kt",
    "sources/amper-cli/src/A.kt",
    "sources/amper-cli/src/B.kt",
    "sources/core/src/A.kt",
  ]);
  expect(testedModules).toEqual([...testedForEveryChange, "core"]);
  expect(leftOutModules).toEqual([]);
  expect(keptTests.modules).toEqual(["amper-cli"]);
});

test("a change to a script under fork/ runs all tests of the scripts, any other only those of the plan's own lists", () => {
  expect(plan("fork/check.ts").scriptTests).toEqual(["./fork"]);
  expect(plan("sources/core/src/A.kt").scriptTests).toEqual(["./fork/slow-tests.test.ts", "./fork/last-modules.test.ts"]);
});

test("a change in the module of slow classes keeps a few of their tests", () => {
  const { leftOutClasses, keptTests } = plan("sources/downloads/src/A.kt");
  expect(leftOutClasses).toEqual(["com.example.DownloadTest", "com.example.MirrorTest", "com.example.UpdateTest"]);
  expect(keptTests).toEqual({
    modules: ["downloads"],
    tests: [
      "com.example.DownloadTest.small file",
      "com.example.MirrorTest.first mirror",
      "com.example.MirrorTest.no mirror",
    ],
  });
});

test("the slow classes of a module that every change tests are left out whole when it didn't change", () => {
  const { leftOutClasses, keptTests } = plan("sources/core/src/A.kt");
  expect(leftOutClasses).toEqual(["com.example.UpdateTest"]);
  expect(keptTests).toEqual(nothingKept);
});

test("every test means the scripts' tests and those of every module, with no class left out", () => {
  const { builtModules, ...tests } = planEveryTest(modulePaths);
  expect(builtModules.toSorted()).toEqual(everyModule.toSorted());
  expect(tests).toEqual({
    scriptTests: ["./fork"],
    testedModules: everyFastModule,
    compiledOnly: nothingCompiledOnly,
    leftOutModules: [],
    leftOutClasses: [],
    keptTests: nothingKept,
  });
});
