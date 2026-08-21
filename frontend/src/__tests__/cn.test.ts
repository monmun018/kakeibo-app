import { describe, expect, it } from "vitest";
import { cn } from "../lib/cn";

describe("cn", () => {
  it("merges conflicting Tailwind utilities while preserving conditional classes", () => {
    expect(cn("px-2", false, "text-sm", "px-4")).toBe("text-sm px-4");
  });
});
