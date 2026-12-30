import { $ } from "bun";
import cliff from "../../cliff.toml";

type Commit = { "author.name": string; "author.email": string; message: string };
type Rule = { message: string } | { field: "author.name" | "author.email"; pattern: string };

const rules: Rule[] = cliff.git.commit_parsers;
const ruleForUnknownAuthors = rules.at(-1);

const log = await $`git log --no-merges --format=%an%x00%ae%x00%s origin/main..HEAD`.text();
const unlisted = log
  .split("\n")
  .filter((line) => line !== "")
  .map(parseCommit)
  .filter((commit) => rules.find((rule) => matches(rule, commit)) === ruleForUnknownAuthors);

if (unlisted.length > 0) {
  console.error("The notes would leave out these changes, because cliff.toml has no rule for their authors:");
  for (const commit of unlisted) {
    console.error(`- ${commit.message} (${commit["author.name"]} <${commit["author.email"]}>)`);
  }
  process.exit(1);
}

function parseCommit(line: string): Commit {
  const [name, email, message] = line.split("\0");
  return { "author.name": name, "author.email": email, message };
}

function matches(rule: Rule, commit: Commit): boolean {
  return "field" in rule
    ? new RegExp(rule.pattern).test(commit[rule.field])
    : new RegExp(rule.message).test(commit.message);
}
