import { expect, test } from "@playwright/test";
import fs from "node:fs";
import path from "node:path";
import {
  calibrateClockOffsetMs,
  getUnreadNotificationCountFromDb,
  getUserIdByEmail,
  insertOutboxExportBurst,
  resetUserNotifications,
  waitForExportAndCommit,
  waitForNotificationCount,
} from "./db-helper.mjs";

const VARIANT = process.env.BENCH_VARIANT || "baseline-poll-60s";
const BASE_URL = process.env.BENCH_BASE_URL || "http://192.168.0.245:13000";
const W1_SAMPLES = Number(process.env.BENCH_W1_SAMPLES || 6);
const IS_BASELINE = VARIANT.startsWith("baseline");

const ARTIFACT_DIR = path.resolve(
  process.cwd(),
  "artifacts/notifications-benchmark",
  VARIANT,
);

function percentile(values, p) {
  if (!values.length) return null;
  const sorted = [...values].sort((a, b) => a - b);
  const idx = Math.ceil((p / 100) * sorted.length) - 1;
  return Math.round(sorted[Math.max(0, Math.min(idx, sorted.length - 1))]);
}

function summarizeSeries(values) {
  if (!values.length) return { n: 0, min: null, p50: null, p95: null, p99: null, max: null, mean: null };
  const sorted = [...values].sort((a, b) => a - b);
  const sum = sorted.reduce((acc, v) => acc + v, 0);
  return {
    n: sorted.length,
    min: Math.round(sorted[0]),
    p50: percentile(sorted, 50),
    p95: percentile(sorted, 95),
    p99: percentile(sorted, 99),
    max: Math.round(sorted[sorted.length - 1]),
    mean: Math.round(sum / sorted.length),
  };
}

function attachNetworkTracker(page) {
  const events = [];
  let unreadGets = 0;
  let listGets = 0;
  const listUrls = [];
  let lastUnreadResponseAt = 0;
  let sseConnections = 0;

  page.on("request", (req) => {
    const url = req.url();
    if (req.method() === "GET" && url.includes("/api/bff/notifications/unread-count")) {
      unreadGets++;
      events.push({ ts: Date.now(), kind: "req:unread-count" });
    } else if (req.method() === "GET" && /\/api\/bff\/notifications(\?|$)/.test(url)) {
      listGets++;
      listUrls.push(url);
      events.push({ ts: Date.now(), kind: "req:list", url });
    } else if (url.includes("/api/bff/events") || url.includes("/api/bff/receipt-events")) {
      sseConnections++;
      events.push({ ts: Date.now(), kind: "req:sse", url });
    }
  });

  page.on("response", (res) => {
    const url = res.url();
    if (res.request().method() === "GET" && url.includes("/api/bff/notifications/unread-count")) {
      lastUnreadResponseAt = Date.now();
    }
  });

  return {
    reset() {
      unreadGets = 0;
      listGets = 0;
      listUrls.length = 0;
      events.length = 0;
      sseConnections = 0;
    },
    snapshot() {
      return {
        unreadGets,
        listGets,
        listUrls: [...listUrls],
        sseConnections,
        lastUnreadResponseAt,
      };
    },
  };
}

async function registerAndLogin(context, { email, password, name }) {
  const res = await context.request.post(`${BASE_URL}/api/auth/register`, {
    data: { email, password, name, locale: "en" },
    headers: { Origin: BASE_URL },
  });
  if (res.status() !== 200 && res.status() !== 201) {
    // User already exists from previous run; login directly
    const loginRes = await context.request.post(`${BASE_URL}/api/auth/login`, {
      data: { email, password },
      headers: { Origin: BASE_URL },
    });
    expect(loginRes.status(), `Login failed for ${email}: ${await loginRes.text()}`).toBe(200);
  }
}

