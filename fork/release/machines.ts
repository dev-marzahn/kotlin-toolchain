import { mkdirSync } from "node:fs";
import { join } from "node:path";

export type Build = { command: string[]; environment: NodeJS.ProcessEnv };

type BuildMachine = {
  nameOfThisHost: string;
  buildWith: (downloadRoot: string) => Build;
  expectedTexts: string[];
};

const expectedTexts = ["Hello from Kotlin/JVM", "Hello from Kotlin/Native"];

const buildInContainer = `
if ! command -v curl >/dev/null; then
  apt-get -qq update
  DEBIAN_FRONTEND=noninteractive apt-get -qq install --no-install-recommends curl ca-certificates >/dev/null
fi
echo "This Linux has $(getconf GNU_LIBC_VERSION)"
cp -R /project /root/project
cd /root/project
./kotlin run -m jvm-app
./kotlin run -m linux-app
`;

export function containerOf(image: string, project: string): BuildMachine {
  return {
    nameOfThisHost: "host.docker.internal",
    buildWith: (downloadRoot) => ({
      command: [
        "docker",
        "run",
        "--rm",
        "--platform=linux/amd64",
        "--add-host=host.docker.internal:host-gateway",
        `--volume=${project}:/project:ro`,
        `--env=KOTLIN_CLI_DOWNLOAD_ROOT=${downloadRoot}`,
        "--env=KOTLIN_CLI_RUNTIME=native",
        image,
        "sh",
        "-euc",
        buildInContainer,
      ],
      environment: process.env,
    }),
    expectedTexts,
  };
}

export function macWithoutSettings(workspace: string): BuildMachine {
  const home = join(workspace, "home");
  mkdirSync(home);
  return {
    nameOfThisHost: "127.0.0.1",
    buildWith: (downloadRoot) => ({
      command: ["sh", "-euc", "./kotlin run -m jvm-app; ./kotlin run -m macos-app"],
      environment: {
        HOME: home,
        PATH: "/usr/bin:/bin",
        KOTLIN_CLI_DOWNLOAD_ROOT: downloadRoot,
        KOTLIN_CLI_RUNTIME: "native",
      },
    }),
    expectedTexts,
  };
}
