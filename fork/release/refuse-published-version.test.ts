import { $ } from "bun";
import { afterEach, beforeEach, expect, test } from "bun:test";
import { chmodSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

let bin: string;

beforeEach(() => {
  bin = mkdtempSync(join(tmpdir(), "published-version-test-"));
});

afterEach(() => rmSync(bin, { recursive: true, force: true }));

async function check(github: { tags: string; releases: string }): Promise<number> {
  const answer = `case "$*" in *matching-refs*) ${github.tags} ;; *) ${github.releases} ;; esac`;
  writeFileSync(join(bin, "gh"), `#!/bin/sh\n${answer}\n`);
  chmodSync(join(bin, "gh"), 0o755);
  const { exitCode } = await $`sh ${join(import.meta.dir, "refuse-published-version.sh")} 100.1.0`
    .env({ ...process.env, GH_REPO: "owner/repo", PATH: `${bin}:${process.env.PATH}` })
    .nothrow()
    .quiet();
  return exitCode;
}

test("a version whose tag only starts like another one is new", async () => {
  expect(await check({ tags: "echo v100.1.01", releases: "echo v100.0.0" })).toBe(0);
});

test("a version with a tag is refused", async () => {
  expect(await check({ tags: "echo v100.1.0", releases: "true" })).toBe(1);
});

test("a version with a release is refused", async () => {
  expect(await check({ tags: "true", releases: "echo v100.1.0" })).toBe(1);
});

test("a version is refused when GitHub doesn't answer", async () => {
  expect(await check({ tags: "exit 4", releases: "true" })).not.toBe(0);
  expect(await check({ tags: "true", releases: "exit 4" })).not.toBe(0);
});
