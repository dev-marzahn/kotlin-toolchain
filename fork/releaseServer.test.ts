import { afterEach, beforeEach, expect, test } from "bun:test";
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { serveRelease } from "./releaseServer";

let parent: string;
let server: Bun.Server<undefined>;

beforeEach(() => {
  parent = mkdtempSync(join(tmpdir(), "release-server-test-"));
  const folder = join(parent, "release");
  mkdirSync(folder);
  writeFileSync(join(folder, "archive.tgz"), "archive");
  writeFileSync(join(parent, "private.txt"), "private");
  server = serveRelease({ folder, tag: "v1.0.0", hostname: "127.0.0.1" });
});

afterEach(async () => {
  await server.stop(true);
  rmSync(parent, { recursive: true, force: true });
});

test("a file of the release is served under its tag", async () => {
  const response = await fetch(new URL("/v1.0.0/archive.tgz", server.url));
  expect(await response.text()).toBe("archive");
});

test.each(["/v1.0.0/..%2fprivate.txt","/v2.0.0/archive.tgz", "/v1.0.0/"])(
  "%s, which names no file of the release, is not found",
  async (path) => {
    const response = await fetch(new URL(path, server.url));
    expect(response.status).toBe(404);
  },
);