async function seedAccountAndTransactions(context) {
  const accountsRes = await context.request.get(`${BASE_URL}/api/bff/accounts`);
  const existing = accountsRes.ok() ? await accountsRes.json() : [];
  const items = Array.isArray(existing) ? existing : existing?.items || [];
  let accountId = items[0]?.id;
  if (!accountId) {
    const createAcc = await context.request.post(`${BASE_URL}/api/bff/accounts`, {
      data: {
        name: "Bench Cash",
        type: "cash",
        currency: "JPY",
        icon: "wallet",
        color: "#10b981",
        startingBalance: 100000,
      },
      headers: { Origin: BASE_URL },
    });
    expect(createAcc.status(), `Create account failed: ${await createAcc.text()}`).toBe(200);
    const acc = await createAcc.json();
    accountId = acc.id;
  }

  const txnsRes = await context.request.get(`${BASE_URL}/api/bff/transactions?size=5`);
  const txnsBody = txnsRes.ok() ? await txnsRes.json() : { items: [] };
  if ((txnsBody.items || []).length === 0) {
    for (let i = 1; i <= 5; i++) {
      const txnRes = await context.request.post(`${BASE_URL}/api/bff/transactions`, {
        data: {
          commandKey: `bench-seed-${i}-${Date.now()}`,
          type: "expense",
          accountId,
          amount: 500 * i,
          currency: "JPY",
          txnDate: "2026-11-10",
          note: `Bench seed txn ${i}`,
        },
        headers: { Origin: BASE_URL },
      });
      expect(txnRes.status(), `Seed txn ${i} failed: ${await txnRes.text()}`).toBe(200);
    }
  }
}

async function configureEnglishPage(context) {
  const coalesceMs = Number(process.env.BENCH_COALESCE_MS || 0);
  const fallbackPollMs = Number(process.env.BENCH_FALLBACK_POLL_MS || 300_000);
  await context.addInitScript(
    ({ isBaseline, coalesce, fallbackPoll }) => {
      localStorage.setItem("lang", "en");
      if (!isBaseline) {
        localStorage.setItem("kakeibo.realtime.coalesceMs", String(coalesce));
        localStorage.setItem("kakeibo.realtime.healthyPollMs", String(fallbackPoll));
      }
    },
    { isBaseline: IS_BASELINE, coalesce: coalesceMs, fallbackPoll: fallbackPollMs },
  );
}

async function getBadgeCountFromDom(page) {
  const bell = page.locator('button[aria-label^="Notifications"]');
  const label = await bell.getAttribute("aria-label");
  if (!label) return null;
  const match = /\((\d+)\s+unread\)/.exec(label);
  return match ? Number(match[1]) : 0;
}

async function waitForBadgeCount(page, expectedCount, timeoutMs = 80_000) {
  const bell = page.locator('button[aria-label^="Notifications"]');
  if (expectedCount === 0) {
    await expect(bell).toHaveAttribute("aria-label", "Notifications", { timeout: timeoutMs });
  } else {
    await expect(bell).toHaveAttribute(
      "aria-label",
      `Notifications (${expectedCount} unread)`,
      { timeout: timeoutMs },
    );
  }
  return Date.now();
}

async function getRestUnreadCount(page) {
  return await page.evaluate(async () => {
    const r = await fetch("/api/bff/notifications/unread-count", { cache: "no-store" });
    const data = await r.json();
    return Number(data.count ?? 0);
  });
}

async function measureHttpRtt(context, samples = 7) {
  const rtts = [];
  for (let i = 0; i < samples; i++) {
    const t0 = Date.now();
    await context.request.get(`${BASE_URL}/api/bff/notifications/unread-count`);
    rtts.push(Date.now() - t0);
  }
  return summarizeSeries(rtts);
}

