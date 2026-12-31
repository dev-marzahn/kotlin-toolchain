import { expect, test } from "bun:test";
import { Sandbox } from "./fakeKotlin";
import { copyTestProject, kotlinFilesIn } from "./testProject";

test("a copy has exactly the number of Kotlin files asked for", () => {
  using sandbox = new Sandbox();
  copyTestProject(sandbox.temporaryDirectory, { kotlinFiles: 101 });
  expect(kotlinFilesIn(sandbox.temporaryDirectory)).toHaveLength(101);
});
