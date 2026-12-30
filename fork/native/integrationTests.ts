import { Glob, XML } from "bun";
import { readFileSync, rmSync } from "node:fs";
import { join } from "node:path";
import type { Report } from "./report";
import { repositoryRoot, runKotlinInRepository } from "./repository";
import type { TestClass } from "./testClasses";
import type { TimeLimit } from "./timeLimit";

type TestCase = { "@name": string; failure?: unknown; error?: unknown; skipped?: unknown };
type TestReport = { testsuite: { testcase?: TestCase | TestCase[] } };
type Results = { passed: string[]; failed: string[]; skipped: string[] };

export async function runTestClass(
  { module, qualifiedName }: TestClass,
  timeLimit: TimeLimit,
  report: Report,
): Promise<"passed" | "skipped"> {
  const reports = join("build/reports", module);
  rmSync(join(repositoryRoot, reports), { recursive: true, force: true });
  const command = ["test", `--include-module=${module}`, `--include-classes=${qualifiedName}`];
  const exitCode = await runKotlinInRepository(command, timeLimit, report);
  const { passed, failed, skipped } = readResults(reports);
  report(`${passed.length} passed, ${failed.length} failed, ${skipped.length} skipped`);
  if (failed.length > 0) report(`failed: ${failed.join(" and ")}`);
  if (exitCode !== 0) throw new Error(`The test run failed with exit code ${exitCode}`);
  if (passed.length + skipped.length === 0) throw new Error("The test run reported no test");
  return passed.length > 0 ? "passed" : "skipped";
}

function readResults(reports: string): Results {
  const files = new Glob(join(reports, "**/TEST-*.xml")).scanSync({ cwd: repositoryRoot, absolute: true });
  const testCases = [...files].flatMap(readTestCases);
  const { passed = [], failed = [], skipped = [] } = Object.groupBy(testCases, resultOf);
  const names = (cases: TestCase[]) => cases.map((testCase) => testCase["@name"]);
  return { passed: names(passed), failed: names(failed), skipped: names(skipped) };
}

function readTestCases(file: string): TestCase[] {
  const { testsuite } = XML.parse(readFileSync(file, "utf8")) as TestReport;
  return [testsuite.testcase ?? []].flat();
}

function resultOf(testCase: TestCase): keyof Results {
  if ("failure" in testCase || "error" in testCase) return "failed";
  return "skipped" in testCase ? "skipped" : "passed";
}