test.describe.serial("Notifications & SSE Benchmark (#251)", () => {
  const userA = {
    email: "bench-notif-a@example.test",
    password: "BenchPassword123!",
    name: "Bench User A",
  };
  const userB = {
    email: "bench-notif-b@example.test",
    password: "BenchPassword123!",
    name: "Bench User B",
  };

  let userAId;
  let userBId;
  let clockCalibration;
  const results = {
    meta: {
      variant: VARIANT,
      baseUrl: BASE_URL,
      sha: process.env.BENCH_GIT_SHA || "unknown",
      outboxPollMs: Number(process.env.BENCH_OUTBOX_POLL_MS || 2000),
      exportPollMs: 2000,
      frontendPollMs: IS_BASELINE ? 60_000 : Number(process.env.BENCH_FALLBACK_POLL_MS || 300_000),
      coalesceMs: Number(process.env.BENCH_COALESCE_MS || 0),
      proxy: "Direct Next.js standalone BFF -> Spring Boot HTTP (no nginx)",
      replicas: "1 backend, 1 frontend (Docker context server9 / 192.168.0.245)",
      timestampUtc: new Date().toISOString(),
    },
    workloads: {},
  };

  test.beforeAll(async ({ browser }) => {
    fs.mkdirSync(ARTIFACT_DIR, { recursive: true });
    const ctx = await browser.newContext();
    await registerAndLogin(ctx, userA);
    await seedAccountAndTransactions(ctx);
    const httpRtt = await measureHttpRtt(ctx, 7);
    await ctx.close();

    const ctxB = await browser.newContext();
    await registerAndLogin(ctxB, userB);
    await ctxB.close();

    userAId = getUserIdByEmail(userA.email);
    userBId = getUserIdByEmail(userB.email);
    expect(userAId).toBeTruthy();
    expect(userBId).toBeTruthy();

    clockCalibration = await calibrateClockOffsetMs(9);
    results.meta.clockCalibration = clockCalibration;
    results.meta.httpRttMs = httpRtt;
  });

  test.afterAll(async () => {
    results.meta.clockCalibrationAfter = await calibrateClockOffsetMs(5);
    fs.writeFileSync(path.join(ARTIFACT_DIR, "report.json"), JSON.stringify(results, null, 2));
  });

  test("W1: Single Export COMPLETED -> Inbox Commit -> Badge Render", async ({ browser }) => {
    test.setTimeout(600_000);
    const samples = [];
    for (let i = 0; i < W1_SAMPLES; i++) {
      resetUserNotifications(userAId);
      const ctx = await browser.newContext();
      await configureEnglishPage(ctx);
      await registerAndLogin(ctx, userA);
      const page = await ctx.newPage();
      const tracker = attachNetworkTracker(page);

      const initialPollPromise = page.waitForResponse(
        (res) => res.url().includes("/api/bff/notifications/unread-count") && res.status() === 200,
      );
      await page.goto("/tools/export", { waitUntil: "domcontentloaded" });
      await initialPollPromise;
      await waitForBadgeCount(page, 0, 15_000);
      tracker.reset();

      // Spread commits across the 60s poll window for Baseline so samples avoid phase bias
      const phaseWaitMs = IS_BASELINE ? Math.round(((i + 0.5) / W1_SAMPLES) * 52_000) : i * 250;
      if (phaseWaitMs > 0) {
        await page.waitForTimeout(phaseWaitMs);
      }

      const exportCreatePromise = page.waitForResponse(
        (res) => res.url().includes("/api/bff/export/transactions") && res.status() === 202,
      );
      await page.locator('form button[type="submit"]').first().click();
      const createRes = await exportCreatePromise;
      const createdJob = await createRes.json();

      const [tToastMac, dbTiming, tBadgeMac] = await Promise.all([
        expect(page.getByText(/Export hoàn tất:/))
          .toBeVisible({ timeout: 25_000 })
          .then(() => Date.now()),
        waitForExportAndCommit(userAId, createdJob.jobId, 25_000),
        waitForBadgeCount(page, 1, 80_000),
      ]);
      const restCount = await getRestUnreadCount(page);
      const net = tracker.snapshot();

      const inboxToBadgeMs = Math.round(tBadgeMac - clockCalibration.offsetMs - dbTiming.inboxCommitMs);
      const toastToBadgeMs = tBadgeMac - tToastMac;
      samples.push({
        sample: i + 1,
        phaseWaitMs,
        jobCompletedToInboxCommitMs: dbTiming.jobCompletedToInboxCommitMs,
        inboxCommitToBadgeMs: inboxToBadgeMs,
        toastToBadgeMs,
        unreadGetsDuringWait: net.unreadGets,
        listGetsDuringWait: net.listGets,
        restCount,
        matchesRest: restCount === 1,
      });

      await ctx.close();
    }

    results.workloads.w1SingleExport = {
      samples,
      jobCompletedToInboxCommitMs: summarizeSeries(samples.map((s) => s.jobCompletedToInboxCommitMs)),
      inboxCommitToBadgeMs: summarizeSeries(samples.map((s) => s.inboxCommitToBadgeMs)),
      toastToBadgeMs: summarizeSeries(samples.map((s) => s.toastToBadgeMs)),
      allMatchedRest: samples.every((s) => s.matchesRest),
    };
  });

  test("W2: Burst 10 and Burst 100 notifications (drawer closed -> open -> load more)", async ({
    browser,
  }) => {
    test.setTimeout(300_000);
    const burstRuns = [];
    for (const burstSize of [10, 100]) {
      resetUserNotifications(userAId);
      const ctx = await browser.newContext();
      await configureEnglishPage(ctx);
      await registerAndLogin(ctx, userA);
      const page = await ctx.newPage();
      const tracker = attachNetworkTracker(page);

      await page.goto("/dashboard", { waitUntil: "domcontentloaded" });
      await waitForBadgeCount(page, 0, 15_000);
      tracker.reset();

      insertOutboxExportBurst(userAId, burstSize);
      const committed = await waitForNotificationCount(userAId, burstSize, 30_000);
      const tBadgeMac = await waitForBadgeCount(page, burstSize, 80_000);
      const netDuringBurst = tracker.snapshot();
      const restCount = await getRestUnreadCount(page);

      // Open drawer and measure list load
      tracker.reset();
      const firstListPromise = page.waitForResponse(
        (res) => /\/api\/bff\/notifications(\?|$)/.test(res.url()) && res.status() === 200,
      );
      await page.locator('button[aria-label^="Notifications"]').click();
      await firstListPromise;
      await page.waitForTimeout(300);
      const netOnOpen = tracker.snapshot();

      let loadMoreListGets = 0;
      if (burstSize === 100) {
        const loadMoreBtn = page.getByRole("button", { name: /Load more/i });
        if (await loadMoreBtn.isVisible()) {
          tracker.reset();
          const page2Promise = page.waitForResponse(
            (res) => res.url().includes("page=1") && res.status() === 200,
          );
          await loadMoreBtn.click();
          await page2Promise;
          loadMoreListGets = tracker.snapshot().listGets;
        }
      }

      burstRuns.push({
        burstSize,
        firstCommitToBadgeMs: Math.round(
          tBadgeMac - clockCalibration.offsetMs - committed.firstCommitMs,
        ),
        lastCommitToBadgeMs: Math.round(
          tBadgeMac - clockCalibration.offsetMs - committed.lastCommitMs,
        ),
        unreadGetsDuringBurst: netDuringBurst.unreadGets,
        listGetsDuringBurst: netDuringBurst.listGets,
        drawerOpenUnreadGets: netOnOpen.unreadGets,
        drawerOpenListGets: netOnOpen.listGets,
        loadMoreListGets,
        restCount,
        matchesRest: restCount === burstSize,
      });

      await ctx.close();
    }
    results.workloads.w2Burst = burstRuns;
  });

  test("W3: Drawer open/reopen with cached filters (ALL / UNREAD / ALERTS)", async ({ browser }) => {
    resetUserNotifications(userAId);
    const ctx = await browser.newContext();
    await configureEnglishPage(ctx);
    await registerAndLogin(ctx, userA);
    const page = await ctx.newPage();
    const tracker = attachNetworkTracker(page);

    insertOutboxExportBurst(userAId, 1);
    await waitForNotificationCount(userAId, 1, 20_000);

    await page.goto("/dashboard", { waitUntil: "domcontentloaded" });
    await waitForBadgeCount(page, 1, 15_000);

    // Populate ALL, UNREAD, ALERTS caches in drawer, then close drawer
    await page.locator('button[aria-label^="Notifications"]').click();
    await page.getByRole("tab", { name: /Unread/i }).click();
    await page.waitForTimeout(200);
    await page.getByRole("tab", { name: /Alerts/i }).click();
    await page.waitForTimeout(200);
    await page.getByRole("tab", { name: /^All/i }).click();
    await page.waitForTimeout(200);
    await page.locator('button[aria-label="Close notifications"]').click();
    await page.waitForTimeout(200);

    // Commit notification #2 while drawer is closed
    insertOutboxExportBurst(userAId, 1);
    await waitForNotificationCount(userAId, 2, 20_000);
    tracker.reset();

    await page.locator('button[aria-label^="Notifications"]').click();
    await page.waitForTimeout(1000);
    const netReopen = tracker.snapshot();
    const domBadgeRightAfterOpen = await getBadgeCountFromDom(page);

    await page.getByRole("tab", { name: /Unread/i }).click();
    await page.waitForTimeout(400);
    const netSwitchUnread = tracker.snapshot();

    results.workloads.w3DrawerReopenCachedFilters = {
      domBadgeWithin1sAfterOpen: domBadgeRightAfterOpen,
      expectedCount: 2,
      unreadRefetchedOnOpen: netReopen.unreadGets > 0,
      listGetsOnOpen: netReopen.listGets,
      listGetsAfterSwitchUnread: netSwitchUnread.listGets,
    };

    await ctx.close();
  });

  test("W4: Commit while GET /unread-count is in-flight", async ({ browser }) => {
    test.setTimeout(300_000);
    resetUserNotifications(userAId);
    insertOutboxExportBurst(userAId, 1);
    await waitForNotificationCount(userAId, 1, 20_000);

    const ctx = await browser.newContext();
    await configureEnglishPage(ctx);
    await registerAndLogin(ctx, userA);
    const page = await ctx.newPage();

    await page.goto("/dashboard", { waitUntil: "domcontentloaded" });
    await waitForBadgeCount(page, 1, 15_000);

    let interceptedOnce = false;
    await page.route("**/api/bff/notifications/unread-count", async (route) => {
      if (!interceptedOnce) {
        interceptedOnce = true;
        const response = await route.fetch();
        const body = await response.text(); // captured count=1 before commit #2
        // Commit notification #2 while this GET is still in-flight
        insertOutboxExportBurst(userAId, 1);
        await waitForNotificationCount(userAId, 2, 20_000);
        await new Promise((r) => setTimeout(r, 250));
        await route.fulfill({ response, body });
        return;
      }
      await route.continue();
    });

    // Wait for next natural poll (or trigger immediate focus/visibility refetch under SSE 300s poll) -> wait up to 75s
    const tInterceptWaitStart = Date.now();
    if (!IS_BASELINE) {
      await page.evaluate(() => document.dispatchEvent(new Event("visibilitychange")));
    }
    await expect.poll(() => interceptedOnce, { timeout: 70_000 }).toBe(true);
    const tStaleFulfilledMac = Date.now();

    let badgeAfter5s = null;
    await page.waitForTimeout(5_000);
    badgeAfter5s = await getBadgeCountFromDom(page);

    const tConvergedTo2Mac = await waitForBadgeCount(page, 2, 75_000);
    const restCount = await getRestUnreadCount(page);

    results.workloads.w4InflightGetRace = {
      badge5sAfterStaleResponse: badgeAfter5s,
      convergedTo2Within5s: badgeAfter5s === 2,
      staleResponseToConvergenceMs: tConvergedTo2Mac - tStaleFulfilledMac,
      totalWaitMs: tConvergedTo2Mac - tInterceptWaitStart,
      finalRestCount: restCount,
      matchesRest: restCount === 2,
    };

    await ctx.close();
  });

  test("W5: Multi-tab sync (User A x2 tabs) & Cross-user isolation (User B)", async ({
    browser,
  }) => {
    resetUserNotifications(userAId);
    resetUserNotifications(userBId);
    insertOutboxExportBurst(userAId, 2);
    await waitForNotificationCount(userAId, 2, 20_000);

    const ctxA = await browser.newContext();
    await configureEnglishPage(ctxA);
    await registerAndLogin(ctxA, userA);
    const tabA1 = await ctxA.newPage();
    const tabA2 = await ctxA.newPage();

    const ctxB = await browser.newContext();
    await configureEnglishPage(ctxB);
    await registerAndLogin(ctxB, userB);
    const tabB1 = await ctxB.newPage();

    await Promise.all([
      tabA1.goto("/dashboard", { waitUntil: "domcontentloaded" }),
      tabA2.goto("/dashboard", { waitUntil: "domcontentloaded" }),
      tabB1.goto("/dashboard", { waitUntil: "domcontentloaded" }),
    ]);

    await Promise.all([
      waitForBadgeCount(tabA1, 2, 15_000),
      waitForBadgeCount(tabA2, 2, 15_000),
      waitForBadgeCount(tabB1, 0, 15_000),
    ]);

    await tabA1.locator('button[aria-label^="Notifications"]').click();
    const markAllBtn = tabA1.getByRole("button", { name: /Mark all read/i });
    await expect(markAllBtn).toBeVisible({ timeout: 10_000 });
    const tActionMac = Date.now();
    await markAllBtn.click();
    await waitForBadgeCount(tabA1, 0, 10_000);

    const tTab2SyncedMac = await waitForBadgeCount(tabA2, 0, 80_000);
    const userBDbCount = getUnreadNotificationCountFromDb(userBId);
    const tabB1DomCount = await getBadgeCountFromDom(tabB1);

    results.workloads.w5MultiTabAndIsolation = {
      tab1ActionToTab2SyncedMs: tTab2SyncedMac - tActionMac,
      tabB1DomCount,
      userBDbCount,
      isolated: tabB1DomCount === 0 && userBDbCount === 0,
    };

    await ctxA.close();
    await ctxB.close();
  });

  test("W6: Idle polling load (65s) & Offline->Commit->Reconnect recovery", async ({ browser }) => {
    resetUserNotifications(userAId);
    const ctx = await browser.newContext();
    await configureEnglishPage(ctx);
    await registerAndLogin(ctx, userA);
    const page = await ctx.newPage();
    const tracker = attachNetworkTracker(page);

    await page.goto("/dashboard", { waitUntil: "domcontentloaded" });
    await waitForBadgeCount(page, 0, 15_000);
    tracker.reset();

    await page.waitForTimeout(65_000);
    const idleSnap = tracker.snapshot();

    // Offline -> commit -> online
    await ctx.setOffline(true);
    insertOutboxExportBurst(userAId, 1);
    const committed = await waitForNotificationCount(userAId, 1, 20_000);
    await page.waitForTimeout(1_000);

    tracker.reset();
    const tReconnectMac = Date.now();
    await ctx.setOffline(false);
    // Simulate returning focus to window upon network restoration
    await page.evaluate(() => window.dispatchEvent(new Event("online")));
    const tBadgeAfterReconnectMac = await waitForBadgeCount(page, 1, 80_000);
    const reconnectSnap = tracker.snapshot();

    results.workloads.w6IdleAndReconnect = {
      idleWindowMs: 65_000,
      idleUnreadGets: idleSnap.unreadGets,
      idleListGets: idleSnap.listGets,
      sseConnectionsObserved: idleSnap.sseConnections,
      reconnectToBadgeMs: tBadgeAfterReconnectMac - tReconnectMac,
      commitToBadgeMs: Math.round(
        tBadgeAfterReconnectMac - clockCalibration.offsetMs - committed.lastCommitMs,
      ),
      unreadGetsDuringReconnect: reconnectSnap.unreadGets,
    };

    await ctx.close();
  });
});
