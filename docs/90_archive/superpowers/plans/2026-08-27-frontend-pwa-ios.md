# PEA-20: iOS standalone PWA Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the Kakeibo Next.js frontend installable from iOS Safari and launch as a standalone Home Screen web app without adding offline behavior.

**Architecture:** Use Next.js App Router metadata file conventions for the manifest and Apple icon, and typed root metadata/viewport exports for iOS standalone behavior. Extend the existing shell safe-area handling only at the mobile viewport boundary; do not add a service worker, client cache, new dependency, or changes to auth/API behavior.

**Tech Stack:** Next.js 16.3.3, TypeScript, App Router metadata, PNG brand assets, Tailwind CSS, Vitest, Testing Library, Node 24 project toolchain.

**Spec:** docs/90_archive/superpowers/specs/2026-08-27-frontend-pwa-ios-design.md

## Global Constraints

- Scope is installable standalone experience only; do not implement service worker, offline mode, API/data caching, background sync, push notification, or offline transaction queue.
- Preserve desktop and normal browser responsive behavior, route structure, auth flow, session cookie, API/BFF contracts, and navigation IA.
- Use Next.js metadata file conventions: src/app/manifest.ts and src/app/apple-icon.png; do not add a PWA package or manual duplicate head tags.
- Manifest values are name/short_name: "Kakeibo", start_url: "/", scope: "/", display: "standalone", background_color: "#f5f6f2", theme_color: "#17755f".
- Manifest icons are PNG files at 192x192 and 512x512 with purpose: "any"; Apple touch icon is 180x180.
- Keep zoom available: do not set userScalable: false or a maximumScale.
- Safe-area values must be additive and use zero fallback so desktop/browser layouts remain unchanged.
- Run frontend commands from frontend/; use npm test, npm run lint, and npm run build for verification.
- Follow the repository commit policy with focused Conventional Commits and run git diff --check before publication.

---

## File Map

- Create frontend/src/app/manifest.ts: typed Web App Manifest route consumed by browsers and iOS Home Screen.
- Create frontend/src/app/apple-icon.png: 180x180 Apple Home Screen icon derived from the existing Kakeibo brand asset.
- Create frontend/public/icons/kakeibo-192.png: 192x192 manifest icon.
- Create frontend/public/icons/kakeibo-512.png: 512x512 manifest icon.
- Modify frontend/src/app/layout.tsx: type root metadata and add manifest/Apple web-app metadata plus viewport settings.
- Modify frontend/src/app/globals.css: apply top safe-area padding at the mobile app-shell viewport boundary.
- Modify frontend/src/__tests__/pwa-metadata.test.ts: verify manifest values, icon files, metadata source contract, and safe-area source contract.

## Task 1: Write the failing PWA contract test

**Files:**
- Create: frontend/src/__tests__/pwa-metadata.test.ts

**Interfaces:**
- Consumes: manifest() from src/app/manifest.ts once the production route exists.
- Produces: executable assertions for the manifest contract and source-level root metadata/safe-area requirements.

- [ ] **Step 1: Add the manifest contract test before production implementation**

Create a test that imports the manifest route and asserts the exact installability contract. Check the referenced files through the frontend working directory so an incorrect path or untracked asset cannot silently satisfy the object-only assertions.

~~~ts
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
    expect(layoutSource).toContain("viewportFit: \"cover\"");
    expect(layoutSource).toContain("manifest: \"/manifest.webmanifest\"");
    expect(stylesSource).toContain("safe-area-inset-top");
  });
});
~~~

- [ ] **Step 2: Run the focused test and verify the failure is meaningful**

Run:

~~~bash
cd frontend
npm test -- src/__tests__/pwa-metadata.test.ts
~~~

Expected: FAIL because src/app/manifest.ts does not yet exist. Do not proceed if the failure is caused by a test syntax/import mistake; correct the test until it fails specifically because the PWA production contract is absent.

- [ ] **Step 3: Commit the red test**

~~~bash
git add frontend/src/__tests__/pwa-metadata.test.ts
git commit -m "test(frontend): define iOS PWA metadata contract"
~~~

## Task 2: Add manifest and icon assets

