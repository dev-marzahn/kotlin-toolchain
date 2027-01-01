import { $ } from "bun";

export async function readChangedFiles(): Promise<string[]> {
  const base = process.env.BASE_SHA || (await $`git merge-base HEAD origin/no-gradle`.text()).trim();
  const [tracked, untracked] = await Promise.all([
    $`git diff --name-only --no-renames -z ${base} --`.text(),
    $`git ls-files --others --exclude-standard -z`.text(),
  ]);
  return (tracked + untracked).split("\0").filter((file) => file !== "");
}
