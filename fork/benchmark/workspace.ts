import { randomUUID } from "node:crypto";
import { closeSync, copyFileSync, mkdtempSync, openSync, readFileSync, realpathSync, rmSync } from "node:fs";
import { constants, tmpdir } from "node:os";
import { join } from "node:path";
import { ProcessTree } from "./processTree";
import { copyTestProject } from "./testProject";

type KotlinCommand = "build" | "test";
export type KotlinRun = { buildName: string; exitCode: number; seconds: number; cpuSeconds: number; log: string };

export class Workspace {
  readonly directory = realpathSync(mkdtempSync(join(tmpdir(), "kotlin-benchmark-")));
  readonly processes = new ProcessTree();
  private readonly unreportedFailures = new Set<KotlinRun>();

  constructor(private readonly kotlin: string) {
    process.on("exit", () => {
      try {
        this.processes.stop();
      } finally {
        this.reportAndRemove();
      }
    });
    for (const signal of ["SIGINT", "SIGTERM", "SIGHUP"] as const) {
      process.on(signal, () => process.exit(128 + constants.signals[signal]));
    }
  }

  addProject(name: string, kotlinFiles?: number): string {
    const project = join(this.directory, name);
    copyTestProject(project, kotlinFiles);
    return project;
  }

  async run(buildName: string, command: KotlinCommand, project: string): Promise<KotlinRun> {
    const log = `${project}.log`;
    const output = openSync(log, "w");
    const started = performance.now();
    const child = Bun.spawn([this.kotlin, command], {
      cwd: project,
      env: { ...process.env, KOTLIN_CLI_WRAPPER_PATH: this.kotlin },
      stdio: ["ignore", output, output],
      detached: true,
    });
    closeSync(output);
    this.processes.add(child.pid);
    const exitCode = await child.exited;
    const seconds = (performance.now() - started) / 1000;
    this.processes.refresh();
    const cpuSeconds = Number(child.resourceUsage()!.cpuTime.total) / 1_000_000;
    const run = { buildName, exitCode, seconds, cpuSeconds, log };
    const wasStopped = child.signalCode === "SIGKILL" && this.processes.hasStopped(child.pid);
    if (exitCode !== 0 && !wasStopped) this.unreportedFailures.add(run);
    return run;
  }

  reportFailure(run: KotlinRun): string | undefined {
    return this.unreportedFailures.delete(run) ? describeFailure(run) : undefined;
  }

  private reportAndRemove(): void {
    try {
      for (const run of this.unreportedFailures) console.error(describeFailure(run));
    } finally {
      rmSync(this.directory, { recursive: true, force: true, maxRetries: 5 });
    }
  }
}

function describeFailure({ buildName, exitCode, log }: KotlinRun): string {
  return `${buildName} build failed with exit code ${exitCode}\n${lastLines(log)}\nWhole log: ${keepLog(log)}`;
}

function keepLog(log: string): string {
  const kept = join(tmpdir(), `kotlin-failed-build-${randomUUID()}.log`);
  copyFileSync(log, kept);
  return kept;
}

function lastLines(log: string): string {
  return readFileSync(log, "utf8").trimEnd().split("\n").slice(-40).join("\n");
}
