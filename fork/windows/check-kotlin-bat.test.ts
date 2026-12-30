import { afterAll, beforeAll, expect, test } from "bun:test";
import { chmodSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { faults } from "./fakeCmd";

const version = "100.0.0+5.abc1234";
const correctScript = [
  "@echo off",
  `set kotlin_cli_version=${version}`,
  `set kotlin_cli_sha256=${"a".repeat(64)}`,
  "set kotlin_cli_release_tag=canary",
].join("\r\n");

let directory: string;
let cmd: string;

beforeAll(() => {
  directory = mkdtempSync(join(tmpdir(), "kotlin-bat-test-"));
  cmd = join(directory, "cmd.exe");
  writeFileSync(cmd, `#!/bin/sh\nexec "${process.execPath}" "${join(import.meta.dir, "fakeCmd.ts")}" "$@"\n`);
  chmodSync(cmd, 0o755);
});

afterAll(() => rmSync(directory, { recursive: true, force: true }));

async function checkRelease(files: Record<string, string>) {
  const release = mkdtempSync(join(directory, "release-"));
  for (const [name, text] of Object.entries(files)) writeFileSync(join(release, name), text);
  const child = Bun.spawn([process.execPath, join(import.meta.dir, "check-kotlin-bat.ts"), release], {
    env: { ...process.env, ComSpec: cmd, SystemRoot: "C:\\Windows" },
    stdio: ["ignore", "pipe", "pipe"],
  });
  const [stdout, stderr, exitCode] = await Promise.all([child.stdout.text(), child.stderr.text(), child.exited]);
  const failed = [...stdout.matchAll(/^failed: (.*), in "plain"$/gm)].map(([, name]) => name);
  return { exitCode, stdout, stderr, failed };
}

function checkScript(script: string) {
  return checkRelease({ "kotlin.bat": script, [`kotlin-cli-${version}-jvm.tgz`]: "archive" });
}

test("a kotlin.bat that works passes in both folders", async () => {
  const { exitCode, stdout } = await checkScript(correctScript);
  expect(stdout).not.toContain("failed: ");
  expect(stdout).toContain(`passed: a project's kotlin.bat builds and runs it, in "R & D"`);
  expect(exitCode).toBe(0);
});

test.each([
  [
    faults.ignoresTheProjectsPin,
    [
      "a global kotlin.bat builds a project with the version it pins",
      "a global kotlin.bat creates a project that pins the version that ran",
      "a global kotlin.bat names the scripts and projects it skips",
      "a global kotlin.bat names a project's script without a version",
      "a global kotlin.bat names a project's script without a checksum",
    ],
  ],
  [
    faults.misreadsTheProjectsReleaseTag,
    ["a global kotlin.bat builds a project with the version it pins"],
  ],
  [
    faults.buildsNothing,
    [
      "a project's kotlin.bat builds and runs it",
      "a global kotlin.bat builds a project with the version it pins",
    ],
  ],
  [
    faults.takesEveryFailureForAMissingVersion,
    [
      "an unreachable server is named, with curl.exe",
      "an unreachable server is named, without curl.exe",
    ],
  ],
])("a kotlin.bat with the fault '%s' fails the checks of it", async (fault, expectedFailures) => {
  const { exitCode, failed } = await checkScript(`${correctScript}\r\n${fault}`);
  expect(failed).toEqual(expectedFailures);
  expect(exitCode).toBe(1);
});

test("a folder without the archive that kotlin.bat asks for is refused", async () => {
  const { exitCode, stderr } = await checkRelease({ "kotlin.bat": correctScript });
  expect(stderr).toContain(`kotlin-cli-${version}-jvm.tgz`);
  expect(exitCode).toBe(2);
});
