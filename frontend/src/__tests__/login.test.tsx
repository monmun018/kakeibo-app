import React from "react";
import { act, fireEvent, render, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import LoginPage from "../app/(public)/page";

const replaceMock = vi.fn();

vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: replaceMock }),
}));

vi.mock("next/font/google", () => ({
  Plus_Jakarta_Sans: () => ({ className: "plus-jakarta" }),
  Noto_Sans_JP: () => ({ className: "noto-sans-jp" }),
}));

describe("LoginPage", () => {
  beforeEach(() => {
    process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID = "";
    replaceMock.mockReset();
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
    expect(view.getByPlaceholderText("••••••••")).toBeInTheDocument();
    expect(view.getByRole("button", { name: /create account/i })).toBeInTheDocument();
    expect(view.getByRole("button", { name: /log in/i })).toBeInTheDocument();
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
    expect(view.getByRole("button", { name: /back to log in/i })).toBeInTheDocument();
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

    render(
      <I18nProvider>
        <LoginPage />
      </I18nProvider>,
    );

    await waitFor(() => expect(callback).toBeTypeOf("function"));
    act(() => {
      void callback?.({ credential: "google-id-token" });
    });

    await waitFor(() => expect(fetchMock).toHaveBeenCalledWith(
      "/api/auth/google",
      expect.objectContaining({ credentials: "include" }),
    ));
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(localStorage.getItem("accessToken")).toBeNull();
    expect(localStorage.getItem("refreshToken")).toBeNull();
    expect(replaceMock).toHaveBeenCalledWith("/transactions/new");
  });

  it("deduplicates an in-flight Google callback and keeps success locked", async () => {
    process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID = "google-client-id";
    let callback: ((response: { credential?: string }) => Promise<void> | void) | undefined;
    let resolveFetch!: (value: { ok: boolean; text: () => Promise<string> }) => void;
    const fetchMock = vi.fn(() => new Promise<{ ok: boolean; text: () => Promise<string> }>((resolve) => {
      resolveFetch = resolve;
    }));
    window.google = { accounts: { id: {
      initialize: vi.fn((options) => { callback = options.callback; }),
      renderButton: vi.fn(),
    } } };
    vi.stubGlobal("fetch", fetchMock);
    render(<I18nProvider><LoginPage /></I18nProvider>);
    await waitFor(() => expect(callback).toBeTypeOf("function"));

    act(() => {
      void callback?.({ credential: "first" });
      void callback?.({ credential: "duplicate" });
    });
    expect(fetchMock).toHaveBeenCalledTimes(1);
    resolveFetch({ ok: true, text: async () => JSON.stringify({ authenticated: true }) });
    await waitFor(() => expect(replaceMock).toHaveBeenCalledTimes(1));
    act(() => { void callback?.({ credential: "after-success" }); });
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("unlocks Google auth after failure so the user can retry", async () => {
    process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID = "google-client-id";
    let callback: ((response: { credential?: string }) => Promise<void> | void) | undefined;
    const fetchMock = vi.fn()
      .mockResolvedValueOnce({ ok: false, text: async () => JSON.stringify({ error: { code: "UNKNOWN" } }) })
      .mockResolvedValueOnce({ ok: true, text: async () => JSON.stringify({ authenticated: true }) });
    window.google = { accounts: { id: {
      initialize: vi.fn((options) => { callback = options.callback; }),
      renderButton: vi.fn(),
    } } };
    vi.stubGlobal("fetch", fetchMock);
    render(<I18nProvider><LoginPage /></I18nProvider>);
    await waitFor(() => expect(callback).toBeTypeOf("function"));

    await act(async () => { await callback?.({ credential: "first" }); });
    await act(async () => { await callback?.({ credential: "retry" }); });

    expect(fetchMock).toHaveBeenCalledTimes(2);
    expect(replaceMock).toHaveBeenCalledTimes(1);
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
    const view = render(<I18nProvider><LoginPage /></I18nProvider>);

    if (mode === "register") {
      fireEvent.click(view.getByRole("button", { name: /create account/i }));
      fireEvent.change(view.getByLabelText(/^last name$/i), { target: { value: "Doe" } });
      fireEvent.change(view.getByLabelText(/^first name$/i), { target: { value: "Jane" } });
      fireEvent.change(view.getByLabelText(/^email$/i), { target: { value: "jane@example.com" } });
    } else {
      fireEvent.change(view.getByLabelText(/^email$/i), { target: { value: "jane@example.com" } });
    }
    fireEvent.change(view.getByPlaceholderText("••••••••"), { target: { value: "secret123" } });
    fireEvent.submit(view.getByPlaceholderText("••••••••").closest("form")!);

    await waitFor(() => expect(fetchMock).toHaveBeenCalledWith(
      endpoint,
      expect.objectContaining({ method: "POST", credentials: "include" }),
    ));
    expect(fetchMock).toHaveBeenCalledTimes(1);
    if (mode === "register") {
      expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual({
        email: "jane@example.com",
        name: "Jane Doe",
        password: "secret123",
        locale: "en",
      });
    }
    expect(replaceMock).toHaveBeenCalledWith("/transactions/new");
  });
});

  it("turns duplicate registration into working recovery actions", async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: false,
      status: 409,
      text: async () => JSON.stringify({ error: { code: "AUTH_EMAIL_ALREADY_REGISTERED" } }),
    });
    vi.stubGlobal("fetch", fetchMock);
    const view = render(<I18nProvider><LoginPage /></I18nProvider>);

    fireEvent.click(view.getByRole("button", { name: /create account/i }));
    fireEvent.change(view.getByLabelText(/^last name$/i), { target: { value: "Doe" } });
    fireEvent.change(view.getByLabelText(/^first name$/i), { target: { value: "Jane" } });
    fireEvent.change(view.getByLabelText(/^email$/i), { target: { value: "jane@example.com" } });
    fireEvent.change(view.getByPlaceholderText("••••••••"), { target: { value: "secret123" } });
    fireEvent.submit(view.getByPlaceholderText("••••••••").closest("form")!);

    const alert = await view.findByRole("alert");
    expect(alert).toHaveTextContent(/email is already in use/i);
    expect(alert).toHaveFocus();

    fireEvent.click(view.getByRole("button", { name: /^log in$/i }));
    expect(view.getByLabelText(/^email$/i)).toHaveValue("jane@example.com");
    expect(view.getByPlaceholderText("••••••••")).toHaveValue("");
    expect(view.getByPlaceholderText("••••••••")).toHaveFocus();
  });

  it("does not expose a dead password recovery link", () => {
    const view = render(<I18nProvider><LoginPage /></I18nProvider>);
    expect(view.queryByRole("link", { name: /forgot password/i })).not.toBeInTheDocument();
  });
\n});\n