import { test, expect } from "@playwright/test";
import fs from "node:fs";

const measured = Number(process.env.BROWSER_SAMPLES || 5);
const warmups = Number(process.env.BROWSER_WARMUP || 1);
if (!Number.isInteger(measured) || measured < 1 || !Number.isInteger(warmups) || warmups < 0) {
  throw new Error("BROWSER_SAMPLES must be positive and BROWSER_WARMUP nonnegative integers");
}
const routes = [
  { id: "login", route: "/", selector: 'input[type="email"]' },
  { id: "transactions", route: "/transactions", text: "Browser fixture 1", api: "/transactions?" },
  { id: "transaction-new", route: "/transactions/new", selector: 'input[type="date"]', api: "/accounts" },
  { id: "accounts", route: "/accounts", text: "Cash", api: "/accounts" },
  { id: "budgets", route: "/budgets", selector: '[data-testid="budget-input-cat-2"]', api: "/budgets?" },
  {
    id: "calendar",
    route: "/calendar",
    selector: '[data-ui="calendar-month-grid"]',
    api: "/reports/calendar-month?",
  },
  { id: "settings", route: "/settings", text: "Base currency", api: "/users/me" },
  { id: "profile", route: "/profile", selector: 'input[name="name"]', value: "Demo User", api: "/users/me" },
  { id: "export", route: "/tools/export", text: "Cash (JPY)", api: "/export/jobs?" },
  { id: "backup", route: "/tools/backup", text: "Full Backup ZIP" },
  {
    id: "csv-import",
    route: "/tools/csv",
    selector: 'input[type="file"]',
    api: "/import/csv/history?",
  },
  { id: "pdf-start", route: "/tools/import-pdf/start", selector: 'input[type="file"]', api: "/accounts" },
  {
    id: "pdf-history",
    route: "/tools/import-pdf/history",
    text: "No import history yet",
    api: "/transactions/import/pdf/history?",
  },
  { id: "banks", route: "/banks", text: "MUFG", api: "/banks/mufg/setup" },
  { id: "mufg-import", route: "/banks/mufg/import", selector: "#csv-upload", api: "/banks/mufg/setup" },
  { id: "mufg-rules", route: "/banks/mufg/rules", text: "ルールを追加", api: "/banks/mufg/rules" },
  { id: "mail-import", route: "/tools/mail-import", text: "Import history", api: "/mail-import/candidates?" },
  {
    id: "mail-history",
    route: "/tools/mail-import/history",
    text: "View details",
    api: "/mail-import/runs?",
  },
  {
    id: "receipt-inbox",
    route: "/tools/receipt-ocr",
    selector: '[data-testid="receipt-card-r-1"]',
    api: "/receipts?",
  },
  {
    id: "receipt-detail",
    route: "/tools/receipt-ocr/r-1",
    selector: "#field-transactionDate",
    value: "2026-10-01",
    api: "/receipts/r-1/draft",
  },
];

