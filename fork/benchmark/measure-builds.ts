import { rmSync } from "node:fs";
import { loadavg } from "node:os";
import { join } from "node:path";
import { exitWith, findLauncher, parseCommandLine, positiveNumber } from "../commandLine";
import { replaceIn } from "./edits";
import { freeMemoryPercentage } from "./freeMemory";
import { peakGigabytes } from "./peakMemory";
import type { Process } from "./processTree";
import { smallestProject } from "./testProject";
import { type KotlinRun, Workspace } from "./workspace";

const usage = `Usage: bun fork/benchmark/measure-builds.ts <kotlin> <clean|no-change|edit|test|check> [options]

Measures builds of the test project: a clean build, a build without a change, a
build after an edit of one function body, the tests, or the check of a plugin
after such an edit, which needs --with-plugin. Every copy is built once before
it is measured.
Exits with 1 when a build fails or leaves a process running, or when free
memory runs low.
The whole log of a failed build is kept in the temp folder.

  <kotlin>            the launcher of the toolchain to measure
  --copies 1,2,4      how many copies to build at once, one line each (default 1)
  --files 900         enlarge the project to this many Kotlin files (at least ${smallestProject})
  --with-plugin       add a plugin to the project that checks its code for the JVM
  --min-free 12       stop when less than this percentage of memory is free (default 12)`;

type Task = { command: string[]; prepare: (project: string) => void };
type MemoryUse = { peakGigabytes: number; ranLow: boolean };
type FinishedRuns = { runs: KotlinRun[]; totalSeconds: number; memory: MemoryUse; leftRunning: Process[] };

const removeBuild = (project: string) => rmSync(join(project, "build"), { recursive: true, force: true });

const editFunctionBody = replaceIn("ui/src/ServingsLabel.kt", '"1 serving', '"1 serving!');
const changeNothing = () => {};

const tasks = new Map<string, Task>([
  ["clean", { command: ["build"], prepare: removeBuild }],
  ["no-change", { command: ["build"], prepare: changeNothing }],
  ["edit", { command: ["build"], prepare: editFunctionBody }],
  ["test", { command: ["test"], prepare: changeNothing }],
]);
const tasksWithPlugin = new Map([...tasks, ["check", { command: ["check", "codeStyle"], prepare: editFunctionBody }]]);

const { values: options, positionals } = parseCommandLine(usage, {
  allowPositionals: true,
  options: {
    copies: { type: "string", default: "1" },
    files: { type: "string" },
    "min-free": { type: "string", default: "12" },
    "with-plugin": { type: "boolean", default: false },
  },
});
if (positionals.length !== 2) exitWith(usage);
const withPlugin = options["with-plugin"];
const task = (withPlugin ? tasksWithPlugin : tasks).get(positionals[1]) ?? exitWith(usage);
const counts = options.copies.split(",").map((count) => positiveNumber("--copies", count));
const kotlinFiles = options.files === undefined ? smallestProject : positiveNumber("--files", options.files);
if (kotlinFiles < smallestProject) exitWith(`--files takes at least ${smallestProject}, the size of the test project`);
const lowestFreePercentage = positiveNumber("--min-free", options["min-free"]);
const workspace = new Workspace(findLauncher(positionals[0]));
const copies: string[] = [];

async function watchMemory(finished: Promise<unknown>): Promise<MemoryUse> {
  let ranLow = false;
  const peak = await peakGigabytes(workspace.processes, finished, {
    everyMilliseconds: 50,
    afterEachSample: () => {
      ranLow ||= freeMemoryPercentage() < lowestFreePercentage;
      if (ranLow) workspace.processes.stop();
    },
  });
  return { peakGigabytes: peak, ranLow };
}

async function runAtOnce(name: string, projects: string[]): Promise<FinishedRuns> {
  const started = performance.now();
  const running = Promise.all(projects.map((project) => workspace.run(name, task.command, project)));
  const memory = await watchMemory(running);
  const runs = await running;
  const totalSeconds = (performance.now() - started) / 1000;
  const leftRunning = workspace.stopLeftRunning();
  if (leftRunning.length > 0) process.exitCode = 1;
  return { runs, totalSeconds, memory, leftRunning };
}

function exitIfStoppedOrFailed({ runs, memory }: FinishedRuns): void {
  if (memory.ranLow) console.error(`Stopped: less than ${lowestFreePercentage}% of free memory was left`);
  if (memory.ranLow || runs.some(({ exitCode }) => exitCode !== 0)) process.exit(1);
}

async function prepareCopies(count: number): Promise<string[]> {
  while (copies.length < count) {
    const copy = workspace.addProject(`copy-${copies.length + 1}`, { kotlinFiles, withPlugin });
    exitIfStoppedOrFailed(await runAtOnce("The first build", [copy]));
    copies.push(copy);
  }
  const used = copies.slice(0, count);
  used.forEach(task.prepare);
  return used;
}

async function measure(count: number): Promise<void> {
  const projects = await prepareCopies(count);
  const load = loadavg()[0];
  const finished = await runAtOnce("A measured build", projects);
  const { runs, totalSeconds, memory, leftRunning } = finished;
  const seconds = runs.map((run) => run.seconds);
  const cpuSeconds = [...runs, ...leftRunning].reduce((sum, each) => sum + each.cpuSeconds, 0);
  const figures = [
    `${totalSeconds.toFixed(1)} s in total`,
    `fastest ${Math.min(...seconds).toFixed(1)} s`,
    `slowest ${Math.max(...seconds).toFixed(1)} s`,
    `${cpuSeconds.toFixed(1)} s CPU`,
    `peak ${memory.peakGigabytes.toFixed(2)} GB`,
    `${runs.filter(({ exitCode }) => exitCode !== 0).length} failed`,
    `${leftRunning.length} left running`,
    `load before ${load.toFixed(1)}`,
  ];
  console.log(`${count} at once: ${figures.join(", ")}`);
  exitIfStoppedOrFailed(finished);
}

for (const count of counts) await measure(count);
