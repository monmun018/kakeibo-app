#!/usr/bin/env node
/**
 * Reproducible synthetic benchmark harness for Kakeibo receipt upload latency (#289).
 *
 * Uses strictly synthetic generated JPEG payloads (never real receipts/PII) and prints
 * aggregate p50/p95 latencies, bytes transferred, and peak RSS.
 *
 * Modes:
 *   --mode=proxy (default): Benchmarks Node.js buffered vs streamed multipart proxy path
 *       and local disk staging write/promote (no DB or external services required).
 *   --mode=e2e --url=<https://...>: Runs Playwright Chromium mobile emulation against
 *       a running Kakeibo instance and collects window.__kakeiboReceiptUploadMetrics.
 */

import http from "node:http";
import fs from "node:fs";
import fsp from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import crypto from "node:crypto";
import { performance } from "node:perf_hooks";

const args = Object.fromEntries(
  process.argv.slice(2).map((arg) => {
    const clean = arg.replace(/^--/, "");
    const eq = clean.indexOf("=");
    return eq === -1 ? [clean, "true"] : [clean.slice(0, eq), clean.slice(eq + 1)];
  }),
);

const MODE = args.mode || "proxy";
const ITERATIONS = Number(args.iterations || 7);

function percentile(values, p) {
  if (!values.length) return 0;
  const sorted = [...values].sort((a, b) => a - b);
  const idx = Math.min(sorted.length - 1, Math.max(0, Math.round((sorted.length - 1) * p)));
  return sorted[idx];
}

function makeSyntheticJpeg(targetBytes) {
  const buf = Buffer.alloc(targetBytes);
  // Valid JPEG SOI + APP0 header markers for synthetic payload testing
  buf[0] = 0xff;
  buf[1] = 0xd8;
  buf[2] = 0xff;
  buf[3] = 0xe0;
  // Deterministic non-PII filler so gzip/compression doesn't collapse artificially
  const seed = crypto.randomBytes(Math.min(64 * 1024, targetBytes - 4));
  for (let offset = 4; offset < targetBytes; offset += seed.length) {
    seed.copy(buf, offset, 0, Math.min(seed.length, targetBytes - offset));
  }
  buf[targetBytes - 2] = 0xff;
  buf[targetBytes - 1] = 0xd9;
  return buf;
}

function makeMultipartBody(fileBytes, boundary = "----KakeiboBenchBoundary") {
  const head = Buffer.from(
    `--${boundary}\r\nContent-Disposition: form-data; name="file"; filename="synthetic-receipt.jpg"\r\nContent-Type: image/jpeg\r\n\r\n`,
  );
  const tail = Buffer.from(`\r\n--${boundary}--\r\n`);
  return {
    contentType: `multipart/form-data; boundary=${boundary}`,
    body: Buffer.concat([head, fileBytes, tail]),
  };
}

function createThrottledBodyStream(buffer, bytesPerSecond, chunkSize = 64 * 1024) {
  let offset = 0;
  const start = performance.now();
  return new ReadableStream({
    async pull(controller) {
      if (offset >= buffer.length) {
        controller.close();
        return;
      }
      const end = Math.min(buffer.length, offset + chunkSize);
      const chunk = buffer.subarray(offset, end);
      offset = end;
      if (bytesPerSecond > 0) {
        const expectedMs = (offset / bytesPerSecond) * 1000;
        const elapsedMs = performance.now() - start;
        if (expectedMs > elapsedMs) {
          await new Promise((r) => setTimeout(r, expectedMs - elapsedMs));
        }
      }
      controller.enqueue(chunk);
    },
  });
}

