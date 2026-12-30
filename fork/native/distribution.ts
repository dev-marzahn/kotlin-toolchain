import { dirname, join } from "node:path";
import type { Report } from "./report";
import { repositoryRoot, runKotlinInRepository } from "./repository";
import type { TimeLimit } from "./timeLimit";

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

export async function buildDistribution(timeLimit: TimeLimit, report: Report): Promise<void> {
  const exitCode = await runKotlinInRepository(["do", "buildNativeDistribution"], timeLimit, report);
  if (exitCode !== 0) throw new Error(`The build failed with exit code ${exitCode}`);
  const missing = missingExecutables(builtLauncher);
  if (missing.length > 0) throw new Error(`The build left no ${missing.join(" and no ")}`);
}