async function installInstrumentation(context) {
  await context.addInitScript(() => {
    localStorage.setItem("lang", "en");
    window.__pending = 0;
    window.__metrics = { longTasks: 0, longTaskMs: 0, cls: 0, lcp: null };
    const originalFetch = window.fetch;
    window.fetch = async (...args) => {
      window.__pending++;
      try {
        const response = await originalFetch(...args);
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
    for (const type of ["longtask", "layout-shift", "largest-contentful-paint"]) {
      try {
        new PerformanceObserver((list) => {
          for (const entry of list.getEntries()) {
            if (type === "longtask") {
              window.__metrics.longTasks++;
              window.__metrics.longTaskMs += entry.duration;
            }
            if (type === "layout-shift" && !entry.hadRecentInput) window.__metrics.cls += entry.value;
            if (type === "largest-contentful-paint") window.__metrics.lcp = entry.startTime;
          }
        }).observe({ type, buffered: true });
      } catch {
        /* Unsupported browser metric stays null. */
      }
    }
  });
}

async function ready(page, screen) {
  await page.waitForFunction(
    ({ selector, text, value }) =>
      window.__pending === 0 &&
      (!selector || !!document.querySelector(selector)) &&
      (!value || document.querySelector(selector)?.value === value) &&
      (!text || document.body.innerText.includes(text)),
    screen,
    { polling: "raf", timeout: 12_000 },
  );
  return page.evaluate(
    () =>
      new Promise((resolve) =>
        requestAnimationFrame(() => requestAnimationFrame(() => resolve(performance.now()))),
      ),
  );
}

async function navigate(page, screen) {
  const response = screen.api
    ? page.waitForResponse((r) => r.url().includes(`/api/bff${screen.api}`) && r.ok())
    : Promise.resolve();
  await page.goto(screen.route, { waitUntil: "domcontentloaded" });
  const primary = await response;
  if (primary) await primary.finished();
  const duration = await ready(page, screen);
  await expect(page.getByText("This page could not be loaded", { exact: true })).toHaveCount(0);
  return duration;
}

async function action(page, locator, operation, condition, event = "click") {
  // The clock starts at the actual DOM event, not before Playwright's actionability wait.
  await locator.evaluate(
    (element, { event, condition }) => {
      element.addEventListener(
        event,
        () => {
          window.__actionStart = performance.now();
          window.__actionElapsed = null;
          const predicate = new Function(`return (${condition})`);
          function check() {
            if (predicate())
              requestAnimationFrame(() =>
                requestAnimationFrame(() => {
                  window.__actionElapsed = performance.now() - window.__actionStart;
                }),
              );
            else requestAnimationFrame(check);
          }
          requestAnimationFrame(check);
        },
        { once: true, capture: true },
      );
    },
    { event, condition },
  );
  await operation();
  await page.waitForFunction(() => Number.isFinite(window.__actionElapsed), null, {
    polling: "raf",
    timeout: 12_000,
  });
  return page.evaluate(() => window.__actionElapsed);
}

async function runSamples({ browser, baseURL }, info, scenario, run) {
  const result = {
    version: process.env.BROWSER_VERSION || "local",
    viewport: info.project.name,
    browser: browser.version(),
    scenario,
    sampleCount: measured,
    warmups,
    calendarSetupMonth: process.env.BROWSER_CALENDAR_MONTH || null,
    samples: [],
    errors: [],
    consoleErrors: [],
    httpErrors: [],
  };
  let caught;
  try {
    for (let i = -warmups; i < measured; i++) {
      const context = await browser.newContext({
        ...info.project.use,
        baseURL,
        ...(i === -warmups
          ? { recordVideo: { dir: info.outputPath("video"), size: { width: 960, height: 720 } } }
          : {}),
      });
      await installInstrumentation(context);
      if (scenario !== "load:login") {
        const response = await context.request.post("/api/auth/login", {
          headers: { origin: baseURL },
          data: { email: "demo@example.test", password: "fixture-password" },
        });
        expect(response.status()).toBe(200);
      }
      await context.request.post("http://127.0.0.1:4310/__fixture/reset");
      const page = await context.newPage();
      page.on("pageerror", (error) => result.errors.push(error.message));
      page.on("console", (message) => {
        if (message.type() === "error") result.consoleErrors.push(message.text());
      });
      page.on("response", (response) => {
        if (response.status() >= 400 && !response.url().includes("favicon"))
          result.httpErrors.push({ status: response.status(), url: response.url() });
      });
      if (i === -warmups) await context.tracing.start({ screenshots: true, snapshots: true });
      try {
        const durationMs = await run(page, context);
        expect(Number.isFinite(durationMs) && durationMs >= 0, "valid browser duration").toBe(true);
        if (i >= 0)
          result.samples.push({
            durationMs,
            ...(await page.evaluate(() => window.__metrics)),
            requests: await (await context.request.get("http://127.0.0.1:4310/__fixture/requests")).json(),
          });
        if (i === -warmups) {
          await page.screenshot({ path: info.outputPath("screen.png"), fullPage: true });
          await context.tracing.stop({ path: info.outputPath("trace.zip") });
        }
      } catch (error) {
        await page.screenshot({ path: info.outputPath("failure.png"), fullPage: true }).catch(() => {});
        if (i === -warmups) await context.tracing.stop({ path: info.outputPath("trace.zip") });
        throw error;
      } finally {
        await context.close();
      }
    }
    expect(result.errors, "uncaught browser errors").toEqual([]);
    expect(result.consoleErrors, "browser console errors").toEqual([]);
    expect(result.httpErrors, "unexpected HTTP errors").toEqual([]);
  } catch (error) {
    caught = error;
  }
  result.status = caught ? "failed" : "passed";
  if (caught) result.failure = caught.message;
  fs.writeFileSync(info.outputPath("measure.json"), JSON.stringify(result, null, 2));
  if (caught) throw caught;
}

for (const screen of routes)
  test(`load:${screen.id}`, async ({ browser, baseURL }, info) =>
    runSamples({ browser, baseURL }, info, `load:${screen.id}`, (page) => navigate(page, screen)));

test("action:mobile-menu-open", async ({ browser, baseURL }, info) => {
  test.skip(info.project.name !== "mobile", "Mobile navigation only");
  await runSamples({ browser, baseURL }, info, "action:mobile-menu-open", async (page) => {
    await navigate(
      page,
      routes.find((s) => s.id === "accounts"),
    );
    const duration = await action(
      page,
      page.getByRole("button", { name: "More", exact: true }),
      () => page.getByRole("button", { name: "More", exact: true }).click(),
      '!!document.querySelector("[role=dialog]")',
    );
    await page.getByRole("dialog").getByRole("link", { name: "Settings", exact: true }).click();
    await expect(page).toHaveURL(/\/settings/);
    await expect(page.getByRole("dialog")).toHaveCount(0);
    await page.goBack();
    await expect(page).toHaveURL(/\/accounts/);
    await expect(page.getByRole("dialog")).toHaveCount(0);
    return duration;
  });
});

test("action:transaction-filter", async ({ browser, baseURL }, info) =>
  runSamples({ browser, baseURL }, info, "action:transaction-filter", async (page) => {
    await navigate(page, routes[1]);
    await page
      .getByRole("button", { name: /filter/i })
      .first()
      .click();
    await page.locator("#filter-account-select").selectOption("acc-1");
    const apply = page.getByRole("button", { name: "Apply", exact: true });
    const duration = await action(
      page,
      apply,
      () => apply.click(),
      'location.search.includes("accountId=acc-1") && !document.querySelector("#filter-account-select") && window.__pending === 0',
    );
    await expect(page).toHaveURL(/accountId=acc-1/);
    return duration;
  }));

test("action:profile-save", async ({ browser, baseURL }, info) =>
  runSamples({ browser, baseURL }, info, "action:profile-save", async (page) => {
    await navigate(
      page,
      routes.find((s) => s.id === "profile"),
    );
    await page.getByLabel(/Display name/i).fill("Browser Updated");
    const save = page.getByRole("button", { name: /Save profile/i }).last();
    return action(
      page,
      save,
      () => save.click(),
      'document.body.innerText.includes("Profile updated") && window.__pending === 0',
    );
  }));

test("action:settings-language", async ({ browser, baseURL }, info) =>
  runSamples({ browser, baseURL }, info, "action:settings-language", async (page) => {
    await navigate(
      page,
      routes.find((s) => s.id === "settings"),
    );
    await page.getByRole("button", { name: /Language/i }).click();
    const choice = page.getByRole("button", { name: "Tiếng Việt", exact: true });
    const duration = await action(
      page,
      choice,
      () => choice.click(),
      'localStorage.getItem("lang") === "vi" && document.body.innerText.includes("Ngôn ngữ")',
    );
    return duration;
  }));

test("action:backup-history", async ({ browser, baseURL }, info) =>
  runSamples({ browser, baseURL }, info, "action:backup-history", async (page) => {
    await navigate(
      page,
      routes.find((s) => s.id === "backup"),
    );
    const button = page.getByRole("button", { name: "Lịch sử phục hồi", exact: true });
    return action(
      page,
      button,
      () => button.click(),
      'document.body.innerText.includes("Chưa có phiên phục hồi") && window.__pending === 0',
    );
  }));

test("action:export-poll-complete", async ({ browser, baseURL }, info) =>
  runSamples({ browser, baseURL }, info, "action:export-poll-complete", async (page, context) => {
    await navigate(
      page,
      routes.find((s) => s.id === "export"),
    );
    const button = page.getByRole("button", { name: "Bắt đầu xuất dữ liệu", exact: true });
    const duration = await action(
      page,
      button,
      () => button.click(),
      'document.body.innerText.includes("File đã sẵn sàng để tải xuống!") && window.__pending === 0',
    );
    const count = async () =>
      (await (await context.request.get("http://127.0.0.1:4310/__fixture/requests")).json()).filter((r) =>
        /\/export\/jobs\//.test(r.path),
      ).length;
    const completed = await count();
    await page.waitForTimeout(2200);
    expect(await count(), "polling must stop after completion").toBe(completed);
    return duration;
  }));

test("action:accounts-new-dialog", async ({ browser, baseURL }, info) =>
  runSamples({ browser, baseURL }, info, "action:accounts-new-dialog", async (page) => {
    await navigate(
      page,
      routes.find((s) => s.id === "accounts"),
    );
    const button = page.getByRole("button", { name: /Add new account/i });
    return action(page, button, () => button.click(), '!!document.querySelector("[role=dialog] input")');
  }));

test("action:receipt-filter", async ({ browser, baseURL }, info) =>
  runSamples({ browser, baseURL }, info, "action:receipt-filter", async (page) => {
    await navigate(
      page,
      routes.find((s) => s.id === "receipt-inbox"),
    );
    const button = page.getByRole("button", { name: /Đã ghi/ });
    return action(
      page,
      button,
      () => button.click(),
      '!document.querySelector("[data-testid=receipt-card-r-1]") && window.__pending === 0',
    );
  }));

test("action:csv-upload-to-mapping", async ({ browser, baseURL }, info) =>
  runSamples({ browser, baseURL }, info, "action:csv-upload-to-mapping", async (page) => {
    await navigate(
      page,
      routes.find((s) => s.id === "csv-import"),
    );
    // Scope to the mounted shell: streamed Suspense markup can temporarily
    // contain another hidden copy of the file input outside the active shell.
    const file = page.getByTestId("app-shell").locator('input[type="file"]');
    const duration = await action(
      page,
      file,
      () =>
        file.setInputFiles({
          name: "fixture.csv",
          mimeType: "text/csv",
          buffer: Buffer.from(
            "Date & Time,Amount Outgoing (Yen),Amount Incoming (Yen),Transaction Type,Business Name,Method,Transaction ID\n2026/10/01 09:00:00,1500,-,Payment,Cafe,PayPay Balance,TX_1\n",
          ),
        }),
      'document.body.innerText.includes("Cấu hình nhập PayPay CSV") && window.__pending === 0',
      "change",
    );
    await page.getByRole("button", { name: "Chọn file khác", exact: true }).click();
    await expect(page.getByTestId("app-shell").locator('input[type="file"]')).toBeAttached();
    return duration;
  }));

test("action:pdf-preview", async ({ browser, baseURL }, info) =>
  runSamples({ browser, baseURL }, info, "action:pdf-preview", async (page) => {
    await navigate(
      page,
      routes.find((s) => s.id === "pdf-start"),
    );
    await page.getByLabel("Choose PDF statement").setInputFiles({
      name: "fixture.pdf",
      mimeType: "application/pdf",
      buffer: Buffer.from("%PDF-1.4\nfixture\n%%EOF"),
    });
    const button = page.getByRole("button", { name: "Create preview", exact: true });
    return action(
      page,
      button,
      () => button.click(),
      'document.body.innerText.includes("Train") && window.__pending === 0',
    );
  }));

test("action:budget-edit-draft", async ({ browser, baseURL }, info) =>
  runSamples({ browser, baseURL }, info, "action:budget-edit-draft", async (page) => {
    await navigate(
      page,
      routes.find((s) => s.id === "budgets"),
    );
    const input = page.getByTestId("budget-input-cat-2");
    return action(
      page,
      input,
      () => input.fill("4000"),
      'document.querySelector("[data-testid=budget-input-cat-2]").value.replaceAll(",", "") === "4000"',
      "input",
    );
  }));

test("action:mufg-rule-dialog", async ({ browser, baseURL }, info) =>
  runSamples({ browser, baseURL }, info, "action:mufg-rule-dialog", async (page) => {
    await navigate(
      page,
      routes.find((s) => s.id === "mufg-rules"),
    );
    const button = page.getByRole("button", { name: "ルールを追加", exact: true });
    return action(page, button, () => button.click(), '!!document.querySelector("#mufg-new-rule-name")');
  }));

test("action:calendar-month", async ({ browser, baseURL }, info) =>
  runSamples({ browser, baseURL }, info, "action:calendar-month", async (page) => {
    await navigate(
      page,
      routes.find((s) => s.id === "calendar"),
    );
    if (process.env.BROWSER_CALENDAR_MONTH) {
      const setupMonth = process.env.BROWSER_CALENDAR_MONTH;
      expect(setupMonth).toMatch(/^\d{4}-(0[1-9]|1[0-2])$/);
      // Set up the controlled month input after hydration. Changing browser Date
      // before SSR hydration would manufacture a server/client date mismatch.
      const response = page.waitForResponse(
        (r) => r.url().includes(`/reports/calendar-month?month=${setupMonth}`) && r.ok(),
      );
      await page.locator('input[type="month"]').fill(setupMonth, { force: true });
      await (await response).finished();
      await ready(
        page,
        routes.find((s) => s.id === "calendar"),
      );
    }
    const { currentLabel, targetLabel, targetKey } = await page.evaluate(() => {
      const [year, month] = document.querySelector('input[type="month"]').value.split("-").map(Number);
      // Choose another month within the visible popup's year, including January.
      const target = month === 1 ? 2 : month - 1;
      const format = (m, options) =>
        new Intl.DateTimeFormat("en-US", { ...options, timeZone: "UTC" }).format(
          new Date(Date.UTC(year, m - 1, 1)),
        );
      return {
        currentLabel: format(month, { month: "long", year: "numeric" }),
        targetLabel: format(target, { month: "short" }),
        targetKey: `${year}-${String(target).padStart(2, "0")}`,
      };
    });
    await page.getByRole("button", { name: currentLabel, exact: true }).click();
    const month = page.getByRole("button", { name: targetLabel, exact: true });
    return action(
      page,
      month,
      () => month.click(),
      `document.querySelector("input[type=month]")?.value === ${JSON.stringify(targetKey)} && !!document.querySelector("[data-ui=calendar-month-grid]") && window.__pending === 0`,
    );
  }));