**Files:**
- Create: frontend/src/app/manifest.ts
- Create: frontend/src/app/apple-icon.png
- Create: frontend/public/icons/kakeibo-192.png
- Create: frontend/public/icons/kakeibo-512.png
- Test: frontend/src/__tests__/pwa-metadata.test.ts

**Interfaces:**
- Consumes: existing frontend/src/app/icon.png (96x96 RGBA Kakeibo brand asset).
- Produces: manifest(): MetadataRoute.Manifest and browser-addressable PNG assets.

- [ ] **Step 1: Create the exact-size icon derivatives from the existing brand asset**

Use the checked-in 96x96 frontend/src/app/icon.png as the source and create only the three requested derivatives. Preserve PNG format and the existing transparent/background/logo treatment.

~~~bash
mkdir -p frontend/public/icons
sips -z 180 180 frontend/src/app/icon.png --out frontend/src/app/apple-icon.png
sips -z 192 192 frontend/src/app/icon.png --out frontend/public/icons/kakeibo-192.png
sips -z 512 512 frontend/src/app/icon.png --out frontend/public/icons/kakeibo-512.png
~~~

Verify dimensions before continuing:

~~~bash
file frontend/src/app/apple-icon.png frontend/public/icons/kakeibo-192.png frontend/public/icons/kakeibo-512.png
sips -g pixelWidth -g pixelHeight frontend/src/app/apple-icon.png frontend/public/icons/kakeibo-192.png frontend/public/icons/kakeibo-512.png
~~~

- [ ] **Step 2: Implement the typed manifest route**

Create frontend/src/app/manifest.ts with no runtime registration and no dynamic user/session data:

~~~ts
import type { MetadataRoute } from "next";

export default function manifest(): MetadataRoute.Manifest {
  return {
    name: "Kakeibo",
    short_name: "Kakeibo",
    description: "Kakeibo personal finance manager",
    start_url: "/",
    scope: "/",
    display: "standalone",
    background_color: "#f5f6f2",
    theme_color: "#17755f",
    icons: [
      {
        src: "/icons/kakeibo-192.png",
        sizes: "192x192",
        type: "image/png",
        purpose: "any",
      },
      {
        src: "/icons/kakeibo-512.png",
        sizes: "512x512",
        type: "image/png",
        purpose: "any",
      },
    ],
  };
}
~~~

- [ ] **Step 3: Run the focused test and verify the manifest is green**

Run:

~~~bash
cd frontend
npm test -- src/__tests__/pwa-metadata.test.ts
~~~

Expected: the manifest assertions pass; the root metadata/safe-area assertion may still fail until Task 3. If the import or icon assertion fails, fix the route/assets before moving on.

- [ ] **Step 4: Commit the manifest and assets**

~~~bash
git add frontend/src/app/manifest.ts frontend/src/app/apple-icon.png frontend/public/icons/kakeibo-192.png frontend/public/icons/kakeibo-512.png
git commit -m "feat(frontend): add standalone PWA manifest"
~~~

## Task 3: Add typed iOS metadata, viewport, and safe-area boundary

**Files:**
- Modify: frontend/src/app/layout.tsx
- Modify: frontend/src/app/globals.css
- Test: frontend/src/__tests__/pwa-metadata.test.ts

**Interfaces:**
- Consumes: Next.js metadata file route at /manifest.webmanifest, existing theme tokens, and existing mobile bottom-navigation safe-area handling.
- Produces: generated Apple web-app metadata, viewport-fit=cover, theme-color metadata, and mobile app-shell top inset.

- [ ] **Step 1: Extend the root metadata export with typed iOS settings**

In frontend/src/app/layout.tsx, import Metadata and Viewport from next, then replace the untyped metadata object with the following shape while preserving the existing title/description:

~~~tsx
import type { Metadata, Viewport } from "next";

export const metadata: Metadata = {
  title: "Kakeibo",
  description: "Kakeibo MVP",
  manifest: "/manifest.webmanifest",
  appleWebApp: {
    capable: true,
    title: "Kakeibo",
    statusBarStyle: "default",
  },
};

