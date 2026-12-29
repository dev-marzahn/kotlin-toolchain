import { chmodSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { readFile } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";

type RunningScript = Bun.Subprocess<"ignore", "pipe", "pipe">;
type ScriptRun = { exitCode: number; stdout: string; stderr: string };

async function failOnExit(script: RunningScript): Promise<never> {
  const [stderr, exitCode] = await Promise.all([Bun.readableStreamToText(script.stderr), script.exited]);
  throw new Error(`The script exited with ${exitCode} before a build started\n${stderr}`);
}

const compileEverything = `
classes=build/artifacts/CompiledJvmArtifact/app/kotlin-output
dex=build/tasks/_android-app_codeAndroidDebug
mkdir -p $classes $dex
find . -name '*.kt' -not -path './build/*' | tar cf - -T - | tar xf - -C $classes
echo dex > $dex/app.dex.zip
`;

export const fakeToolchains = {
  correct: `rm -rf build\n${compileEverything}`,
  neverRecompiles: `[ -d build ] && exit 0\n${compileEverything}`,
  neverDeletes: compileEverything,
  losesDexAfterAnEdit: `[ -d build ] && rm -rf build/tasks && exit 0\n${compileEverything}`,
  losesEverythingAfterAnEdit: `[ -d build ] && rm -rf build && exit 0\n${compileEverything}`,
  compilesNothingAgain: `[ -e compiled ] && [ ! -d build ] && exit 0\ntouch compiled\n${compileEverything}`,
  failsAfterAnEdit: `[ -d build ] && echo "Compilation broke" && exit 3\n${compileEverything}`,
  alwaysFails: `echo "Compilation broke"; exit 3`,
  compilesNothing: "mkdir -p build/artifacts",
  leavesAProcess: `rm -rf build\n${compileEverything}\nsleep 60 &`,
  neverEnds: "sleep 60",
  runsLowWhenMeasured: `[ -e warm ] && touch "$TMPDIR/../low-memory" && sleep 60\ntouch warm`,
  keepsForking: `echo $$ > "$TMPDIR/../started"\nwhile :; do sleep 60 & /bin/sleep 0.005; done`,
};

export class Sandbox implements Disposable {
  private readonly directory = mkdtempSync(join(tmpdir(), "benchmark-test-"));
  private readonly started = join(this.directory, "started");
  readonly temporaryDirectory = join(this.directory, "tmp");

  constructor(private readonly options: { preload: string[] } = { preload: [] }) {
    mkdirSync(this.temporaryDirectory);
    Bun.spawnSync(["mkfifo", this.started]);
  }

  [Symbol.dispose](): void {
    rmSync(this.directory, { recursive: true, force: true });
  }

  async startedBuild(script: RunningScript): Promise<number> {
    return Number(await Promise.race([readFile(this.started, "utf8"), failOnExit(script)]));
  }

  start(script: string, toolchain: string, ...args: string[]): RunningScript {
    const kotlin = join(this.directory, "kotlin");
    writeFileSync(kotlin, `#!/bin/sh\n${toolchain}\n`);
    chmodSync(kotlin, 0o755);
    const preload = this.options.preload.flatMap((file) => ["--preload", join(import.meta.dir, file)]);
    return Bun.spawn(["bun", ...preload, join(import.meta.dir, script), kotlin, ...args], {
      env: { ...process.env, TMPDIR: this.temporaryDirectory },
      stdout: "pipe",
      stderr: "pipe",
    });
  }

  async run(script: string, toolchain: string, ...args: string[]): Promise<ScriptRun> {
    const child = this.start(script, toolchain, ...args);
    const [stdout, stderr, exitCode] = await Promise.all([
      Bun.readableStreamToText(child.stdout),
      Bun.readableStreamToText(child.stderr),
      child.exited,
    ]);
    return { exitCode, stdout, stderr };
  }
}
