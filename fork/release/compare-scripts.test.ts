import { $ } from "bun";
import { afterEach, beforeEach, expect, test } from "bun:test";
import { mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const macPin = "KOTLIN_TOOLCHAIN_MACOS_AARCH64_SHA256";
const linuxPin = "KOTLIN_TOOLCHAIN_LINUX_X64_SHA256";
const templates = {
  kotlin: readTemplate("wrapper.template.sh"),
  "kotlin.bat": readTemplate("wrapper.template.bat"),
};
type Script = keyof typeof templates;

let directory: string;
let checked: string;
let final: string;

beforeEach(() => {
  directory = mkdtempSync(join(tmpdir(), "compare-scripts-test-"));
  checked = generateScripts("checked", { [macPin]: "a".repeat(64) });
  final = generateScripts("final", { [macPin]: "b".repeat(64) });
});

afterEach(() => rmSync(directory, { recursive: true, force: true }));

function readTemplate(name: string): string {
  return readFileSync(join(import.meta.dir, "../../sources/amper-wrapper/resources/wrappers", name), "utf8");
}

function generateScripts(folderName: string, values: Record<string, string>): string {
  const folder = join(directory, folderName);
  mkdirSync(folder, { recursive: true });
  for (const [name, template] of Object.entries(templates)) {
    writeFileSync(join(folder, name), template.replace(/\{\{(.+?)\}\}/g, (_, macro) => values[macro] ?? "0".repeat(64)));
  }
  return folder;
}

function edit(script: Script, change: (text: string) => string): void {
  const file = join(final, script);
  writeFileSync(file, change(readFileSync(file, "utf8")));
}

async function compare(): Promise<{ exitCode: number; stderr: string }> {
  const { exitCode, stderr } = await $`${process.execPath} ${join(import.meta.dir, "compare-scripts.ts")} ${checked} ${final}`
    .nothrow()
    .quiet();
  return { exitCode, stderr: stderr.toString() };
}

test("scripts that differ only in the checksum of the archive for the Mac pass", async () => {
  expect((await compare()).exitCode).toBe(0);
});

test("scripts that also differ in the checksum of another archive are refused", async () => {
  generateScripts("final", { [macPin]: "b".repeat(64), [linuxPin]: "c".repeat(64) });
  const { exitCode, stderr } = await compare();
  expect(exitCode).toBe(1);
  expect(stderr).toContain("kotlin_cli_linux_x64_sha256=");
});

test.each<Script>(["kotlin", "kotlin.bat"])("another line at the end of %s is refused", async (script) => {
  edit(script, (text) => `${text}exit 0\n`);
  const { exitCode, stderr } = await compare();
  expect(exitCode).toBe(1);
  expect(stderr).toContain(join(final, script));
});

test.each<Script>(["kotlin", "kotlin.bat"])("%s without a checksum for the Mac is refused", async (script) => {
  edit(script, (text) => text.replace("b".repeat(64), ""));
  const { exitCode, stderr } = await compare();
  expect(exitCode).toBe(1);
  expect(stderr).toContain(`${join(final, script)} has 0 checksums`);
});
