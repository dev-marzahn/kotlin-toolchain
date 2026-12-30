import { chmodSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { readFile } from "node:fs/promises";
import { tmpdir } from "node:os";
import { dirname, join, resolve } from "node:path";

type ScriptRun = { exitCode: number; stdout: string; stderr: string };
type RunningScript = { interrupt: () => void; finished: Promise<ScriptRun> };

async function failOnExit({ finished }: RunningScript): Promise<never> {
  const { stderr, exitCode } = await finished;
  throw new Error(`The script exited with ${exitCode} before a build started\n${stderr}`);
}

const compileEverything = `
classes=build/artifacts/CompiledJvmArtifact/app/kotlin-output
dex=build/tasks/_android-app_codeAndroidDebug
mkdir -p $classes $dex
find . -name '*.kt' -not -path './build/*' | tar cf - -T - | tar xf - -C $classes
echo dex > $dex/app.dex.zip
`;

export const longLog = Array.from({ length: 100 }, (_, index) => `line ${index + 1}\n`).join("");
const failWithALongLog = `i=0; while [ $i -lt 100 ]; do i=$((i + 1)); echo "line $i"; done; exit 3`;

const onceTheFirstOfTwoCopiesHasFailed = (secondCopy: string) => `
[ -e warm ] || { touch warm; exit 0; }
case $PWD in */copy-1) echo $$ > ../first-copy; ${failWithALongLog};; esac
until [ -s ../first-copy ]; do sleep 0.01; done
while kill -0 $(cat ../first-copy) 2>/dev/null; do sleep 0.01; done
${secondCopy}
sleep 60
`;

export function keptLogs(output: string): string[] {
  return [...output.matchAll(/^Whole log: (.+)$/gm)].map(([, path]) => path);
}

export const fakeToolchains = {
  failsWithALongLogAfterAnEdit: `if [ -d build ]; then ${failWithALongLog}; fi\n${compileEverything}`,
  failsWithALongLogWhenMeasured: `if [ -e warm ]; then ${failWithALongLog}; fi\ntouch warm`,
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
  leavesAProcessInItsFirstBuild: `[ -e warm ] || sleep 60 &\ntouch warm`,
  neverEnds: "sleep 60",
  runsLowWhenMeasured: `[ -e warm ] && touch "$TMPDIR/../low-memory" && sleep 60\ntouch warm`,
  runsLowOnceACopyHasFailed: onceTheFirstOfTwoCopiesHasFailed(`touch "$TMPDIR/../low-memory"`),
  keepsRunningOnceACopyHasFailed: onceTheFirstOfTwoCopiesHasFailed(`echo $$ > "$TMPDIR/../started"`),
  keepsForking: `echo $$ > "$TMPDIR/../started"\nwhile :; do sleep 60 & /bin/sleep 0.005; done`,
};

export class Sandbox implements Disposable {
  private readonly directory = mkdtempSync(join(tmpdir(), "benchmark-test-"));
  private readonly started = join(this.directory, "started");
  readonly temporaryDirectory = join(this.directory, "tmp");
  readonly jobSummary = join(this.directory, "job-summary");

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

  install(toolchain: string): string {
    const kotlin = join(this.directory, "bin/kotlin");
    mkdirSync(dirname(kotlin), { recursive: true });
    writeFileSync(kotlin, `#!/bin/sh\n${toolchain}\n`);
    chmodSync(kotlin, 0o755);
    return kotlin;
  }

  start(script: string, toolchain: string, ...args: string[]): RunningScript {
    return this.startScript(script, this.install(toolchain), ...args);
  }

  startScript(script: string, ...args: string[]): RunningScript {
    const preload = this.options.preload.flatMap((file) => ["--preload", join(import.meta.dir, file)]);
    const child = Bun.spawn(["bun", ...preload, resolve(import.meta.dir, script), ...args], {
      env: { ...process.env, TMPDIR: this.temporaryDirectory, GITHUB_STEP_SUMMARY: this.jobSummary },
      stdout: "pipe",
      stderr: "pipe",
    });
    return { interrupt: () => child.kill("SIGINT"), finished: readToEnd(child) };
  }

  run(script: string, toolchain: string, ...args: string[]): Promise<ScriptRun> {
    return this.start(script, toolchain, ...args).finished;
  }
}

async function readToEnd(child: Bun.Subprocess<"ignore", "pipe", "pipe">): Promise<ScriptRun> {
  const [stdout, stderr, exitCode] = await Promise.all([
    Bun.readableStreamToText(child.stdout),
    Bun.readableStreamToText(child.stderr),
    child.exited,
  ]);
  return { exitCode, stdout, stderr };
}
