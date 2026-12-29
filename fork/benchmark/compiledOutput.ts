import { readFileSync } from "node:fs";
import { join } from "node:path";

type CompiledOutput = Map<string, string>;

const outputs = [
  "build/artifacts/CompiledJvmArtifact/*/{kotlin-output,kotlin-abi}/**/*",
  "build/tasks/_android-app_codeAndroidDebug/*",
];

const filesOf = (output: string, project: string) => [...new Bun.Glob(output).scanSync({ cwd: project, dot: true })];

export function emptyOutputs(project: string): string[] {
  return outputs.filter((output) => filesOf(output, project).length === 0);
}

export function readCompiledOutput(project: string): CompiledOutput {
  const files = outputs.flatMap((output) => filesOf(output, project));
  return new Map(files.map((file) => [file, Bun.hash(readFileSync(join(project, file))).toString()]));
}

export function differences(incremental: CompiledOutput, clean: CompiledOutput): string[] {
  return [...new Set([...clean.keys(), ...incremental.keys()])]
    .filter((file) => incremental.get(file) !== clean.get(file))
    .map((file) => {
      if (!incremental.has(file)) return `missing: ${file}`;
      return clean.has(file) ? `different: ${file}` : `left over: ${file}`;
    });
}
