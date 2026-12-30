import { mkdirSync, renameSync, rmSync } from "node:fs";
import { join } from "node:path";
import { exitWith, findLauncher, parseCommandLine } from "../commandLine";
import { differences, emptyOutputs, readCompiledOutput } from "./compiledOutput";
import { edits } from "./edits";
import { Workspace } from "./workspace";

const usage = `Usage: bun fork/benchmark/compare-incremental.ts <kotlin>

Makes one edit after the other in a copy of the test project. After each it
builds incrementally and clean, and compares the compiled output.
Exits with 1 when any file differs, a build fails or a clean build is empty.
The whole log of a failed build is kept in the temp folder.

  <kotlin>  the launcher of the toolchain to check`;

type Comparison = { matches: boolean; report: string };

const { positionals } = parseCommandLine(usage, { allowPositionals: true });
if (positionals.length !== 1) exitWith(usage);
const workspace = new Workspace(findLauncher(positionals[0]));
const project = workspace.addProject("project");
const build = join(project, "build");
const incrementalBuild = join(workspace.directory, "incremental-build");

function describeEmptyOutput(buildName: string): string | undefined {
  const empty = emptyOutputs(project);
  return empty.length === 0 ? undefined : `${buildName} left no compiled output in ${empty.join(" and ")}`;
}

async function compareBuilds(): Promise<Comparison> {
  const incremental = await workspace.run("the incremental build", ["build"], project);
  const incrementalFailure = workspace.reportFailure(incremental);
  if (incrementalFailure) return { matches: false, report: incrementalFailure };
  const incrementalOutput = readCompiledOutput(project);
  mkdirSync(build, { recursive: true });
  renameSync(build, incrementalBuild);
  try {
    const clean = await workspace.run("the clean build", ["build"], project);
    const cleanFailure = workspace.reportFailure(clean) ?? describeEmptyOutput(clean.name);
    if (cleanFailure) return { matches: false, report: cleanFailure };
    const cleanOutput = readCompiledOutput(project);
    const found = differences(incrementalOutput, cleanOutput);
    const times = `incremental ${incremental.seconds.toFixed(1)} s, clean ${clean.seconds.toFixed(1)} s`;
    const summary = `${times}, ${cleanOutput.size} files, ${found.length} differ`;
    return { matches: found.length === 0, report: [summary, ...found.map((each) => `  ${each}`)].join("\n") };
  } finally {
    rmSync(build, { recursive: true, force: true });
    renameSync(incrementalBuild, build);
  }
}

const firstBuild = await workspace.run("The first build", ["build"], project);
const firstFailure = workspace.reportFailure(firstBuild) ?? describeEmptyOutput(firstBuild.name);
if (firstFailure) {
  console.error(firstFailure);
  process.exit(1);
}

let allMatch = true;
for (const [name, edit] of Object.entries(edits)) {
  edit(project);
  const { matches, report } = await compareBuilds();
  console.log(`${name}: ${report}`);
  allMatch &&= matches;
}
process.exit(allMatch ? 0 : 1);
