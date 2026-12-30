import { existsSync, readFileSync } from "node:fs";
import { join, resolve } from "node:path";
import { exitWith } from "../commandLine";

type Pin = "kotlin_cli_version" | "kotlin_cli_release_tag" | "kotlin_cli_sha256";

export class PinnedScript {
  constructor(readonly text: string) {}

  get version(): string {
    return this.read("kotlin_cli_version");
  }

  get archivePath(): string {
    return `/${this.read("kotlin_cli_release_tag")}/${this.archiveName}`;
  }

  get archiveName(): string {
    return `kotlin-cli-${this.version}-jvm.tgz`;
  }

  pinning(version: string): PinnedScript {
    return this.with("kotlin_cli_version", version)
      .with("kotlin_cli_release_tag", `v${version}`)
      .with("kotlin_cli_sha256", "0".repeat(64));
  }

  private read(pin: Pin): string {
    return lineOf(pin).exec(this.text)?.[2] || exitWith(`The kotlin.bat of the release has no ${pin}`);
  }

  private with(pin: Pin, value: string): PinnedScript {
    return new PinnedScript(this.text.replace(lineOf(pin), (_, name: string) => name + value));
  }
}

export type Release = { script: PinnedScript; archive: string };

export function findRelease(folder: string): Release {
  const script = new PinnedScript(readFileSync(existingFile(folder, "kotlin.bat"), "utf8"));
  return { script, archive: existingFile(folder, script.archiveName) };
}

export function serve({ script, archive }: Release): Bun.Server<undefined> {
  return Bun.serve({
    hostname: "127.0.0.1",
    port: 0,
    fetch: ({ url }) =>
      new URL(url).pathname === script.archivePath
        ? new Response(Bun.file(archive))
        : new Response(null, { status: 404 }),
  });
}

function lineOf(pin: Pin): RegExp {
  return new RegExp(`^(set ${pin}=)([^\\r\\n]*)`, "m");
}

function existingFile(folder: string, name: string): string {
  const file = resolve(join(folder, name));
  return existsSync(file) ? file : exitWith(`There is no ${file}`);
}
