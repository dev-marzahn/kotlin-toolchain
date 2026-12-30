import { dirname, join } from "node:path";
import { atExit } from "../benchmark/atExit";
import { peakGigabytes } from "../benchmark/peakMemory";
import { ProcessTree } from "../benchmark/processTree";
import type { Report } from "./report";

const repositoryRoot = join(import.meta.dir, "../..");

export const builtLauncher = join(
  repositoryRoot,
  "build/tasks/_amper-cli_buildNative@amper-distribution/dist/bin/launcher.sh",
);

export function executablesOf(launcher: string): string[] {
  const bin = dirname(launcher);
  const compilers = join(bin, "../compilers");
  return [
    join(bin, "kotlin-cli"),
    join(compilers, "kotlin-compiler/kotlin-compiler"),
    join(compilers, "konan-compiler/konan-compiler"),
  ];
}

export function missingExecutables(launcher: string): string[] {
  return executablesOf(launcher).filter((executable) => !Bun.which(executable));
}

export async function buildDistribution(report: Report): Promise<void> {
  const processes = new ProcessTree();
  atExit(() => processes.stop());
  const build = Bun.spawn(["./kotlin", "do", "buildNativeDistribution"], {
    cwd: repositoryRoot,
    stdio: ["ignore", "inherit", "inherit"],
    detached: true,
  });
  processes.add(build.pid);
  const peak = await peakGigabytes(processes, build.exited, { everyMilliseconds: 1000 });
  report(`peak memory ${peak.toFixed(1)} GB`);
  processes.stop();
  const exitCode = await build.exited;
  if (exitCode !== 0) throw new Error(`The build failed with exit code ${exitCode}`);
  const missing = missingExecutables(builtLauncher);
  if (missing.length > 0) throw new Error(`The build left no ${missing.join(" and no ")}`);
}
