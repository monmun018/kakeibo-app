import { existsSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import manifest from "../app/manifest";

const frontendRoot = process.cwd();
const pngSignature = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]);
const pngWidthOffset = 16; // PNG IHDR width starts after the 8-byte signature and 8-byte chunk prefix.
const pngHeightOffset = 20; // PNG IHDR height follows the 4-byte width field.
const pngColorTypeOffset = 25; // PNG IHDR color type identifies whether the asset has alpha.
const opaqueTruecolor = 2; // PNG color type 2 is RGB without an alpha channel.

function readPngHeader(filePath: string) {
  const png = readFileSync(filePath);
  expect(png.subarray(0, pngSignature.length).equals(pngSignature)).toBe(true);

  return {
    width: png.readUInt32BE(pngWidthOffset),
    height: png.readUInt32BE(pngHeightOffset),
    colorType: png[pngColorTypeOffset],
  };
}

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

  it("uses an opaque Apple icon with the intended dimensions", () => {
    expect(readPngHeader(path.join(frontendRoot, "src/app/apple-icon.png"))).toEqual({
      width: 180,
      height: 180,
      colorType: opaqueTruecolor,
    });
  });

  it("keeps iOS metadata and safe-area handling at the app boundaries", () => {
    const layoutSource = readFileSync(path.join(frontendRoot, "src/app/layout.tsx"), "utf8");
    const stylesSource = readFileSync(path.join(frontendRoot, "src/app/globals.css"), "utf8");
    const loginSource = readFileSync(path.join(frontendRoot, "src/app/(public)/login-page.tsx"), "utf8");
    const navigationSource = readFileSync(
      path.join(frontendRoot, "src/components/mobile-bottom-navigation.tsx"),
      "utf8",
    );

    expect(layoutSource).toContain("appleWebApp");
    expect(layoutSource).toContain('viewportFit: "cover"');
    expect(layoutSource).toContain('manifest: "/manifest.webmanifest"');
    expect(loginSource).toContain("public-page-shell");
    expect(stylesSource).toContain("safe-area-inset-top");
    expect(stylesSource).toContain("safe-area-inset-left");
    expect(stylesSource).toContain("safe-area-inset-right");
    expect(navigationSource).toContain("app-shell-mobile-navigation");
  });
});
