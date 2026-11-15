import React from "react";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { act, render, screen } from "@testing-library/react";
import { renderToString } from "react-dom/server";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { useDevice } from "../components/device-provider";
import { I18nProvider, useI18n } from "../components/i18n-provider";
import { QueryProvider } from "../components/query-provider";

const mocks = vi.hoisted(() => ({
  cookieValue: undefined as string | undefined,
  sidebarValue: undefined as string | undefined,
  deviceCookie: undefined as string | undefined,
  userAgent: undefined as string | undefined,
  secChUaMobile: undefined as string | undefined,
  read: vi.fn(),
  redirect: vi.fn((destination: string) => {
    throw new Error(`REDIRECT:${destination}`);
  }),
}));

vi.mock("next/headers", () => ({
  cookies: async () => ({
    get: (name: string) => {
      const value =
        name === "kakeibo_session"
          ? mocks.cookieValue
          : name === "sidebar-collapsed"
            ? mocks.sidebarValue
            : name === "kakeibo-device"
              ? mocks.deviceCookie
              : undefined;
      return value ? { value } : undefined;
    },
  }),
  headers: async () => ({
    get: (name: string) => {
      const normalized = name.toLowerCase();
      if (normalized === "user-agent") return mocks.userAgent ?? null;
      if (normalized === "sec-ch-ua-mobile") return mocks.secChUaMobile ?? null;
      return null;
    },
  }),
}));
vi.mock("server-only", () => ({}));
vi.mock("next/navigation", () => ({
  redirect: mocks.redirect,
  usePathname: () => "/dashboard",
  useRouter: () => ({ replace: vi.fn(), refresh: vi.fn() }),
}));
vi.mock("../auth/session-service", () => ({ sessionService: { read: mocks.read } }));
vi.mock("next/link", () => ({
  default: ({
    href,
    children,
    ...props
  }: React.AnchorHTMLAttributes<HTMLAnchorElement> & { href: string }) => (
    <a href={href} {...props}>
      {children}
    </a>
  ),
}));

