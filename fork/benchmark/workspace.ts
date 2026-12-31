import { randomUUID } from "node:crypto";
import { closeSync, copyFileSync, mkdtempSync, openSync, readFileSync, realpathSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { atExit } from "./atExit";
import { commandLineOf, type Process, ProcessTree } from "./processTree";
import { copyTestProject, type TestProjectOptions } from "./testProject";

export type KotlinRun = { name: string; exitCode: number; seconds: number; cpuSeconds: number; log: string };

export class Workspace implements Disposable {
  readonly directory = realpathSync(mkdtempSync(join(tmpdir(), "kotlin-benchmark-")));
  readonly processes = new ProcessTree();
  private readonly unreportedFailures = new Set<KotlinRun>();

  constructor(
    private readonly kotlin: string,
    private readonly environment: NodeJS.ProcessEnv = process.env,
  ) {
    atExit(() => this[Symbol.dispose]());
  }

  [Symbol.dispose](): void {
    try {
      this.processes.stop();
    } finally {
      this.reportAndRemove();
    }
  }

  addProject(name: string, options?: TestProjectOptions): string {
    const project = join(this.directory, name);
    copyTestProject(project, options);
    return project;
  }

  async run(name: string, command: string[], project: string): Promise<KotlinRun> {
    const log = `${project}.log`;
    const output = openSync(log, "w");
    const started = performance.now();
    const child = Bun.spawn([this.kotlin, ...command], {
      cwd: project,
      env: { ...this.environment, KOTLIN_CLI_WRAPPER_PATH: this.kotlin },
      stdio: ["ignore", output, output],
      detached: true,
    });
    closeSync(output);
    this.processes.add(child.pid);
    const exitCode = await child.exited;
    const seconds = (performance.now() - started) / 1000;
    this.processes.refresh();
    const cpuSeconds = Number(child.resourceUsage()!.cpuTime.total) / 1_000_000;
    const run = { name, exitCode, seconds, cpuSeconds, log };
    const wasStopped = child.signalCode === "SIGKILL" && this.processes.hasStopped(child.pid);
    if (exitCode !== 0 && !wasStopped) this.unreportedFailures.add(run);
    return run;
  }

  stopLeftRunning(): Process[] {
    const leftRunning = this.processes.freeze();
    for (const { pid } of leftRunning) console.error(`Left running: ${pid} ${commandLineOf(pid)}`);
    this.processes.stop();
    return leftRunning;
  }

  reportFailure(run: KotlinRun): string | undefined {
    return this.unreportedFailures.delete(run) ? describeFailure(run) : undefined;
  }

  private reportAndRemove(): void {
    try {
      for (const run of this.unreportedFailures) console.error(describeFailure(run));
    } finally {
      this.unreportedFailures.clear();
      rmSync(this.directory, { recursive: true, force: true, maxRetries: 5 });
    }
  }
}

function describeFailure({ name, exitCode, log }: KotlinRun): string {
  return `${name} failed with exit code ${exitCode}\n${lastLines(log)}\nWhole log: ${keepLog(log)}`;
}

function keepLog(log: string): string {
  const kept = join(tmpdir(), `kotlin-failed-build-${randomUUID()}.log`);
  copyFileSync(log, kept);
  return kept;
}

function lastLines(log: string): string {
  return readFileSync(log, "utf8").trimEnd().split("\n").slice(-40).join("\n");
}
