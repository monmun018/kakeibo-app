import { chromium } from "playwright";
import fs from "node:fs";
const browser = await chromium.launch();
try {
  const page = await browser.newPage();
  const data = await page.evaluate(() => {
    const variants = ["en-US", "ja-JP", "vi-VN"].flatMap((locale) =>
      ["JPY", "USD", "VND"].map((currency) => ({
        locale,
        options: { style: "currency", currency, signDisplay: "auto" },
      })),
    );
    function run(cached) {
      const map = new Map();
      const values = [];
      const start = performance.now();
      for (let i = 0; i < 1000; i++) {
        const { locale, options } = variants[i % variants.length];
        const key = JSON.stringify([locale, options]);
        let formatter = cached ? map.get(key) : null;
        if (!formatter) {
          formatter = new Intl.NumberFormat(locale, options);
          if (cached) map.set(key, formatter);
        }
        values.push(formatter.format((i - 500) * 1.25));
      }
      return { durationMs: performance.now() - start, values };
    }
    const samples = [];
    for (let round = -5; round < 30; round++) {
      const results = {};
      for (const mode of round % 2 ? [true, false] : [false, true])
        results[mode ? "cached" : "uncached"] = run(mode);
      if (JSON.stringify(results.cached.values) !== JSON.stringify(results.uncached.values))
        throw new Error("Formatting output changed");
      if (round >= 0)
        samples.push({ uncachedMs: results.uncached.durationMs, cachedMs: results.cached.durationMs });
    }
    return { samples, n: 30, warmups: 5, formatsPerSample: 1000, variants: 9, outputsIdentical: true };
  });
  data.browser = browser.version();
  fs.writeFileSync("artifacts/deep-profile/money-intl-microbench.json", JSON.stringify(data, null, 2));
  const median = (xs) => [...xs].sort((a, b) => a - b)[Math.floor(xs.length / 2)];
  console.log({
    uncachedMedianMs: median(data.samples.map((x) => x.uncachedMs)),
    cachedMedianMs: median(data.samples.map((x) => x.cachedMs)),
    outputsIdentical: data.outputsIdentical,
  });
} finally {
  await browser.close();
}