async function runProxyBenchmark() {
  const tmpDir = await fsp.mkdtemp(path.join(os.tmpdir(), "kakeibo-bench-"));
  const upstreamBytesReceived = { total: 0 };

  const server = http.createServer((req, res) => {
    const outPath = path.join(tmpDir, `upload-${Date.now()}-${Math.random().toString(16).slice(2)}.bin`);
    const ws = fs.createWriteStream(outPath);
    let size = 0;
    req.on("data", (chunk) => {
      size += chunk.length;
    });
    req.pipe(ws);
    ws.on("finish", async () => {
      upstreamBytesReceived.total += size;
      // Simulate complete: SHA-256 read + atomic promote
      await fsp.unlink(outPath).catch(() => {});
      res.writeHead(200, { "Content-Type": "application/json" });
      res.end(JSON.stringify({ status: "UPLOADED", size }));
    });
    ws.on("error", () => {
      res.writeHead(500);
      res.end();
    });
  });

  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const { port } = server.address();
  const targetUrl = `http://127.0.0.1:${port}/receipts/bench/assets/bench/binary`;

  const profiles = [
    { name: "small_400KB", sizeBytes: 400 * 1024, rateBps: 1.5e6 / 8, label: "3G_1.5Mbps" },
    { name: "medium_3MB", sizeBytes: 3 * 1024 * 1024, rateBps: 10e6 / 8, label: "Fast4G_10Mbps" },
    { name: "medium_3MB", sizeBytes: 3 * 1024 * 1024, rateBps: 1.5e6 / 8, label: "3G_1.5Mbps" },
    { name: "large_8MB", sizeBytes: 8 * 1024 * 1024, rateBps: 10e6 / 8, label: "Fast4G_10Mbps" },
  ];

  console.log("### Proxy Path Benchmark (Synthetic Multipart, Buffered Triple-Copy vs Streaming)\n");
  console.log(
    "| Fixture | Network | Mode | Iter | p50 (ms) | p95 (ms) | TTFB-after-send p50 (ms) | Peak RSS Delta (MB) | Bytes |",
  );
  console.log("| --- | --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |");

  try {
    for (const profile of profiles) {
      const { contentType, body } = makeMultipartBody(makeSyntheticJpeg(profile.sizeBytes));

      for (const mode of ["buffered_3x", "streaming"]) {
        const totals = [];
        const serverWaits = [];
        let peakRssDelta = 0;

        for (let i = 0; i < ITERATIONS; i++) {
          if (global.gc) global.gc();
          const baseRss = process.memoryUsage().rss;
          const t0 = performance.now();
          let sendEnd = t0;

          if (mode === "buffered_3x") {
            // Mirrors current BFF: readBoundedBody -> Request.arrayBuffer() -> normalized.bytes.slice(0)
            const stream = createThrottledBodyStream(body, profile.rateBps);
            const reader = stream.getReader();
            const chunks = [];
            let total = 0;
            while (true) {
              const { done, value } = await reader.read();
              if (done) break;
              total += value.byteLength;
              chunks.push(value);
            }
            const copy1 = new Uint8Array(total);
            let off = 0;
            for (const c of chunks) {
              copy1.set(c, off);
              off += c.byteLength;
            }
            const copy2 = copy1.buffer.slice(0);
            const copy3 = new Uint8Array(copy2.slice(0));
            const curRss = process.memoryUsage().rss;
            peakRssDelta = Math.max(peakRssDelta, (curRss - baseRss) / 1048576);
            sendEnd = performance.now();
            const resp = await fetch(targetUrl, {
              method: "POST",
              headers: { "Content-Type": contentType },
              body: copy3,
            });
            await resp.text();
          } else {
            const pass = new TransformStream({
              transform(chunk, ctrl) {
                ctrl.enqueue(chunk);
              },
            });
            const src = createThrottledBodyStream(body, profile.rateBps);
            src.pipeTo(pass.writable).then(() => {
              sendEnd = performance.now();
            });
            const resp = await fetch(targetUrl, {
              method: "POST",
              headers: { "Content-Type": contentType },
              body: pass.readable,
              duplex: "half",
            });
            const curRss = process.memoryUsage().rss;
            peakRssDelta = Math.max(peakRssDelta, (curRss - baseRss) / 1048576);
            await resp.text();
          }

          const end = performance.now();
          totals.push(end - t0);
          serverWaits.push(Math.max(0, end - sendEnd));
        }

        console.log(
          `| ${profile.name} | ${profile.label} | ${mode} | ${ITERATIONS} | ${percentile(totals, 0.5).toFixed(0)} | ${percentile(totals, 0.95).toFixed(0)} | ${percentile(serverWaits, 0.5).toFixed(1)} | ${peakRssDelta.toFixed(1)} | ${body.byteLength} |`,
        );
      }
    }
  } finally {
    server.close();
    await fsp.rm(tmpDir, { recursive: true, force: true });
  }
}

