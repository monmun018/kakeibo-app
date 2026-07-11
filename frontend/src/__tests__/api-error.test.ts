import { describe, expect, it, vi } from "vitest";
import { apiRequestError, localizedFetch, parseApiError, presentApiError } from "../lib/api-error";
import { translate } from "../components/i18n-provider";

const messages: Record<string, string> = {
  "apiErrors.codes.VALIDATION_ERROR.title": "Some information needs attention",
  "apiErrors.codes.VALIDATION_ERROR.description": "Correct the indicated fields and try again.",
  "apiErrors.codes.INTERNAL_ERROR.title": "The request could not be processed",
  "apiErrors.codes.INTERNAL_ERROR.description": "Your data was not changed. Please try again later.",
  "apiErrors.codes.NETWORK_ERROR.title": "Cannot connect to the system",
  "apiErrors.codes.NETWORK_ERROR.description": "Check your connection and try again.",
  "apiErrors.fields.amount": "Amount",
  "apiErrors.fields.accountId": "Account",
  "apiErrors.fields.unknown": "Field",
  "apiErrors.validation.required": "This field is required.",
  "apiErrors.validation.positive": "Must be greater than zero.",
  "apiErrors.validation.invalid": "The value is invalid.",
  "apiErrors.fallback.title": "Unable to complete the request",
  "apiErrors.fallback.description": "Please try again later.",
};
const t = (key: string) => messages[key] ?? key;

describe("API error presentation", () => {
  it("points users to invalid fields instead of exposing a technical code", () => {
    const result = presentApiError({
      error: {
        code: "VALIDATION_ERROR",
        message: "Validation failed",
        details: {
          fields: {
            amount: { messageKey: "apiErrors.validation.positive" },
            accountId: { messageKey: "apiErrors.validation.required" },
          },
        },
      },
    }, t);

    expect(result.title).toBe("Some information needs attention");
    expect(result.description).toContain("Amount: Must be greater than zero.");
    expect(result.description).toContain("Account: This field is required.");
    expect(result.description).not.toContain("VALIDATION_ERROR");
  });

  it("provides a recovery hint for server failures while preserving the support code", () => {
    const error = apiRequestError({ error: { code: "INTERNAL_ERROR", message: "Internal server error" } }, t);

    expect(error.message).toContain("Please try again later");
    expect(error.code).toBe("INTERNAL_ERROR");
  });

  it("distinguishes fetch failures from HTTP responses without a JSON body", async () => {
    vi.spyOn(globalThis, "fetch").mockRejectedValueOnce(new TypeError("Failed to fetch"));

    await expect(localizedFetch(t, "/api/accounts")).rejects.toMatchObject({ code: "NETWORK_ERROR" });
    expect(parseApiError(null).code).toBe("UNKNOWN");
  });

  it("resolves error keys in every supported locale", () => {
    expect(translate("en", "apiErrors.fields.amount")).toBe("Amount");
    expect(translate("ja", "apiErrors.fields.amount")).toBe("金額");
    expect(translate("vi", "apiErrors.fields.amount")).toBe("Số tiền");
  });

  it("has localized labels for every validated API field", () => {
    const fields = [
      "accountId", "amount", "baseCurrency", "categoryId", "color", "commandKey", "contentType",
      "currency", "email", "expectedDraftVersion", "expectedVersion", "fileName", "icon", "idToken",
      "locale", "merchantName", "month", "name", "newPassword", "note", "noteTemplate", "password",
      "previewId", "refreshToken", "sizeBytes", "targetBalance", "token", "txnDate", "type",
    ];

    for (const locale of ["en", "ja", "vi"] as const) {
      for (const field of fields) {
        const key = `apiErrors.fields.${field}`;
        expect(translate(locale, key), `${locale} is missing ${field}`).not.toBe(key);
      }
    }
  });
});
