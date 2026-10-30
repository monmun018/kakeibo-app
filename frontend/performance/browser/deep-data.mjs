import assert from "node:assert/strict";

export const metricKeys = [
  "readyMs",
  "ttfbMs",
  "documentEndMs",
  "fcpMs",
  "ScriptDurationMs",
  "TaskDurationMs",
  "LayoutDurationMs",
  "RecalcStyleDurationMs",
  "firstApiStartMs",
  "lastApiEndMs",
  "jsEncodedBytes",
  "jsDecodedBytes",
  "jsCount",
  "apiCount",
  "longTaskMs",
];

// A failed/interrupted collector saves raw.json for diagnosis. Never turn that
// partial file into a successful comparison with missing pairs or null deltas.
export function validateDeepData(data) {
  assert(Number.isInteger(data.pairs) && data.pairs >= 10, "Expected at least 10 pairs");
  assert(Array.isArray(data.screens) && data.screens.length > 0, "Missing screens");
  const screens = new Set(data.screens.map((s) => s.id));
  assert.equal(screens.size, data.screens.length, "Duplicate screen IDs");
  assert.equal(data.samples?.length, data.pairs * screens.size * 2, "Incomplete timing samples");
  const seen = new Set();
  for (const sample of data.samples) {
    assert(
      ["before", "after"].includes(sample.version) && screens.has(sample.screen),
      "Unknown sample group",
    );
    assert(
      Number.isInteger(sample.round) && sample.round >= 0 && sample.round < data.pairs,
      "Invalid sample round",
    );
    const key = `${sample.screen}|${sample.version}|${sample.round}`;
    assert(!seen.has(key), "Duplicate timing round");
    seen.add(key);
    for (const metric of metricKeys) {
      if (metric === "fcpMs" && sample[metric] === null) continue;
      assert(Number.isFinite(sample[metric]) && sample[metric] >= 0, `Invalid ${metric}`);
    }
    for (const field of ["errors", "consoleErrors", "httpErrors"])
      assert.deepEqual(sample[field], [], `Sample has ${field}`);
  }
  assert.equal(data.profiles?.length, screens.size * 2 * 3, "Incomplete diagnostic profiles");
  const profileKeys = new Set();
  for (const profile of data.profiles) {
    assert(
      ["before", "after"].includes(profile.version) && screens.has(profile.screen),
      "Unknown profile group",
    );
    assert(
      Number.isInteger(profile.round) && profile.round >= 0 && profile.round < 3,
      "Invalid profile round",
    );
    const key = `${profile.screen}|${profile.version}|${profile.round}`;
    assert(!profileKeys.has(key), "Duplicate profile round");
    profileKeys.add(key);
    assert(
      typeof profile.prefix === "string" && profile.prefix.length > 0,
      "Missing profile artifact prefix",
    );
  }
  assert.equal(data.storageProbes?.length, 2, "Incomplete storage probes");
  assert.deepEqual(
    data.storageProbes.map((p) => p.version).sort(),
    ["after", "before"],
    "Missing storage probe version",
  );
}
