import { describe, expect, it } from "vitest";
import { translations } from "../i18n/translations";
import { mailImportErrorMessage } from "../features/mail-import/api";

describe("Mail import API error presentation", () => {
  it("uses the shared localized error contract instead of a server message or code", () => {
    const message = mailImportErrorMessage(
      { code: "CONFLICT", message: "Changed elsewhere" },
      (key, params) => {
        const segments = key.split(".");
        let value: unknown = translations.en;
        for (const segment of segments) value = (value as Record<string, unknown>)[segment];
        return typeof value === "string"
          ? value.replace(/\{(\w+)\}/g, (_, name) => String(params?.[name] ?? ""))
          : key;
      },
      "mailImport.errors.candidate",
    );
    expect(message).toContain("The data has changed");
    expect(message).not.toContain("Changed elsewhere");
    expect(message).not.toContain("CONFLICT");
  });
});
