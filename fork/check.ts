import { $ } from "bun";
import { join } from "node:path";
import { modules } from "../project.yaml";
import { planCheck } from "./check-plan";

const repositoryRoot = join(import.meta.dir, "..");
$.cwd(repositoryRoot);

const { testsScripts, testedModules } = planCheck(await filesChangedSince(await baseCommit()), modules);

if (testsScripts) await run("The tests of the scripts", ["bun", "test", "./fork"]);
if (testedModules.length > 0) {
  await run("The build", ["./kotlin", "build"]);
  await run("The fast tests", [
    "./kotlin",
    "test",
    "--exclude-tag=slow",
    ...testedModules.map((module) => `--include-module=${module}`),
  ]);
}
console.log("Check passed");

async function baseCommit(): Promise<string> {
  return process.env.BASE_SHA || (await $`git merge-base HEAD origin/no-gradle`.text()).trim();
}

async function filesChangedSince(base: string): Promise<string[]> {
  const [tracked, untracked] = await Promise.all([
    $`git diff --name-only --no-renames -z ${base} --`.text(),
    $`git ls-files --others --exclude-standard -z`.text(),
  ]);
  return (tracked + untracked).split("\0").filter((file) => file !== "");
}

async function run(step: string, command: string[]): Promise<void> {
  console.log(`\n${step}: ${command.join(" ")}`);
  const exitCode = await Bun.spawn(command, { cwd: repositoryRoot, stdio: ["ignore", "inherit", "inherit"] }).exited;
  if (exitCode === 0) return;
  console.error(`\n${step} failed with exit code ${exitCode}`);
  process.exit(1);
}
