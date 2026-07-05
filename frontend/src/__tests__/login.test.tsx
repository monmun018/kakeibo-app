import React from "react";
import { act, fireEvent, render, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import LoginPage from "../app/page";
import { clearAuth, getAccessToken } from "../lib/auth-client";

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
    clearAuth();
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
    expect(view.getByLabelText(/^gender$/i)).toBeInTheDocument();
    expect(view.getByLabelText(/^phone number or email$/i)).toBeInTheDocument();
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

  it("stores tokens and redirects after successful Google auth", async () => {
    process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID = "google-client-id";
    let callback: ((response: { credential?: string }) => Promise<void> | void) | undefined;
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/auth/refresh")) {
        return Promise.resolve({
          ok: false,
          status: 401,
          text: async () => "",
        });
      }
      return Promise.resolve({
        ok: true,
        text: async () => JSON.stringify({ accessToken: "access", tokenType: "Bearer" }),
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
      expect.stringContaining("/auth/google"),
      expect.objectContaining({ credentials: "include" }),
    ));
    await waitFor(() => expect(getAccessToken()).toBe("access"));
    expect(localStorage.getItem("accessToken")).toBeNull();
    expect(localStorage.getItem("refreshToken")).toBeNull();
    expect(replaceMock).toHaveBeenCalledWith("/transactions/new");
  });
});
