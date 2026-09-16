import { describe, expect, it } from "vitest";
import { monthKey, parseDateKey, shiftDateKey, toDateInputValue, toDateKey } from "../lib/date-utils";

describe("date utilities", () => {
  it("round-trips a date-only key without applying UTC conversion", () => {
    const date = parseDateKey("2026-08-21");

    expect(toDateKey(date)).toBe("2026-08-21");
  });

  it("formats date inputs from local calendar fields", () => {
    expect(toDateInputValue(new Date(2026, 7, 21))).toBe("2026-08-21");
  });

  it("shifts date-only keys across month boundaries", () => {
    expect(shiftDateKey("2026-08-01", -1)).toBe("2026-07-31");
    expect(shiftDateKey("2026-07-31", 1)).toBe("2026-08-01");
  });

  it("returns a stable month key", () => {
    expect(monthKey(new Date(2026, 7, 21))).toBe("2026-08");
  });
});
