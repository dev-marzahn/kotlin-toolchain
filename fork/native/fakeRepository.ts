import { chmodSync, cpSync, mkdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import type { Sandbox } from "../benchmark/fakeKotlin";
import { builtLauncher, executablesOf } from "./distribution";
import { repositoryRoot } from "./repository";

type TestClass = { module?: string; report?: string; script?: string };

const launcher = builtLauncher.slice(repositoryRoot.length + 1);

const kotlin = `#!/bin/sh
echo "$@" >> invocations
if [ "$1" = do ]; then
  mkdir -p ${executablesOf(launcher).map(dirname).join(" ")}
  cp launcher.sh ${launcher}
  for executable in ${executablesOf(launcher).join(" ")}; do cp launcher.sh $executable; done
  exit 0
fi
module=\${2#--include-module=}
class=\${3#--include-classes=org.example.}
sh "test-runs/$class.sh" || exit 1
mkdir -p build/reports/$module/jvm
cp "test-runs/$class.xml" build/reports/$module/jvm/TEST-junit-jupiter.xml
! grep -q "<failure message" "test-runs/$class.xml"
`;

export const testCases = {
  passes: `<testcase name="works()"><system-out><![CDATA[<failure>]]></system-out></testcase>`,
  fails: `<testcase name="handles &quot;quotes&quot;()"><failure message="broken"/></testcase>`,
  isSkipped: `<testcase name="needs a Mac()"><skipped/></testcase>`,
};

export class FakeRepository {
  private readonly root: string;

  constructor(
    private readonly sandbox: Sandbox,
    launcherScript = `echo "Hello from Kotlin/Native on a machine"`,
  ) {
    this.root = join(sandbox.temporaryDirectory, "repository");
    cpSync(join(repositoryRoot, "fork"), join(this.root, "fork"), { recursive: true });
    this.write("launcher.sh", `#!/bin/sh\n${launcherScript}\n`);
    this.write("kotlin", kotlin);
    for (const script of ["launcher.sh", "kotlin"]) chmodSync(join(this.root, script), 0o755);
    this.git("init", "--quiet");
  }

  addTestClass(name: string, { module = "amper-cli-test", report = testCases.passes, script = "" }: TestClass = {}): void {
    this.writeTestSource(module, name, `class ${name} {\n    @Test\n    fun works() {}\n}\n`);
    this.write(`test-runs/${name}.xml`, `<testsuite>${report}</testsuite>`);
    this.write(`test-runs/${name}.sh`, script);
  }

  addSupportFile(name: string, source: string): void {
    this.writeTestSource("amper-cli-test", name, source);
  }

  changeTestClass(name: string): void {
    this.writeTestSource("amper-cli-test", name, `class ${name} {\n    @Test\n    fun changed() {}\n}\n`);
  }

  deleteTestClass(name: string): void {
    rmSync(join(this.root, sourceFile("amper-cli-test", name)));
  }

  commit(): void {
    this.git("add", "--all");
    this.git("commit", "--quiet", "--message", "A commit");
  }

  startBuildAndCheck(...args: string[]) {
    return this.sandbox.startScript(join(this.root, "fork/native/build-and-check.ts"), "kotlin-native", ...args);
  }

  async buildAndCheck(...args: string[]) {
    const run = await this.startBuildAndCheck(...args).finished;
    const [, , ...summary] = run.stdout.slice(run.stdout.lastIndexOf("\n\n") + 2).trimEnd().split("\n");
    return { ...run, summary };
  }

  invocations(): string[] {
    return readFileSync(join(this.root, "invocations"), "utf8").trimEnd().split("\n");
  }

  private writeTestSource(module: string, name: string, source: string): void {
    this.write(sourceFile(module, name), `package org.example\n\n${source}`);
  }

  private write(file: string, content: string): void {
    const path = join(this.root, file);
    mkdirSync(dirname(path), { recursive: true });
    writeFileSync(path, content);
  }

  private git(...args: string[]): void {
    const settings = ["user.name=Test", "user.email=test@example.org", "core.hooksPath=/dev/null", "commit.gpgSign=false"];
    const command = ["git", ...settings.flatMap((setting) => ["-c", setting]), ...args];
    const { success, stderr } = Bun.spawnSync(command, { cwd: this.root });
    if (!success) throw new Error(`git ${args.join(" ")} failed\n${stderr}`);
  }
}

function sourceFile(module: string, name: string): string {
  return `sources/test-integration/${module}/test/org/example/${name}.kt`;
}