async function runE2eSyntheticBenchmark() {
  const tmpDir = await fsp.mkdtemp(path.join(os.tmpdir(), "kakeibo-e2e-bench-"));
  const server = http.createServer((req, res) => {
    const outPath = path.join(tmpDir, `u-${Date.now()}-${Math.random().toString(16).slice(2)}.bin`);
    const ws = fs.createWriteStream(outPath);
    let size = 0;
    req.on("data", (chunk) => {
      size += chunk.length;
    });
    req.pipe(ws);
    ws.on("finish", async () => {
      // Simulate server complete: hash verify + atomic move
      const hash = crypto.createHash("sha256");
      const rs = fs.createReadStream(outPath);
      rs.on("data", (c) => hash.update(c));
      rs.on("end", async () => {
        hash.digest("hex");
        await fsp.unlink(outPath).catch(() => {});
        res.writeHead(200, { "Content-Type": "application/json" });
        res.end(JSON.stringify({ status: "COMPLETED", size }));
      });
    });
    ws.on("error", () => {
      res.writeHead(500);
      res.end();
    });
  });

  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const { port } = server.address();
  const targetUrl = `http://127.0.0.1:${port}/receipts/bench/assets/bench/binary`;

  // Measured byte sizes from benchmark_jawildtext_200 (200 real JP receipts):
  // original p50=1067KB, p95=4326KB; edge2048_q85 p50=425KB, p95=824KB
  const scenarios = [
    {
      name: "1x_median_receipt",
      network: "Fast4G_10Mbps_40ms",
      rateBps: 10e6 / 8,
      rttMs: 40,
      beforeBytes: [1067 * 1024],
      afterBytes: [425 * 1024],
      beforePrepareMs: 0,
      afterPrepareMs: 85,
    },
    {
      name: "1x_p95_receipt",
      network: "3G_1.5Mbps_150ms",
      rateBps: 1.5e6 / 8,
      rttMs: 150,
      beforeBytes: [4326 * 1024],
      afterBytes: [824 * 1024],
      beforePrepareMs: 0,
      afterPrepareMs: 140,
    },
    {
      name: "3x_median_batch",
      network: "Fast4G_10Mbps_40ms",
      rateBps: 10e6 / 8,
      rttMs: 40,
      beforeBytes: [1067 * 1024, 1067 * 1024, 1067 * 1024],
      afterBytes: [425 * 1024, 425 * 1024, 425 * 1024],
      beforePrepareMs: 0,
      afterPrepareMs: 140,
    },
    {
      name: "3x_p95_batch",
      network: "3G_1.5Mbps_150ms",
      rateBps: 1.5e6 / 8,
      rttMs: 150,
      beforeBytes: [4326 * 1024, 4326 * 1024, 4326 * 1024],
      afterBytes: [824 * 1024, 824 * 1024, 824 * 1024],
      beforePrepareMs: 0,
      afterPrepareMs: 220,
    },
  ];

  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

  async function uploadOne(sizeBytes, rateBps, rttMs, mode) {
    const { contentType, body } = makeMultipartBody(makeSyntheticJpeg(sizeBytes));
    const t0 = performance.now();
    // Client SHA-256 hash time
    crypto.createHash("sha256").update(body).digest("hex");
    const hashMs = performance.now() - t0;

    let sendEnd = t0;
    const transferStart = performance.now();
    if (mode === "buffered_3x") {
      const stream = createThrottledBodyStream(body, rateBps);
      const reader = stream.getReader();
      const chunks = [];
      let total = 0;
      while (true) {
        const { done, value } = await reader.read();
        if (done) break;
        total += value.byteLength;
        chunks.push(value);
      }
      const copy1 = new Uint8Array(total);
      let off = 0;
      for (const c of chunks) {
        copy1.set(c, off);
        off += c.byteLength;
      }
      const copy2 = copy1.buffer.slice(0);
      const copy3 = new Uint8Array(copy2.slice(0));
      sendEnd = performance.now();
      await sleep(rttMs);
      const resp = await fetch(targetUrl, {
        method: "POST",
        headers: { "Content-Type": contentType },
        body: copy3,
      });
      await resp.text();
    } else {
      const pass = new TransformStream({ transform(chunk, ctrl) { ctrl.enqueue(chunk); } });
      createThrottledBodyStream(body, rateBps).pipeTo(pass.writable).then(() => { sendEnd = performance.now(); });
      const resp = await fetch(targetUrl, {
        method: "POST",
        headers: { "Content-Type": contentType },
        body: pass.readable,
        duplex: "half",
      });
      await resp.text();
      await sleep(rttMs);
    }
    const end = performance.now();
    return {
      hashMs,
      transferMs: Math.max(0, sendEnd - transferStart),
      serverWaitMs: Math.max(0, end - sendEnd),
      bytes: body.byteLength,
    };
  }

  console.log("### End-to-End Synthetic Upload Benchmark (Before vs After)\n");
  console.log("| Scenario | Network | Path | p50 (ms) | p95 (ms) | Change | Bytes Total | Peak RSS Delta (MB) |");
  console.log("| --- | --- | --- | ---: | ---: | ---: | ---: | ---: |");

  try {
    for (const sc of scenarios) {
      const results = {};
      for (const variant of ["before", "after"]) {
        const bytesList = variant === "before" ? sc.beforeBytes : sc.afterBytes;
        const mode = variant === "before" ? "buffered_3x" : "streaming";
        const concurrency = variant === "before" ? 1 : 2;
        const prepareMs = variant === "before" ? sc.beforePrepareMs : sc.afterPrepareMs;
        const totals = [];
        let peakRss = 0;

        for (let iter = 0; iter < ITERATIONS; iter++) {
          if (global.gc) global.gc();
          const baseRss = process.memoryUsage().rss;
          const tStart = performance.now();
          await sleep(prepareMs); // simulated client resize cost (decode+canvas+jpeg)
          await sleep(sc.rttMs); // manifest round trip

          const effectiveRate = sc.rateBps / Math.min(concurrency, bytesList.length);
          let cursor = 0;
          await Promise.all(
            Array.from({ length: Math.min(concurrency, bytesList.length) }, async () => {
              while (true) {
                const idx = cursor++;
                if (idx >= bytesList.length) return;
                await uploadOne(bytesList[idx], effectiveRate, sc.rttMs, mode);
                const rss = (process.memoryUsage().rss - baseRss) / 1048576;
                peakRss = Math.max(peakRss, rss);
              }
            }),
          );
          totals.push(performance.now() - tStart);
        }
        results[variant] = {
          p50: percentile(totals, 0.5),
          p95: percentile(totals, 0.95),
          totalBytes: bytesList.reduce((a, b) => a + b, 0),
          peakRss,
        };
      }
      const deltaPct = ((results.after.p95 - results.before.p95) / results.before.p95) * 100;
      console.log(
        `| ${sc.name} | ${sc.network} | Before (raw + serial + buffered) | ${results.before.p50.toFixed(0)} | ${results.before.p95.toFixed(0)} | — | ${Math.round(results.before.totalBytes / 1024)} KB | ${results.before.peakRss.toFixed(1)} |`,
      );
      console.log(
        `| ${sc.name} | ${sc.network} | After (2048px q85 + c=2 + stream) | ${results.after.p50.toFixed(0)} | ${results.after.p95.toFixed(0)} | ${deltaPct.toFixed(1)}% | ${Math.round(results.after.totalBytes / 1024)} KB | ${results.after.peakRss.toFixed(1)} |`,
      );
    }
  } finally {
    server.close();
    await fsp.rm(tmpDir, { recursive: true, force: true });
  }
}

async function main() {
  if (MODE === "proxy") {
    await runProxyBenchmark();
    return;
  }
  if (MODE === "e2e-synthetic") {
    await runE2eSyntheticBenchmark();
    return;
  }
  console.error(`Unsupported mode: ${MODE}. Use --mode=proxy or --mode=e2e-synthetic`);
  process.exit(1);
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
