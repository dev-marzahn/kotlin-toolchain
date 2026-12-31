import { $ } from "bun";
import { afterEach, beforeEach, expect, test } from "bun:test";
import { chmodSync, existsSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const archive = "kotlin-cli-100.0.0-linux-x64.tgz";

let directory: string;
let release: string;
let unpacked: string;

beforeEach(async () => {
  directory = mkdtempSync(join(tmpdir(), "last-version-test-"));
  release = join(directory, "release");
  unpacked = join(directory, "unpacked");
  mkdirSync(release);
  mkdirSync(join(directory, "bin"));
  writeFileSync(join(directory, "bin/gh"), `#!/bin/sh\ncp "${release}"/* "$4"\n`);
  chmodSync(join(directory, "bin/gh"), 0o755);
  writeFileSync(join(directory, "compiler"), "compiler");
  await $`tar -czf ${join(release, archive)} -C ${directory} compiler`;
  await $`shasum -a 256 ${archive} > SHA256SUMS`.cwd(release);
});

afterEach(() => rmSync(directory, { recursive: true, force: true }));

async function unpackLastVersion(): Promise<void> {
  const path = `${join(directory, "bin")}:${process.env.PATH}`;
  await $`sh ${join(import.meta.dir, "unpack-last-version.sh")} linux-x64 ${unpacked}`
    .env({ ...process.env, PATH: path })
    .quiet();
}

test("the archive of the last version is unpacked", async () => {
  await unpackLastVersion();
  expect(existsSync(join(unpacked, "compiler"))).toBe(true);
});

test("an archive with another checksum is not unpacked", async () => {
  writeFileSync(join(release, archive), "another archive");
  await unpackLastVersion();
  expect(existsSync(unpacked)).toBe(false);
});

test("an archive without a checksum is not unpacked", async () => {
  writeFileSync(join(release, "SHA256SUMS"), `${"0".repeat(64)}  kotlin\n`);
  await unpackLastVersion();
  expect(existsSync(unpacked)).toBe(false);
});

test("without a last version, the build goes on", async () => {
  rmSync(release, { recursive: true });
  await unpackLastVersion();
  expect(existsSync(unpacked)).toBe(false);
});
