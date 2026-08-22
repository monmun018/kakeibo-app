import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { navigateToAuthenticatedApp, navigateToLogin } from "../lib/bff-navigation";

describe("bff navigation", () => {
  const replace = vi.fn();

  beforeEach(() => {
    replace.mockReset();
    vi.stubGlobal("window", { location: { replace } });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("hard-replaces the document after authentication", () => {
    navigateToAuthenticatedApp();

    expect(replace).toHaveBeenCalledWith("/transactions/new");
  });

  it("hard-replaces the document after logout", () => {
    navigateToLogin();

    expect(replace).toHaveBeenCalledWith("/");
  });
});
