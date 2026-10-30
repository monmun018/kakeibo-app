import { chromium } from "playwright";
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";

const output = path.resolve(process.env.DEEP_REPORT_DIR || "artifacts/deep-profile");
const pairs = Number(process.env.DEEP_PAIRS || 30);
const warmups = Number(process.env.DEEP_WARMUPS || 5);
assert(Number.isInteger(pairs) && pairs >= 10);
assert(Number.isInteger(warmups) && warmups >= 1);
fs.mkdirSync(output, { recursive: true });
const screens = [
  { id: "transactions", route: "/transactions", text: "Browser fixture 1", api: "/transactions?" },
  { id: "transaction-new", route: "/transactions/new", text: "Cash", api: "/accounts" },
  { id: "accounts", route: "/accounts", text: "Cash", api: "/accounts" },
];
const baseURLs = {
  before: process.env.DEEP_BEFORE_URL || "http://127.0.0.1:3101",
  after: process.env.DEEP_AFTER_URL || "http://127.0.0.1:3102",
};
const data = {
  pairs,
  warmups,
  generatedAt: new Date().toISOString(),
  node: process.version,
  screens,
  baseURLs,
  samples: [],
  profiles: [],
  storageProbes: [],
};
const browser = await chromium.launch({ headless: true });
data.browser = browser.version();
const save = () => fs.writeFileSync(path.join(output, "raw.json"), JSON.stringify(data, null, 2));

async function prepare(version, blockedStorage = false) {
  const baseURL = baseURLs[version];
  const context = await browser.newContext({
    baseURL,
    viewport: { width: 1440, height: 900 },
    locale: "en-US",
  });
  await context.addInitScript(
    ({ blockedStorage }) => {
      localStorage.setItem("lang", "en");
      window.__pending = 0;
      window.__reads = {};
      window.__errors = [];
      const getItem = Storage.prototype.getItem;
      Storage.prototype.getItem = function (key) {
        window.__reads[key] = (window.__reads[key] || 0) + 1;
        if (blockedStorage) throw new DOMException("Storage access blocked by benchmark", "SecurityError");
        return getItem.call(this, key);
      };
      const fetcher = window.fetch;
      window.fetch = async (...args) => {
        window.__pending++;
        try {
          const response = await fetcher(...args);
          // Keep the counter until the finite response body, not just headers.
          response
            .clone()
            .arrayBuffer()
            .finally(() => window.__pending--);
          return response;
        } catch (error) {
          window.__pending--;
          throw error;
        }
      };
      window.__metrics = { cls: 0, longTaskMs: 0, longTasks: 0, lcp: null };
      for (const type of ["longtask", "layout-shift", "largest-contentful-paint"]) {
        new PerformanceObserver((list) => {
          for (const e of list.getEntries()) {
            if (type === "longtask") {
              window.__metrics.longTaskMs += e.duration;
              window.__metrics.longTasks++;
            }
            if (type === "layout-shift" && !e.hadRecentInput) window.__metrics.cls += e.value;
            if (type === "largest-contentful-paint") window.__metrics.lcp = e.startTime;
          }
        }).observe({ type, buffered: true });
      }
    },
    { blockedStorage },
  );
  const auth = await context.request.post("/api/auth/login", {
    headers: { origin: baseURL },
    data: { email: "demo@example.test", password: "fixture-password" },
  });
  assert.equal(auth.status(), 200);
  await context.request.post("http://127.0.0.1:4310/__fixture/reset");
  const page = await context.newPage();
  const errors = [];
  const consoleErrors = [];
  const httpErrors = [];
  page.on("pageerror", (error) => errors.push(error.message));
  page.on("console", (message) => {
    if (message.type() === "error") consoleErrors.push(message.text());
  });
  page.on("response", (response) => {
    if (response.status() >= 400) httpErrors.push({ status: response.status(), url: response.url() });
  });
  return { context, page, errors, consoleErrors, httpErrors };
}

async function navigate(page, screen) {
  const api = page.waitForResponse((r) => r.url().includes(`/api/bff${screen.api}`) && r.ok());
  await page.goto(screen.route, { waitUntil: "domcontentloaded" });
  await (await api).finished();
  await page.waitForFunction(
    (text) => window.__pending === 0 && document.body.innerText.includes(text),
    screen.text,
    { polling: "raf", timeout: 15000 },
  );
  return page.evaluate(
    () =>
      new Promise((resolve) =>
        requestAnimationFrame(() =>
          requestAnimationFrame(() => {
            const navigation = performance.getEntriesByType("navigation")[0];
            const resources = performance.getEntriesByType("resource");
            const js = resources.filter((r) => new URL(r.name).pathname.endsWith(".js"));
            const api = resources.filter(
              (r) => r.name.includes("/api/bff/") && !r.name.includes("receipt-events"),
            );
            resolve({
              readyMs: performance.now(),
              ttfbMs: navigation.responseStart,
              documentEndMs: navigation.responseEnd,
              domContentLoadedMs: navigation.domContentLoadedEventEnd,
              fcpMs: performance.getEntriesByName("first-contentful-paint")[0]?.startTime ?? null,
              ...window.__metrics,
              storageReads: window.__reads,
              jsCount: js.length,
              jsEncodedBytes: js.reduce((sum, r) => sum + r.encodedBodySize, 0),
              jsDecodedBytes: js.reduce((sum, r) => sum + r.decodedBodySize, 0),
              lastJsEndMs: Math.max(0, ...js.map((r) => r.responseEnd)),
              apiCount: api.length,
              firstApiStartMs: Math.min(...api.map((r) => r.startTime)),
              lastApiEndMs: Math.max(...api.map((r) => r.responseEnd)),
              api: api.map((r) => ({
                path: new URL(r.name).pathname,
                startMs: r.startTime,
                durationMs: r.duration,
                responseEndMs: r.responseEnd,
              })),
              resources: resources
                .filter((r) => !r.name.includes("receipt-events"))
                .map((r) => ({
                  path: new URL(r.name).pathname,
                  type: r.initiatorType,
                  startMs: r.startTime,
                  durationMs: r.duration,
                  bytes: r.encodedBodySize,
                })),
            });
          }),
        ),
      ),
  );
}

