import { describe, expect, it, vi } from "vitest";
import { apiRequestError, localizedFetch, parseApiError, presentApiError } from "../lib/api-error";
import { translate } from "../components/i18n-provider";
import { BffRequestError } from "../lib/bff-request";

const messages: Record<string, string> = {
  "apiErrors.codes.VALIDATION_ERROR.title": "Some information needs attention",
  "apiErrors.codes.VALIDATION_ERROR.description": "Correct the indicated fields and try again.",
  "apiErrors.codes.BAD_REQUEST.title": "Some information is invalid",
  "apiErrors.codes.BAD_REQUEST.description": "Review your input and try again.",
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
    const result = presentApiError(
      {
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
      },
      t,
    );

    expect(result.title).toBe("Some information needs attention");
    expect(result.description).toContain("Amount: Must be greater than zero.");
    expect(result.description).toContain("Account: This field is required.");
    expect(result.description).not.toContain("VALIDATION_ERROR");
  });

  it("localizes the account-has-transactions contract without trusting server wording", () => {
    const expected = {
      en: {
        title: "Account cannot be deleted",
        description: "Delete or move its transactions before deleting this account.",
      },
      ja: {
        title: "口座を削除できません",
        description: "この口座を削除する前に、取引を削除するか別の口座へ移動してください。",
      },
      vi: {
        title: "Không thể xóa tài khoản",
        description: "Hãy xóa hoặc chuyển các giao dịch trước khi xóa tài khoản này.",
      },
    } as const;

    for (const locale of ["en", "ja", "vi"] as const) {
      const result = presentApiError(
        {
          error: {
            code: "ACCOUNT_HAS_TRANSACTIONS",
            message: "server wording is not a presentation contract",
          },
        },
        (key, params) => translate(locale, key, params),
      );

      expect(result.title).toBe(expected[locale].title);
      expect(result.description).toBe(expected[locale].description);
      expect(result.description).not.toContain("server wording");
    }
  });

  it("does not expose arbitrary BAD_REQUEST server messages", () => {
    const result = presentApiError(
      {
        error: {
          code: "BAD_REQUEST",
          message: "internal parser detail",
        },
      },
      t,
    );

    expect(result.description).toBe("Review your input and try again.");
    expect(result.description).not.toContain("internal parser detail");
  });

  it("provides a recovery hint for server failures while preserving the support code", () => {
    const error = apiRequestError({ error: { code: "INTERNAL_ERROR", message: "Internal server error" } }, t);

    expect(error.message).toContain("Please try again later");
    expect(error.description).toBe("Your data was not changed. Please try again later.");
    expect(error.description).not.toContain("Internal server error");
    expect(error.code).toBe("INTERNAL_ERROR");
  });

  it("preserves safe details without presenting the raw server message", () => {
    const error = apiRequestError(
      {
        error: {
          code: "AUTH_RATE_LIMITED",
          message: "provider detail that must stay hidden",
          details: { retryAfterSeconds: 317 },
        },
      },
      t,
    );

    expect(error.details).toEqual({ retryAfterSeconds: 317 });
    expect(error.message).not.toContain("provider detail");
    expect(parseApiError(null).details).toEqual({});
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

  it("has complete actionable auth feedback in every supported locale", () => {
    const expected = {
      en: {
        "auth.passwordHint": "Minimum 6 characters.",
        "auth.feedback.emailAlreadyRegistered.title": "This email is already in use",
        "auth.feedback.emailAlreadyRegistered.description":
          "This email is linked to an account. You can log in or use a different email.",
        "auth.feedback.emailAlreadyRegistered.logIn": "Log in",
        "auth.feedback.emailAlreadyRegistered.useAnotherEmail": "Use another email",
        "auth.feedback.invalidCredentials.title": "Unable to log in",
        "auth.feedback.invalidCredentials.description":
          "The email or password is incorrect. Check your details and try again.",
        "auth.feedback.rateLimited.title": "Too many attempts",
        "auth.feedback.rateLimited.description": "Wait 6 minutes before trying again.",
        "auth.feedback.googleFailed.title": "Unable to log in with Google",
        "auth.feedback.googleFailed.description": "Google sign-in could not be completed. Try again.",
        "auth.feedback.retry": "Retry",
      },
      ja: {
        "auth.passwordHint": "6文字以上で入力してください。",
        "auth.feedback.emailAlreadyRegistered.title": "このメールアドレスは使用されています",
        "auth.feedback.emailAlreadyRegistered.description":
          "このメールアドレスはアカウントに登録されています。ログインするか、別のメールアドレスを使用してください。",
        "auth.feedback.emailAlreadyRegistered.logIn": "ログイン",
        "auth.feedback.emailAlreadyRegistered.useAnotherEmail": "別のメールアドレスを使う",
        "auth.feedback.invalidCredentials.title": "ログインできません",
        "auth.feedback.invalidCredentials.description":
          "メールアドレスまたはパスワードが正しくありません。入力内容を確認して、もう一度お試しください。",
        "auth.feedback.rateLimited.title": "試行回数が多すぎます",
        "auth.feedback.rateLimited.description": "6分待ってから、もう一度お試しください。",
        "auth.feedback.googleFailed.title": "Googleでログインできません",
        "auth.feedback.googleFailed.description":
          "Googleでのログインを完了できませんでした。もう一度お試しください。",
        "auth.feedback.retry": "再試行",
      },
      vi: {
        "auth.passwordHint": "Tối thiểu 6 ký tự.",
        "auth.feedback.emailAlreadyRegistered.title": "Email này đã được sử dụng",
        "auth.feedback.emailAlreadyRegistered.description":
          "Địa chỉ email này đã gắn với một tài khoản. Bạn có thể đăng nhập hoặc dùng một email khác.",
        "auth.feedback.emailAlreadyRegistered.logIn": "Đăng nhập",
        "auth.feedback.emailAlreadyRegistered.useAnotherEmail": "Dùng email khác",
        "auth.feedback.invalidCredentials.title": "Không thể đăng nhập",
        "auth.feedback.invalidCredentials.description":
          "Email hoặc mật khẩu chưa đúng. Hãy kiểm tra lại thông tin rồi thử lại.",
        "auth.feedback.rateLimited.title": "Bạn đã thử quá nhiều lần",
        "auth.feedback.rateLimited.description": "Vui lòng chờ 6 phút trước khi thử lại.",
        "auth.feedback.googleFailed.title": "Không thể đăng nhập bằng Google",
        "auth.feedback.googleFailed.description":
          "Không thể hoàn tất đăng nhập bằng Google. Vui lòng thử lại.",
        "auth.feedback.retry": "Thử lại",
      },
    } as const;

    for (const locale of ["en", "ja", "vi"] as const) {
      for (const [key, value] of Object.entries(expected[locale])) {
        expect(translate(locale, key, { minutes: 6 })).toBe(value);
      }
    }
  });

  it("has localized labels for every validated API field", () => {
    const fields = [
      "accountId",
      "amount",
      "baseCurrency",
      "categoryId",
      "color",
      "commandKey",
      "contentType",
      "currency",
      "email",
      "expectedDraftVersion",
      "expectedVersion",
      "fileName",
      "icon",
      "idToken",
      "locale",
      "merchantName",
      "month",
      "name",
      "newPassword",
      "note",
      "noteTemplate",
      "password",
      "previewId",
      "refreshToken",
      "sizeBytes",
      "targetBalance",
      "token",
      "txnDate",
      "type",
    ];

    for (const locale of ["en", "ja", "vi"] as const) {
      for (const field of fields) {
        const key = `apiErrors.fields.${field}`;
        expect(translate(locale, key), `${locale} is missing ${field}`).not.toBe(key);
      }
    }
  });

  it("localizes normalized request errors without exposing server wording", () => {
    const error = new BffRequestError({
      status: 422,
      code: "VALIDATION_ERROR",
      serverMessage: "mutable server detail",
      details: {
        fields: {
          amount: { messageKey: "apiErrors.validation.positive" },
        },
      },
      fields: {
        amount: { messageKey: "apiErrors.validation.positive" },
      },
    });

    const presented = presentApiError(error, t);
    expect(presented.title).toBe("Some information needs attention");
    expect(presented.description).toBe("Amount: Must be greater than zero.");
    expect(presented.description).not.toContain("mutable server detail");
  });

  it("resolves INVALID_RESPONSE title and description in all supported locales", () => {
    const expected = {
      en: {
        title: "The server returned an unexpected response",
        description: "Your data may not be up to date. Please try again.",
      },
      ja: {
        title: "サーバーから予期しない応答が返されました",
        description: "データが最新でない可能性があります。もう一度お試しください。",
      },
      vi: {
        title: "Máy chủ trả về phản hồi không mong đợi",
        description: "Dữ liệu có thể chưa được cập nhật. Vui lòng thử lại.",
      },
    } as const;

    for (const locale of ["en", "ja", "vi"] as const) {
      const titleKey = "apiErrors.codes.INVALID_RESPONSE.title";
      const descKey = "apiErrors.codes.INVALID_RESPONSE.description";
      expect(translate(locale, titleKey)).toBe(expected[locale].title);
      expect(translate(locale, descKey)).toBe(expected[locale].description);
    }
  });
});
