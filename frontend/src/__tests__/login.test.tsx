import React from "react";
import { act, fireEvent, render, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import LoginPage from "../app/(public)/login-page";

const { navigateToAuthenticatedAppMock } = vi.hoisted(() => ({
  navigateToAuthenticatedAppMock: vi.fn(),
}));

vi.mock("../lib/bff-navigation", () => ({
  navigateToAuthenticatedApp: navigateToAuthenticatedAppMock,
}));

vi.mock("next/font/google", () => ({
  Plus_Jakarta_Sans: () => ({ className: "plus-jakarta" }),
  Noto_Sans_JP: () => ({ className: "noto-sans-jp" }),
}));

describe("LoginPage", () => {
  beforeEach(() => {
    process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID = "";
    navigateToAuthenticatedAppMock.mockReset();
    localStorage.clear();
    delete window.google;
    vi.restoreAllMocks();
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: false,
        status: 401,
        text: async () => "",
      }),
    );
  });

  afterEach(() => {
    delete window.google;
  });

  it("renders the streamlined login form", () => {
    const view = render(
      <I18nProvider>
        <LoginPage />
      </I18nProvider>,
    );
    expect(view.getByRole("heading", { name: /log in/i })).toBeInTheDocument();
    expect(view.getByText(/kakeibo/i)).toBeInTheDocument();
    expect(view.getByLabelText(/^email$/i)).toBeInTheDocument();
    expect(view.getByPlaceholderText("••••••••")).not.toHaveAttribute("minlength");
    expect(view.queryByText("Minimum 6 characters.")).not.toBeInTheDocument();
    expect(view.getByRole("button", { name: /create account/i })).toBeInTheDocument();
    expect(view.getByRole("button", { name: /log in/i })).toBeInTheDocument();
    expect(view.getByRole("checkbox", { name: "Trust this browser" })).not.toBeChecked();
    expect(view.queryByRole("link", { name: /forgot password/i })).not.toBeInTheDocument();
    expect(view.container.querySelector('a[href="#"]')).not.toBeInTheDocument();
  });

  it("shows registration-only fields when switching to register mode", () => {
    const view = render(
      <I18nProvider>
        <LoginPage />
      </I18nProvider>,
    );

    fireEvent.click(view.getByRole("button", { name: /create account/i }));

    expect(view.getByRole("heading", { name: /register/i })).toBeInTheDocument();
    expect(view.getByLabelText(/^last name$/i)).toBeInTheDocument();
    expect(view.getByLabelText(/^first name$/i)).toBeInTheDocument();
    expect(view.queryByLabelText(/^gender$/i)).not.toBeInTheDocument();
    expect(view.getByLabelText(/^email$/i)).toHaveAttribute("type", "email");
    expect(view.getByPlaceholderText("••••••••")).toHaveAttribute("minlength", "6");
    expect(view.getByText("Minimum 6 characters.")).toBeInTheDocument();
    expect(view.getByRole("button", { name: /back to log in/i })).toBeInTheDocument();
    expect(view.queryByRole("checkbox", { name: "Trust this browser" })).not.toBeInTheDocument();
  });

  it("renders the Google button when configured", async () => {
    process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID = "google-client-id";
    const initialize = vi.fn();
    const renderButton = vi.fn();
    window.google = {
      accounts: {
        id: {
          initialize,
          renderButton,
        },
      },
    };

    render(
      <I18nProvider>
        <LoginPage />
      </I18nProvider>,
    );

    await waitFor(() => expect(initialize).toHaveBeenCalled());
    expect(renderButton).toHaveBeenCalled();
    expect(initialize).toHaveBeenCalledWith(
      expect.objectContaining({
        client_id: "google-client-id",
        ux_mode: "popup",
        callback: expect.any(Function),
      }),
    );
    expect(renderButton).toHaveBeenCalledWith(
      expect.any(HTMLElement),
      expect.objectContaining({
        width: 214,
      }),
    );
  });

  it("renders the Google button when configured via googleClientId prop", async () => {
    process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID = "";
    const initialize = vi.fn();
    const renderButton = vi.fn();
    window.google = {
      accounts: {
        id: {
          initialize,
          renderButton,
        },
      },
    };

    render(
      <I18nProvider>
        <LoginPage googleClientId="prop-client-id" />
      </I18nProvider>,
    );

    await waitFor(() => expect(initialize).toHaveBeenCalled());
    expect(renderButton).toHaveBeenCalled();
    expect(initialize).toHaveBeenCalledWith(
      expect.objectContaining({
        client_id: "prop-client-id",
        ux_mode: "popup",
      }),
    );
  });

  it("uses the token-free BFF route and redirects after successful Google auth", async () => {
    process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID = "google-client-id";
    let callback: ((response: { credential?: string }) => Promise<void> | void) | undefined;
    const fetchMock = vi.fn(() => {
      return Promise.resolve({
        ok: true,
        text: async () => JSON.stringify({ authenticated: true }),
      });
    });
    window.google = {
      accounts: {
        id: {
          initialize: vi.fn((options) => {
            callback = options.callback;
          }),
          renderButton: vi.fn(),
        },
      },
    };
    vi.stubGlobal("fetch", fetchMock);

    const view = render(
      <I18nProvider>
        <LoginPage />
      </I18nProvider>,
    );

    await waitFor(() => expect(callback).toBeTypeOf("function"));
    fireEvent.click(view.getByRole("checkbox", { name: "Trust this browser" }));
    act(() => {
      void callback?.({ credential: "google-id-token" });
    });

    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith(
        "/api/auth/google",
        expect.objectContaining({
          credentials: "include",
          body: JSON.stringify({ idToken: "google-id-token", locale: "en", trustedDevice: true }),
        }),
      ),
    );
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(localStorage.getItem("accessToken")).toBeNull();
    expect(localStorage.getItem("refreshToken")).toBeNull();
    expect(navigateToAuthenticatedAppMock).toHaveBeenCalledTimes(1);
  });

  it("deduplicates an in-flight Google callback and keeps success locked", async () => {
    process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID = "google-client-id";
    let callback: ((response: { credential?: string }) => Promise<void> | void) | undefined;
    let resolveFetch!: (value: { ok: boolean; text: () => Promise<string> }) => void;
    const fetchMock = vi.fn(
      () =>
        new Promise<{ ok: boolean; text: () => Promise<string> }>((resolve) => {
          resolveFetch = resolve;
        }),
    );
    window.google = {
      accounts: {
        id: {
          initialize: vi.fn((options) => {
            callback = options.callback;
          }),
          renderButton: vi.fn(),
        },
      },
    };
    vi.stubGlobal("fetch", fetchMock);
    render(
      <I18nProvider>
        <LoginPage />
      </I18nProvider>,
    );
    await waitFor(() => expect(callback).toBeTypeOf("function"));

    act(() => {
      void callback?.({ credential: "first" });
      void callback?.({ credential: "duplicate" });
    });
    expect(fetchMock).toHaveBeenCalledTimes(1);
    resolveFetch({ ok: true, text: async () => JSON.stringify({ authenticated: true }) });
    await waitFor(() => expect(navigateToAuthenticatedAppMock).toHaveBeenCalledTimes(1));
    act(() => {
      void callback?.({ credential: "after-success" });
    });
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("unlocks Google auth after failure so the user can retry", async () => {
    process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID = "google-client-id";
    let callback: ((response: { credential?: string }) => Promise<void> | void) | undefined;
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce({ ok: false, text: async () => JSON.stringify({ error: { code: "UNKNOWN" } }) })
      .mockResolvedValueOnce({ ok: true, text: async () => JSON.stringify({ authenticated: true }) });
    window.google = {
      accounts: {
        id: {
          initialize: vi.fn((options) => {
            callback = options.callback;
          }),
          renderButton: vi.fn(),
        },
      },
    };
    vi.stubGlobal("fetch", fetchMock);
    render(
      <I18nProvider>
        <LoginPage />
      </I18nProvider>,
    );
    await waitFor(() => expect(callback).toBeTypeOf("function"));

    await act(async () => {
      await callback?.({ credential: "first" });
    });
    await act(async () => {
      await callback?.({ credential: "retry" });
    });

    expect(fetchMock).toHaveBeenCalledTimes(2);
    expect(navigateToAuthenticatedAppMock).toHaveBeenCalledTimes(1);
  });

  it.each([
    ["login", "/api/auth/login"],
    ["register", "/api/auth/register"],
  ])("submits %s to the token-free BFF route", async (mode, endpoint) => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      text: async () => JSON.stringify({ authenticated: true }),
    });
    vi.stubGlobal("fetch", fetchMock);
    const view = render(
      <I18nProvider>
        <LoginPage />
      </I18nProvider>,
    );

    if (mode === "register") {
      fireEvent.click(view.getByRole("button", { name: /create account/i }));
      fireEvent.change(view.getByLabelText(/^last name$/i), { target: { value: "Doe" } });
      fireEvent.change(view.getByLabelText(/^first name$/i), { target: { value: "Jane" } });
      fireEvent.change(view.getByLabelText(/^email$/i), { target: { value: "jane@example.com" } });
    } else {
      fireEvent.change(view.getByLabelText(/^email$/i), { target: { value: "jane@example.com" } });
      fireEvent.click(view.getByRole("checkbox", { name: "Trust this browser" }));
    }
    fireEvent.change(view.getByPlaceholderText("••••••••"), { target: { value: "secret123" } });
    fireEvent.submit(view.getByPlaceholderText("••••••••").closest("form")!);

    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith(
        endpoint,
        expect.objectContaining({ method: "POST", credentials: "include" }),
      ),
    );
    expect(fetchMock).toHaveBeenCalledTimes(1);
    if (mode === "register") {
      expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual({
        email: "jane@example.com",
        name: "Jane Doe",
        password: "secret123",
        locale: "en",
      });
    } else {
      expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual({
        email: "jane@example.com",
        password: "secret123",
        trustedDevice: true,
      });
    }
    expect(navigateToAuthenticatedAppMock).toHaveBeenCalledTimes(1);
  });

  it("offers both duplicate-email recovery actions and preserves the email for login", async () => {
    vi.stubGlobal("fetch", authFetch(409, { error: { code: "AUTH_EMAIL_ALREADY_REGISTERED" } }));
    const view = render(
      <I18nProvider>
        <LoginPage />
      </I18nProvider>,
    );
    fireEvent.click(view.getByRole("button", { name: /create account/i }));
    const registrationEmail = view.getByLabelText(/^email$/i) as HTMLInputElement;
    fireEvent.change(registrationEmail, { target: { value: "user@example.com" } });
    fireEvent.change(view.getByPlaceholderText("••••••••"), { target: { value: "secret-password" } });
    fireEvent.submit(view.container.querySelector("form")!);

    const alert = await view.findByRole("alert");
    expect(alert).toHaveTextContent("This email is already in use");
    const useAnother = within(alert).getByRole("button", { name: "Use another email" });
    const select = vi.spyOn(registrationEmail, "select");
    fireEvent.click(useAnother);
    await waitFor(() => expect(registrationEmail).toHaveFocus());
    expect(select).toHaveBeenCalled();

    fireEvent.submit(view.container.querySelector("form")!);
    const nextAlert = await view.findByRole("alert");
    fireEvent.click(within(nextAlert).getByRole("button", { name: "Log in" }));
    expect(view.getByLabelText(/^email$/i)).toHaveValue("user@example.com");
    const password = view.getByPlaceholderText("••••••••");
    expect(password).toHaveValue("");
    await waitFor(() => expect(password).toHaveFocus());
  });

  it("shows localized registration validation details without exposing backend metadata", async () => {
    vi.stubGlobal(
      "fetch",
      authFetch(400, {
        error: {
          code: "VALIDATION_ERROR",
          message: "Validation failed",
          details: {
            fields: {
              password: { messageKey: "apiErrors.validation.size", constraint: "Size" },
            },
          },
        },
      }),
    );
    const view = render(
      <I18nProvider>
        <LoginPage />
      </I18nProvider>,
    );
    fireEvent.click(view.getByRole("button", { name: /create account/i }));
    fireEvent.change(view.getByLabelText(/^last name$/i), { target: { value: "Doe" } });
    fireEvent.change(view.getByLabelText(/^first name$/i), { target: { value: "Jane" } });
    fireEvent.change(view.getByLabelText(/^email$/i), { target: { value: "jane@example.com" } });
    fireEvent.change(view.getByPlaceholderText("••••••••"), { target: { value: "short" } });
    fireEvent.submit(view.container.querySelector("form")!);

    const alert = await view.findByRole("alert");
    expect(alert).toHaveTextContent("Some information needs attention");
    expect(alert).toHaveTextContent("Password: The length is invalid.");
    expect(alert).not.toHaveTextContent("Validation failed");
    expect(alert).not.toHaveTextContent("Size");
  });

  it("maps validation feedback generically instead of special-casing passwords", async () => {
    vi.stubGlobal(
      "fetch",
      authFetch(400, {
        error: {
          code: "VALIDATION_ERROR",
          message: "Validation failed",
          details: {
            fields: {
              email: { messageKey: "apiErrors.validation.email", constraint: "Email" },
            },
          },
        },
      }),
    );
    const view = render(
      <I18nProvider>
        <LoginPage />
      </I18nProvider>,
    );
    fireEvent.change(view.getByLabelText(/^email$/i), { target: { value: "invalid" } });
    fireEvent.change(view.getByPlaceholderText("••••••••"), { target: { value: "secret" } });
    fireEvent.submit(view.container.querySelector("form")!);

    const alert = await view.findByRole("alert");
    expect(alert).toHaveTextContent("Some information needs attention");
    expect(alert).toHaveTextContent("Email: Enter a valid email address.");
  });

  it("clears registration name validation when the user edits the name", async () => {
    vi.stubGlobal(
      "fetch",
      authFetch(400, {
        error: {
          code: "VALIDATION_ERROR",
          details: {
            fields: {
              name: { messageKey: "apiErrors.validation.size", constraint: "Size" },
            },
          },
        },
      }),
    );
    const view = render(
      <I18nProvider>
        <LoginPage />
      </I18nProvider>,
    );
    fireEvent.click(view.getByRole("button", { name: /create account/i }));
    fireEvent.submit(view.container.querySelector("form")!);
    expect(await view.findByRole("alert")).toHaveTextContent("Name: The length is invalid.");

    fireEvent.change(view.getByLabelText(/^first name$/i), { target: { value: "Jane" } });
    expect(view.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("uses privacy-preserving credential copy and focuses the accessible alert", async () => {
    vi.stubGlobal("fetch", authFetch(401, { error: { code: "AUTH_INVALID_CREDENTIALS" } }));
    const view = render(
      <I18nProvider>
        <LoginPage />
      </I18nProvider>,
    );
    const email = view.getByLabelText(/^email$/i);
    fireEvent.change(email, { target: { value: "unknown@example.com" } });
    fireEvent.change(view.getByPlaceholderText("••••••••"), { target: { value: "wrong" } });
    fireEvent.submit(view.container.querySelector("form")!);

    const alert = await view.findByRole("alert");
    expect(alert).toHaveTextContent("Unable to log in");
    expect(alert).toHaveTextContent("The email or password is incorrect. Check your details and try again.");
    expect(alert).not.toHaveTextContent(/account exists|not registered/i);
    expect(alert).toHaveAttribute("aria-live", "assertive");
    await waitFor(() => expect(alert).toHaveFocus());

    fireEvent.change(email, { target: { value: "corrected@example.com" } });
    expect(view.queryByRole("alert")).not.toBeInTheDocument();
  });

  it.each([
    [317, "Wait 6 minutes"],
    ["invalid", "Wait 10 minutes"],
  ])("formats retry duration %s with fallback", async (retryAfterSeconds, expected) => {
    vi.stubGlobal(
      "fetch",
      authFetch(429, { error: { code: "AUTH_RATE_LIMITED", details: { retryAfterSeconds } } }),
    );
    const view = render(
      <I18nProvider>
        <LoginPage />
      </I18nProvider>,
    );
    fireEvent.change(view.getByLabelText(/^email$/i), { target: { value: "user@example.com" } });
    fireEvent.change(view.getByPlaceholderText("••••••••"), { target: { value: "wrong" } });
    fireEvent.submit(view.container.querySelector("form")!);
    expect(await view.findByRole("alert")).toHaveTextContent(expected);
  });

  it("retries a network failure only when Retry is clicked", async () => {
    const fetchMock = vi.fn().mockRejectedValue(new TypeError("offline"));
    vi.stubGlobal("fetch", fetchMock);
    const view = render(
      <I18nProvider>
        <LoginPage />
      </I18nProvider>,
    );
    fireEvent.change(view.getByLabelText(/^email$/i), { target: { value: "user@example.com" } });
    fireEvent.change(view.getByPlaceholderText("••••••••"), { target: { value: "password" } });
    fireEvent.submit(view.container.querySelector("form")!);
    const retry = within(await view.findByRole("alert")).getByRole("button", { name: "Retry" });
    expect(fetchMock).toHaveBeenCalledTimes(1);
    await act(async () => Promise.resolve());
    expect(fetchMock).toHaveBeenCalledTimes(1);
    fireEvent.click(retry);
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2));
  });

  it("toggles password visibility with accessible label and input type", () => {
    const view = render(
      <I18nProvider>
        <LoginPage />
      </I18nProvider>,
    );

    const passwordInput = view.getByPlaceholderText("••••••••");
    expect(passwordInput).toHaveAttribute("type", "password");

    const toggleButton = view.getByRole("button", { name: "Show password" });
    expect(toggleButton).toBeInTheDocument();

    fireEvent.change(passwordInput, { target: { value: "secret-password" } });
    expect(passwordInput).toHaveValue("secret-password");

    // Toggle on -> show password
    fireEvent.click(toggleButton);
    expect(passwordInput).toHaveAttribute("type", "text");
    expect(passwordInput).toHaveValue("secret-password");
    expect(view.getByRole("button", { name: "Hide password" })).toBeInTheDocument();

    // Toggle off -> hide password
    fireEvent.click(view.getByRole("button", { name: "Hide password" }));
    expect(passwordInput).toHaveAttribute("type", "password");
    expect(passwordInput).toHaveValue("secret-password");
    expect(view.getByRole("button", { name: "Show password" })).toBeInTheDocument();
  });

  it("changes language via the language dropdown selector", () => {
    const view = render(
      <I18nProvider>
        <LoginPage />
      </I18nProvider>,
    );

    const languageSelect = view.getByLabelText(/^language/i);
    expect(languageSelect).toHaveValue("en");
    expect(languageSelect).toHaveClass("w-[156px]");
    expect(view.getByRole("heading", { name: "Log in" })).toBeInTheDocument();

    const subtitle = view.container.querySelector("header p");
    expect(subtitle).toHaveClass("min-h-[48px]");

    // Switch to Vietnamese
    fireEvent.change(languageSelect, { target: { value: "vi" } });
    expect(view.getByRole("heading", { name: "Đăng nhập" })).toBeInTheDocument();
    expect(view.getByLabelText(/^mật khẩu$/i)).toBeInTheDocument();

    // Switch to Japanese
    fireEvent.change(languageSelect, { target: { value: "ja" } });
    expect(view.getByRole("heading", { name: "ログイン" })).toBeInTheDocument();
    expect(view.getByLabelText(/^パスワード$/i)).toBeInTheDocument();
  });
});

function authFetch(status: number, payload: unknown) {
  return vi.fn().mockResolvedValue({
    ok: status >= 200 && status < 300,
    status,
    text: async () => JSON.stringify(payload),
  });
}
