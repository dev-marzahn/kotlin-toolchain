import { basename, join } from "node:path";

type ServedRelease = { folder: string; tag: string; hostname: string };

export function serveRelease({ folder, tag, hostname }: ServedRelease): Bun.Server<undefined> {
  const release = `/${tag}/`;
  return Bun.serve({
    hostname,
    port: 0,
    fetch: async ({ url }) => {
      const path = decodeURIComponent(new URL(url).pathname);
      const name = path.slice(release.length);
      const file = Bun.file(join(folder, name));
      const isInRelease = path.startsWith(release) && name === basename(name) && (await file.exists());
      return isInRelease ? new Response(file) : new Response(null, { status: 404 });
    },
  });
}
