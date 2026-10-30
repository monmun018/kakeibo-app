import { test } from "node:test";
import assert from "node:assert/strict";
import { metricKeys, validateDeepData } from "./deep-data.mjs";

function complete() {
  const samples = [];
  const profiles = [];
  for (const version of ["before", "after"]) {
    for (let round = 0; round < 10; round++)
      samples.push({
        ...Object.fromEntries(metricKeys.map((k) => [k, 1])),
        version,
        screen: "accounts",
        round,
        errors: [],
        consoleErrors: [],
        httpErrors: [],
      });
    for (let round = 0; round < 3; round++)
      profiles.push({ version, screen: "accounts", round, prefix: `accounts-${version}-${round}` });
  }
  return {
    pairs: 10,
    screens: [{ id: "accounts" }],
    samples,
    profiles,
    storageProbes: [{ version: "before" }, { version: "after" }],
  };
}

test("accepts complete paired data even when samples arrive in a different order", () => {
  const data = complete();
  data.samples.reverse();
  assert.doesNotThrow(() => validateDeepData(data));
});
test("rejects an interrupted run with a missing measurement", () => {
  const data = complete();
  data.samples.pop();
  assert.throws(() => validateDeepData(data), /Incomplete timing/);
});
test("rejects duplicate rounds instead of pairing unrelated samples by index", () => {
  const data = complete();
  data.samples[1].round = 0;
  assert.throws(() => validateDeepData(data), /Duplicate timing round/);
});
test("rejects nonfinite required metrics", () => {
  const data = complete();
  data.samples[0].readyMs = NaN;
  assert.throws(() => validateDeepData(data), /Invalid readyMs/);
});
test("rejects incomplete diagnostic collection", () => {
  const data = complete();
  data.profiles.pop();
  assert.throws(() => validateDeepData(data), /Incomplete diagnostic/);
});
test("rejects a run that stopped before both storage probes", () => {
  const data = complete();
  data.storageProbes.pop();
  assert.throws(() => validateDeepData(data), /Incomplete storage/);
});
