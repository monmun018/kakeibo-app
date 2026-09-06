import { beforeEach, describe, expect, it } from "vitest";
import { applyThemeToDocument, loadAppSettings, saveAppSettings } from "../lib/app-settings";

describe("app-settings", () => {
  beforeEach(() => {
    localStorage.clear();
    document.documentElement.classList.remove("dark");
  });

  it("normalizes legacy dark theme in localStorage to light mode", () => {
    localStorage.setItem("appSettings:v1", JSON.stringify({ preferredCurrency: "USD", theme: "dark" }));
    const settings = loadAppSettings();
    expect(settings.theme).toBe("light");
    expect(settings.preferredCurrency).toBe("USD");
  });

  it("removes dark class from document element", () => {
    document.documentElement.classList.add("dark");
    expect(document.documentElement.classList.contains("dark")).toBe(true);

    applyThemeToDocument();
    expect(document.documentElement.classList.contains("dark")).toBe(false);
  });

  it("saves and loads settings with default light theme", () => {
    saveAppSettings({ preferredCurrency: "JPY", theme: "light" });
    const settings = loadAppSettings();
    expect(settings.preferredCurrency).toBe("JPY");
    expect(settings.theme).toBe("light");
  });
});
