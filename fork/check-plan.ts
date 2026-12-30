import { basename } from "node:path";
import type { SlowTestClass } from "./slow-tests";

export type CheckPlan = {
  scriptTests: string[];
  testedModules: string[];
  leftOutClasses: string[];
  keptTests: { modules: string[]; tests: string[] };
};

const rulesModule = "repository-restrictions";
const scriptsFolder = "fork/";
const rulesOfTheNotes = "cliff.toml";
const everyScriptTest = "./fork";
const slowClassesTest = "./fork/slow-tests.test.ts";
const integrationTestsFolder = "sources/test-integration/";
const foldersNoFastTestReads = [
  ".github/",
  ".idea/",
  "ai-evals/",
  "docs/",
  "examples/",
  scriptsFolder,
  integrationTestsFolder,
];

export function planEveryTest(modulePaths: string[]): CheckPlan {
  return {
    scriptTests: [everyScriptTest],
    testedModules: moduleNames(fastModules(modulePaths)),
    leftOutClasses: [],
    keptTests: testsToKeep([]),
  };
}

export function planCheck(
  changedFiles: string[],
  modulePaths: string[],
  slowTestClasses: SlowTestClass[],
): CheckPlan {
  const checkedFiles = changedFiles.filter((file) => !file.endsWith(".md"));
  if (checkedFiles.length === 0) {
    return { scriptTests: [], testedModules: [], leftOutClasses: [], keptTests: testsToKeep([]) };
  }

  const hasChangeIn = (folder: string) => checkedFiles.some((file) => file.startsWith(folder));
  const fastModulePaths = fastModules(modulePaths);
  const affectedPaths = new Set(checkedFiles.flatMap((file) => modulesAffectedBy(file, fastModulePaths)));
  return {
    scriptTests: [
      hasChangeIn(scriptsFolder) || checkedFiles.includes(rulesOfTheNotes) ? everyScriptTest : slowClassesTest,
    ],
    testedModules: moduleNames([rulesModule, ...affectedPaths]),
    leftOutClasses: slowTestClasses.filter(({ modulePath }) => affectedPaths.has(modulePath)).map(({ name }) => name),
    keptTests: testsToKeep(slowTestClasses.filter(({ modulePath }) => hasChangeIn(`${modulePath}/`))),
  };
}

function testsToKeep(changedClasses: SlowTestClass[]): CheckPlan["keptTests"] {
  return {
    modules: moduleNames(changedClasses.map(({ modulePath }) => modulePath)),
    tests: changedClasses.flatMap(({ name, keptTests }) => keptTests.map((test) => `${name}.${test}`)),
  };
}

function moduleNames(modulePaths: string[]): string[] {
  return [...new Set(modulePaths.map((path) => basename(path)))];
}

function fastModules(modulePaths: string[]): string[] {
  return modulePaths.filter((path) => !path.startsWith(integrationTestsFolder));
}

function modulesAffectedBy(file: string, modulePaths: string[]): string[] {
  if (foldersNoFastTestReads.some((folder) => file.startsWith(folder))) return [];
  const holders = modulePaths.filter((path) => file.startsWith(`${path}/`));
  const innermost = holders.sort((a, b) => b.length - a.length).at(0);
  return innermost ? [innermost] : modulePaths;
}
