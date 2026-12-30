import { $ } from "bun";
import { afterEach, beforeEach, expect, test } from "bun:test";
import { mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const settings = ["core.hooksPath=/dev/null", "commit.gpgSign=false", "user.name=Test", "user.email=test@example.com"];
const git = ["git", ...settings.flatMap((setting) => ["-c", setting])];
const owner = "Leon Marzahn <leon@example.com>";
const jetBrains = "Someone <someone@jetbrains.com>";

let repository: string;
let base: string;

beforeEach(async () => {
  repository = mkdtempSync(join(tmpdir(), "notes-test-"));
  await $`${git} init --quiet`.cwd(repository);
  await switchNextVersion("0.16.0", jetBrains);
  base = (await $`${git} rev-parse HEAD`.cwd(repository).text()).trim();
  await switchNextVersion("0.17.0", jetBrains);
  await $`${git} update-ref refs/remotes/origin/main HEAD`.cwd(repository);
  await $`${git} reset --quiet --hard ${base}`.cwd(repository);
});

afterEach(() => rmSync(repository, { recursive: true, force: true }));

async function commit(subject: string, author: string): Promise<void> {
  await $`${git} commit --quiet --allow-empty --author=${author} --message=${subject}`.cwd(repository);
}

async function switchNextVersion(version: string, author: string): Promise<void> {
  writeFileSync(join(repository, "next-amper-version.txt"), version);
  await $`${git} add --all`.cwd(repository);
  await commit(`Switch next version to ${version}`, author);
}

async function checkAuthors() {
  const script = join(import.meta.dir, "check-authors.ts");
  const { exitCode, stderr } = await $`${process.execPath} ${script}`.cwd(repository).nothrow().quiet();
  return { exitCode, stderr: stderr.toString() };
}

test("the base is JetBrains' commit, with the version they were working on", async () => {
  await switchNextVersion("100.0.0", owner);
  const description = await $`sh ${join(import.meta.dir, "describe-base.sh")}`.cwd(repository).text();
  expect(description).toBe(
    `Based on JetBrains' commit ${base}, made while Kotlin Toolchain 0.16.0 was in development.\n`,
  );
});

test("changes that the notes list or leave out on purpose pass", async () => {
  await commit("Build faster", owner);
  await commit("Prepare the release", jetBrains);
  await commit("chore(deps): update a library", "A bot <bot@example.com>");
  expect(await checkAuthors()).toEqual({ exitCode: 0, stderr: "" });
});

test("a change that the notes leave out because of its author is named", async () => {
  await commit("Build even faster", "A contributor <contributor@example.com>");
  const { exitCode, stderr } = await checkAuthors();
  expect(stderr).toContain("Build even faster (A contributor <contributor@example.com>)");
  expect(exitCode).toBe(1);
});