async function readStream(cdp, stream) {
  let body = "";
  for (;;) {
    const part = await cdp.send("IO.read", { handle: stream });
    body += part.base64Encoded ? Buffer.from(part.data, "base64").toString() : part.data;
    if (part.eof) break;
  }
  await cdp.send("IO.close", { handle: stream });
  return body;
}

async function measure(version, screen, round, profiling = false) {
  const { context, page, errors, consoleErrors, httpErrors } = await prepare(version);
  try {
    const cdp = await context.newCDPSession(page);
    await cdp.send("Performance.enable");
    const initial = Object.fromEntries(
      (await cdp.send("Performance.getMetrics")).metrics.map((m) => [m.name, m.value]),
    );
    if (profiling) {
      await cdp.send("Profiler.enable");
      await cdp.send("Profiler.setSamplingInterval", { interval: 1000 });
      await cdp.send("Tracing.start", {
        categories: "devtools.timeline,v8,blink.user_timing,loading,disabled-by-default-devtools.timeline",
        transferMode: "ReturnAsStream",
      });
      await cdp.send("Profiler.start");
    }
    const metrics = await navigate(page, screen);
    const final = Object.fromEntries(
      (await cdp.send("Performance.getMetrics")).metrics.map((m) => [m.name, m.value]),
    );
    for (const key of ["TaskDuration", "ScriptDuration", "LayoutDuration", "RecalcStyleDuration"])
      metrics[`${key}Ms`] = (final[key] - (initial[key] || 0)) * 1000;
    Object.assign(metrics, { version, screen: screen.id, round, errors, consoleErrors, httpErrors });
    assert.deepEqual(errors, []);
    assert.deepEqual(consoleErrors, []);
    assert.deepEqual(httpErrors, []);
    if (profiling) {
      const { profile } = await cdp.send("Profiler.stop");
      const complete = new Promise((resolve) => cdp.once("Tracing.tracingComplete", resolve));
      await cdp.send("Tracing.end");
      const { stream } = await complete;
      const prefix = `${screen.id}-${version}-${round}`;
      fs.writeFileSync(path.join(output, `${prefix}.cpuprofile`), JSON.stringify(profile));
      fs.writeFileSync(path.join(output, `${prefix}.trace.json`), await readStream(cdp, stream));
      await page.screenshot({ path: path.join(output, `${prefix}.png`), fullPage: true });
      data.profiles.push({ ...metrics, prefix });
    } else if (round >= 0) data.samples.push(metrics);
    return metrics;
  } finally {
    await context.close();
  }
}

try {
  for (let round = -warmups; round < pairs; round++) {
    for (let j = 0; j < screens.length; j++) {
      const screen = screens[(j + round + warmups) % screens.length];
      const order = (round + warmups + j) % 2 ? ["after", "before"] : ["before", "after"];
      for (const version of order) await measure(version, screen, round);
    }
    save();
    console.log(`${round < 0 ? "warmup" : "pair"} ${round + 1}/${pairs}`);
  }
  // Diagnostic instrumentation is excluded from the timing samples above.
  for (let round = 0; round < 3; round++) {
    for (const screen of screens)
      for (const version of round % 2 ? ["after", "before"] : ["before", "after"]) {
        await measure(version, screen, round, true);
        save();
      }
    console.log(`Chrome CPU/trace round ${round + 1}/3`);
  }
  // Check whether the earlier storage-blocked test reflects a browser failure.
  for (const version of ["before", "after"]) {
    const { context, page, errors, consoleErrors, httpErrors } = await prepare(version, true);
    try {
      await page.goto("/accounts", { waitUntil: "domcontentloaded" });
      await page.waitForTimeout(1500);
      const text = await page.locator("body").innerText();
      data.storageProbes.push({
        version,
        errors,
        consoleErrors,
        httpErrors,
        cashVisible: text.includes("Cash"),
        body: text.slice(0, 2000),
      });
      await page.screenshot({ path: path.join(output, `storage-blocked-${version}.png`), fullPage: true });
    } finally {
      await context.close();
    }
  }
  assert.equal(data.samples.length, pairs * screens.length * 2);
  assert.equal(data.profiles.length, 18);
  save();
  console.log(
    `Completed: ${data.samples.length} timing samples; ${data.profiles.length} CPU profiles and Chrome traces`,
  );
} finally {
  save();
  await browser.close();
}