describe("protected server layout", () => {
  beforeEach(() => {
    localStorage.clear();
    mocks.cookieValue = undefined;
    mocks.sidebarValue = undefined;
    mocks.deviceCookie = undefined;
    mocks.userAgent = undefined;
    mocks.secChUaMobile = undefined;
    mocks.read.mockReset();
    mocks.redirect.mockClear();
  });

  it("redirects a request without a session cookie to login", async () => {
    const { default: ProtectedLayout } = await import("../app/(protected)/layout");
    await expect(ProtectedLayout({ children: <div /> })).rejects.toThrow("REDIRECT:/");
    expect(mocks.read).not.toHaveBeenCalled();
  });

  it("redirects malformed and stale cookies through the trusted expiry endpoint", async () => {
    const { default: ProtectedLayout } = await import("../app/(protected)/layout");
    mocks.cookieValue = "short";
    await expect(ProtectedLayout({ children: <div /> })).rejects.toThrow(
      "REDIRECT:/api/auth/session-expired",
    );

    mocks.cookieValue = "A".repeat(43);
    mocks.read.mockResolvedValueOnce(null);
    await expect(ProtectedLayout({ children: <div /> })).rejects.toThrow(
      "REDIRECT:/api/auth/session-expired",
    );
  });

  it("redirects Redis failure to the trusted 503 handler before rendering AppShell", async () => {
    const { default: ProtectedLayout } = await import("../app/(protected)/layout");
    mocks.cookieValue = "A".repeat(43);
    mocks.read.mockRejectedValueOnce(new Error("redis unavailable"));
    await expect(ProtectedLayout({ children: <div /> })).rejects.toThrow(
      "REDIRECT:/api/auth/session-unavailable",
    );
    expect(mocks.redirect).toHaveBeenCalledOnce();
  });

  it("renders one stable app shell for a valid session", async () => {
    const user = userEvent.setup();
    const { default: ProtectedLayout } = await import("../app/(protected)/layout");
    mocks.cookieValue = "A".repeat(43);
    mocks.read.mockResolvedValueOnce({ userId: "user-1" });
    const view = await ProtectedLayout({ children: <div>Loading child</div> });

    const rendered = render(
      <QueryProvider>
        <I18nProvider>{view}</I18nProvider>
      </QueryProvider>,
    );
    expect(screen.getAllByTestId("app-shell")).toHaveLength(1);
    expect(screen.getByText("Loading child")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /collapse sidebar/i }));

    const replaceChildContent = (
      node: React.ReactNode,
      nextChild: React.ReactElement,
    ): React.ReactNode => {
      if (!React.isValidElement<{ children?: React.ReactNode }>(node)) {
        return node;
      }
      if ("initialSidebarCollapsed" in node.props) {
        return React.cloneElement(node, {}, nextChild);
      }
      const nextChildren = React.Children.map(node.props.children, (child) =>
        replaceChildContent(child, nextChild),
      );
      return React.cloneElement(node, {}, nextChildren);
    };
    const contentView = replaceChildContent(view, <div>Loaded child</div>);
    rendered.rerender(
      <QueryProvider>
        <I18nProvider>{contentView}</I18nProvider>
      </QueryProvider>,
    );
    expect(screen.getByText("Loaded child")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /expand sidebar/i })).toBeInTheDocument();
    expect(screen.getAllByTestId("app-shell")).toHaveLength(1);
  });

  it("server-renders the saved collapsed sidebar state on reload", async () => {
    const { default: ProtectedLayout } = await import("../app/(protected)/layout");
    mocks.cookieValue = "A".repeat(43);
    mocks.sidebarValue = "1";
    mocks.read.mockResolvedValueOnce({ userId: "user-1" });

    const view = await ProtectedLayout({ children: <div>Dashboard</div> });
    render(
      <QueryProvider>
        <I18nProvider>{view}</I18nProvider>
      </QueryProvider>,
    );

    expect(screen.getByRole("button", { name: /expand sidebar/i })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /collapse sidebar/i })).not.toBeInTheDocument();
  });

  it("migrates a legacy local-storage preference without exposing expanded server markup", async () => {
    const { default: ProtectedLayout } = await import("../app/(protected)/layout");
    mocks.cookieValue = "A".repeat(43);
    mocks.read.mockResolvedValueOnce({ userId: "user-1" });
    localStorage.setItem("sidebar-collapsed", "1");

    const view = await ProtectedLayout({ children: <div>Dashboard</div> });
    const serverHtml = renderToString(
      <QueryProvider>
        <I18nProvider>{view}</I18nProvider>
      </QueryProvider>,
    );
    expect(serverHtml).toContain('data-sidebar-ready="false"');
    expect(serverHtml).toContain("lg:invisible");
    expect(serverHtml).toContain("transition-none");
    expect(serverHtml).toContain("--sidebar-transition-duration:0ms");
    expect(serverHtml).not.toContain('class="app-shell-bg h-screen overflow-hidden invisible"');

    render(
      <QueryProvider>
        <I18nProvider>{view}</I18nProvider>
      </QueryProvider>,
    );
    const expandButton = screen.getByRole("button", { name: /expand sidebar/i });
    expect(expandButton.closest("aside")).toHaveClass("transition-none");
    expect(document.cookie).toContain("sidebar-collapsed=1");
  });

  it("reveals the shell when legacy local storage cannot be read", async () => {
    const { default: ProtectedLayout } = await import("../app/(protected)/layout");
    mocks.cookieValue = "A".repeat(43);
    mocks.read.mockResolvedValueOnce({ userId: "user-1" });
    const getItemSpy = vi.spyOn(Storage.prototype, "getItem").mockImplementationOnce(() => {
      throw new Error("storage blocked");
    });

    try {
      const view = await ProtectedLayout({ children: <div>Dashboard</div> });
      render(
        <QueryProvider>
          <I18nProvider>{view}</I18nProvider>
        </QueryProvider>,
      );
      expect(screen.getByTestId("app-shell").closest("[data-sidebar-ready]")).toHaveAttribute(
        "data-sidebar-ready",
        "true",
      );
    } finally {
      getItemSpy.mockRestore();
    }
  });

  it("keeps shell and locale switching usable when getItem and setItem throw SecurityError", async () => {
    const user = userEvent.setup();
    const getItemSpy = vi.spyOn(Storage.prototype, "getItem").mockImplementation(() => {
      throw new DOMException("Storage access blocked", "SecurityError");
    });
    const setItemSpy = vi.spyOn(Storage.prototype, "setItem").mockImplementation(() => {
      throw new DOMException("Storage access blocked", "SecurityError");
    });

    function LocaleProbe() {
      const { lang, setLang } = useI18n();
      return (
        <div>
          <span data-testid="active-lang">{lang}</span>
          <button type="button" onClick={() => setLang("vi")}>
            Switch VI
          </button>
        </div>
      );
    }

    try {
      const { default: ProtectedLayout } = await import("../app/(protected)/layout");
      mocks.cookieValue = "A".repeat(43);
      mocks.read.mockResolvedValueOnce({ userId: "user-1" });
      const view = await ProtectedLayout({ children: <LocaleProbe /> });
      render(
        <QueryProvider>
          <I18nProvider>{view}</I18nProvider>
        </QueryProvider>,
      );

      expect(screen.getByTestId("active-lang")).toHaveTextContent("en");
      await user.click(screen.getByRole("button", { name: "Switch VI" }));
      expect(screen.getByTestId("active-lang")).toHaveTextContent("vi");
      expect(document.documentElement.lang).toBe("vi");
    } finally {
      getItemSpy.mockRestore();
      setItemSpy.mockRestore();
    }
  });

  it("keeps the app shell and layout free of browser token auth", () => {
    for (const file of ["components/app-shell.tsx", "app/(protected)/layout.tsx"]) {
      const source = readFileSync(join(process.cwd(), "src", file), "utf8");
      expect(source).not.toMatch(/auth-client|refreshAuth|getAccessToken/);
    }
  });

  it("keeps all protected product routes in the route group", () => {
    for (const route of [
      "dashboard",
      "transactions",
      "accounts",
      "categories",
      "budgets",
      "calendar",
      "profile",
      "settings",
      "tools",
      "import",
    ]) {
      expect(() => readFileSync(join(process.cwd(), "src/app/(protected)", route, "page.tsx"))).not.toThrow();
    }
  });

  it("keeps route failures inside the app shell content slot", () => {
    const source = readFileSync(join(process.cwd(), "src/app/(protected)/error.tsx"), "utf8");
    expect(source).toContain("reset()");
    expect(source).not.toContain("min-h-screen");
  });

  afterEach(() => {
    delete (window as { matchMedia?: typeof window.matchMedia }).matchMedia;
    delete document.documentElement.dataset.device;
  });

  it("renders only the PC shell for desktop SSR headers and only the Mobile shell for mobile headers", async () => {
    const { default: ProtectedLayout } = await import("../app/(protected)/layout");
    mocks.cookieValue = "A".repeat(43);
    mocks.read.mockResolvedValue({ userId: "user-1" });

    mocks.userAgent =
      "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 Chrome/134.0.0.0 Safari/537.36";
    mocks.secChUaMobile = "?0";
    const desktopView = await ProtectedLayout({ children: <div>PC Content</div> });
    const desktopRender = render(
      <QueryProvider>
        <I18nProvider>{desktopView}</I18nProvider>
      </QueryProvider>,
    );
    expect(screen.getByTestId("app-shell-sidebar")).toBeInTheDocument();
    expect(screen.queryByRole("navigation", { name: /mobile navigation/i })).not.toBeInTheDocument();
    desktopRender.unmount();

    mocks.secChUaMobile = "?1";
    const mobileView = await ProtectedLayout({ children: <div>Mobile Content</div> });
    render(
      <QueryProvider>
        <I18nProvider>{mobileView}</I18nProvider>
      </QueryProvider>,
    );
    expect(screen.queryByTestId("app-shell-sidebar")).not.toBeInTheDocument();
    expect(screen.getByRole("navigation", { name: /mobile navigation/i })).toBeInTheDocument();
  });

  it("switches AppShell and useDevice on viewport transitions unless an explicit cookie override locks it", async () => {
    let matches = true;
    const listeners = new Set<(event: MediaQueryListEvent) => void>();
    const mediaQueryList = {
      media: "(min-width: 1024px)",
      get matches() {
        return matches;
      },
      onchange: null,
      addEventListener: (_type: string, listener: (event: MediaQueryListEvent) => void) => {
        listeners.add(listener);
      },
      removeEventListener: (_type: string, listener: (event: MediaQueryListEvent) => void) => {
        listeners.delete(listener);
      },
      dispatchEvent: () => true,
    } as unknown as MediaQueryList;
    Object.defineProperty(window, "matchMedia", {
      value: () => mediaQueryList,
      configurable: true,
      writable: true,
    });

    function DeviceProbe() {
      return <span data-testid="layout-device-probe">{useDevice()}</span>;
    }

    const { default: ProtectedLayout } = await import("../app/(protected)/layout");
    mocks.cookieValue = "A".repeat(43);
    mocks.read.mockResolvedValue({ userId: "user-1" });
    mocks.userAgent =
      "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 Chrome/134.0.0.0 Safari/537.36";
    mocks.secChUaMobile = "?0";

    const unlockedView = await ProtectedLayout({ children: <DeviceProbe /> });
    const unlockedRender = render(
      <QueryProvider>
        <I18nProvider>{unlockedView}</I18nProvider>
      </QueryProvider>,
    );

    expect(screen.getByTestId("app-shell-root")).toHaveAttribute("data-device-shell", "desktop");
    expect(screen.getByTestId("app-shell-sidebar")).toBeInTheDocument();
    expect(screen.getByTestId("layout-device-probe")).toHaveTextContent("desktop");
    expect(document.documentElement.dataset.device).toBe("desktop");

    await act(async () => {
      matches = false;
      const event = { matches: false, media: "(min-width: 1024px)" } as MediaQueryListEvent;
      for (const listener of listeners) {
        listener(event);
      }
    });

    expect(await screen.findByRole("navigation", { name: /mobile navigation/i })).toBeInTheDocument();
    expect(screen.getByTestId("app-shell-root")).toHaveAttribute("data-device-shell", "mobile");
    expect(screen.queryByTestId("app-shell-sidebar")).not.toBeInTheDocument();
    expect(screen.getByTestId("layout-device-probe")).toHaveTextContent("mobile");
    expect(document.documentElement.dataset.device).toBe("mobile");

    await act(async () => {
      matches = true;
      const event = { matches: true, media: "(min-width: 1024px)" } as MediaQueryListEvent;
      for (const listener of listeners) {
        listener(event);
      }
    });

    expect(await screen.findByTestId("app-shell-sidebar")).toBeInTheDocument();
    expect(screen.getByTestId("app-shell-root")).toHaveAttribute("data-device-shell", "desktop");
    expect(screen.queryByRole("navigation", { name: /mobile navigation/i })).not.toBeInTheDocument();
    expect(screen.getByTestId("layout-device-probe")).toHaveTextContent("desktop");
    expect(document.documentElement.dataset.device).toBe("desktop");
    unlockedRender.unmount();

    mocks.deviceCookie = "desktop";
    const lockedView = await ProtectedLayout({ children: <DeviceProbe /> });
    render(
      <QueryProvider>
        <I18nProvider>{lockedView}</I18nProvider>
      </QueryProvider>,
    );

    await act(async () => {
      matches = false;
      const event = { matches: false, media: "(min-width: 1024px)" } as MediaQueryListEvent;
      for (const listener of listeners) {
        listener(event);
      }
    });

    expect(screen.getByTestId("app-shell-root")).toHaveAttribute("data-device-shell", "desktop");
    expect(screen.getByTestId("app-shell-sidebar")).toBeInTheDocument();
    expect(screen.getByTestId("layout-device-probe")).toHaveTextContent("desktop");
  });
});
