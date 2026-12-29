import { basename } from "node:path";

export type CheckPlan = { testsScripts: boolean; testedModules: string[] };

const rulesModule = "repository-restrictions";
const scriptsFolder = "fork/";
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

export function planCheck(changedFiles: string[], modulePaths: string[]): CheckPlan {
  const checkedFiles = changedFiles.filter((file) => !file.endsWith(".md"));
  if (checkedFiles.length === 0) return { testsScripts: false, testedModules: [] };

  const fastModulePaths = modulePaths.filter((path) => !path.startsWith(integrationTestsFolder));
  const affectedPaths = checkedFiles.flatMap((file) => modulesAffectedBy(file, fastModulePaths));
  return {
    testsScripts: checkedFiles.some((file) => file.startsWith(scriptsFolder)),
    testedModules: [...new Set([rulesModule, ...affectedPaths.map((path) => basename(path))])],
  };
}

function modulesAffectedBy(file: string, modulePaths: string[]): string[] {
  if (foldersNoFastTestReads.some((folder) => file.startsWith(folder))) return [];
  const holders = modulePaths.filter((path) => file.startsWith(`${path}/`));
  const innermost = holders.sort((a, b) => b.length - a.length).at(0);
  return innermost ? [innermost] : modulePaths;
}
