import { existsSync, readFileSync } from "node:fs";
import { join, resolve } from "node:path";
import { exitWith } from "../commandLine";

type Pin = "kotlin_cli_version" | "kotlin_cli_release_tag" | "kotlin_cli_sha256";

export class PinnedScript {
  constructor(readonly text: string) {}

  get version(): string {
    return this.read("kotlin_cli_version");
  }

  get releaseTag(): string {
    return this.read("kotlin_cli_release_tag");
  }

  get archivePath(): string {
    return `/${this.releaseTag}/${this.archiveName}`;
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

export function readScriptWithArchive(folder: string): PinnedScript {
  const script = new PinnedScript(readFileSync(existingFile(folder, "kotlin.bat"), "utf8"));
  existingFile(folder, script.archiveName);
  return script;
}

function lineOf(pin: Pin): RegExp {
  return new RegExp(`^(set ${pin}=)([^\\r\\n]*)`, "m");
}

function existingFile(folder: string, name: string): string {
  const file = resolve(join(folder, name));
  return existsSync(file) ? file : exitWith(`There is no ${file}`);
}
