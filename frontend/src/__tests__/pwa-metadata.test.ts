import { existsSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import manifest from "../app/manifest";

const frontendRoot = process.cwd();

describe("PWA metadata", () => {
  it("describes an installable standalone Kakeibo app", () => {
    const appManifest = manifest();

    expect(appManifest).toMatchObject({
      name: "Kakeibo",
      short_name: "Kakeibo",
      start_url: "/",
      scope: "/",
      display: "standalone",
      background_color: "#f5f6f2",
      theme_color: "#17755f",
    });

    expect(appManifest.icons).toEqual([
      expect.objectContaining({
        src: "/icons/kakeibo-192.png",
        sizes: "192x192",
        type: "image/png",
        purpose: "any",
      }),
      expect.objectContaining({
        src: "/icons/kakeibo-512.png",
        sizes: "512x512",
        type: "image/png",
        purpose: "any",
      }),
    ]);

    for (const icon of appManifest.icons ?? []) {
      expect(existsSync(path.join(frontendRoot, "public", icon.src.slice(1)))).toBe(true);
    }
  });

  it("keeps iOS metadata and safe-area handling at the app boundaries", () => {
    const layoutSource = readFileSync(path.join(frontendRoot, "src/app/layout.tsx"), "utf8");
    const stylesSource = readFileSync(path.join(frontendRoot, "src/app/globals.css"), "utf8");

    expect(layoutSource).toContain("appleWebApp");
    expect(layoutSource).toContain('viewportFit: "cover"');
    expect(layoutSource).toContain('manifest: "/manifest.webmanifest"');
    expect(stylesSource).toContain("safe-area-inset-top");
  });
});