export const viewport: Viewport = {
  width: "device-width",
  initialScale: 1,
  viewportFit: "cover",
  themeColor: [
    { media: "(prefers-color-scheme: light)", color: "#f5f6f2" },
    { media: "(prefers-color-scheme: dark)", color: "#0b0f0d" },
  ],
};
~~~

Do not set userScalable: false or maximumScale. Do not add manual meta or link tags for values already produced by Next metadata.

- [ ] **Step 2: Add top safe-area padding to the mobile shell boundary**

In frontend/src/app/globals.css, add the following after the existing body base rules. The app shell already has h-screen and mobile bottom navigation already reserves safe-area-inset-bottom; this rule adds only the missing top inset and is zero outside a notched standalone viewport:

~~~css
@media (max-width: 1023px) {
  .app-shell-bg {
    padding-top: env(safe-area-inset-top, 0px);
  }
}
~~~

Keep the existing pb-[env(safe-area-inset-bottom)] behavior in MobileBottomNavigation and BottomSheet; do not duplicate or replace it with a fixed pixel value.

- [ ] **Step 3: Run the focused test and verify the complete contract is green**

Run:

~~~bash
cd frontend
npm test -- src/__tests__/pwa-metadata.test.ts
~~~

Expected: both tests pass with zero failures. The test must prove the manifest object, icon files, root metadata contract, viewport-fit contract, and safe-area source contract.

- [ ] **Step 4: Commit the root metadata and safe-area change**

~~~bash
git diff --check
git add frontend/src/app/layout.tsx frontend/src/app/globals.css
git commit -m "feat(frontend): enable iOS standalone viewport"
~~~

## Task 4: Refactor only after green and run full verification

**Files:**
- Modify: only files listed in Tasks 1-3 if cleanup is required.

**Interfaces:**
- Consumes: green focused PWA contract.
- Produces: verified frontend branch ready for PR review.

- [ ] **Step 1: Inspect the actual diff for scope and generated artifacts**

Run:

~~~bash
git status --short
git diff --stat origin/master...HEAD
git diff --check origin/master...HEAD
git diff origin/master...HEAD -- frontend/src/app/manifest.ts frontend/src/app/layout.tsx frontend/src/app/globals.css frontend/src/__tests__/pwa-metadata.test.ts
~~~

Confirm there is no service worker, PWA package, API cache, session change, unrelated dependency update, generated .next file, or accidental formatting churn.

- [ ] **Step 2: Run the full frontend test suite**

~~~bash
cd frontend
npm test
~~~

Expected: all baseline tests remain green, with no new skipped tests or failures.

- [ ] **Step 3: Run typecheck and build**

~~~bash
cd frontend
npm run lint
npm run build
~~~

Expected: type generation/typecheck and production standalone build exit with status 0. Inspect build output to confirm manifest/icon metadata routes are generated and no service-worker artifact exists.

- [ ] **Step 4: Perform manual iOS acceptance if an HTTPS test URL is available**

On iOS Safari, open the HTTPS app URL, use Share → Add to Home Screen, verify the Kakeibo name/icon, launch from Home Screen, confirm Safari URL/tab chrome is absent, and check notch/top content plus bottom home-indicator spacing. Record this as manual verification; do not claim it was run if no iOS device/test URL is available.

- [ ] **Step 5: Commit any cleanup only if it changes behavior-preserving clarity**

If the diff review finds a real duplication or naming issue, make the smallest correction, rerun the focused test, and commit with the matching Conventional Commit type. Otherwise do not create a cleanup-only commit.

## PR Delivery Checklist

- [ ] Re-read docs/90_archive/superpowers/specs/2026-08-27-frontend-pwa-ios-design.md against the final diff.
- [ ] Verify branch is based on current origin/master and contains only PEA-20 changes.
- [ ] Run git diff --check and all frontend verification commands after the final change.
- [ ] Push feat/frontend-pwa-ios to origin.
- [ ] Create a PR targeting master with title feat(frontend): enable iOS standalone PWA.
- [ ] PR body includes PEA-20, summary, automated tests, build, manual iOS status, no migration/config impact, and the explicit exclusion of offline/service worker behavior.
- [ ] Inspect the created PR body through the forge API/CLI to ensure Markdown newlines and issue reference are correct.
