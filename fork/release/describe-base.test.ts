import { $ } from "bun";
import { afterEach, beforeEach, expect, test } from "bun:test";
import { mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const settings = ["core.hooksPath=/dev/null", "commit.gpgSign=false", "user.name=Test", "user.email=test@example.com"];
const git = ["git", ...settings.flatMap((setting) => ["-c", setting])];

let repository: string;

beforeEach(async () => {
  repository = mkdtempSync(join(tmpdir(), "describe-base-test-"));
  await $`${git} init --quiet`.cwd(repository);
});

afterEach(() => rmSync(repository, { recursive: true, force: true }));

async function commitNextVersion(version: string): Promise<string> {
  writeFileSync(join(repository, "next-amper-version.txt"), version);
  await $`${git} add --all`.cwd(repository);
  await $`${git} commit --quiet --message=${version}`.cwd(repository);
  return (await $`${git} rev-parse HEAD`.cwd(repository).text()).trim();
}

test("the base is JetBrains' commit, with the version they were working on", async () => {
  const base = await commitNextVersion("0.16.0");
  await commitNextVersion("0.17.0");
  await $`${git} update-ref refs/remotes/origin/main HEAD`.cwd(repository);
  await $`${git} reset --quiet --hard ${base}`.cwd(repository);
  await commitNextVersion("100.0.0");

  const description = await $`sh ${join(import.meta.dir, "describe-base.sh")}`.cwd(repository).text();

  expect(description).toBe(
    `Based on JetBrains' commit ${base}, made while Kotlin Toolchain 0.16.0 was in development.\n`,
  );
});
