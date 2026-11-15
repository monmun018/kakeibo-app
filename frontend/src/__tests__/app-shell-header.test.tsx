import { render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

const navMocks = vi.hoisted(() => ({
  pathname: "/",
}));

vi.mock("next/navigation", () => ({
  usePathname: () => navMocks.pathname,
  useRouter: () => ({ replace: vi.fn(), refresh: vi.fn(), push: vi.fn() }),
  useSearchParams: () => new URLSearchParams(),
}));

import { AppShell } from "../components/app-shell";
import { I18nProvider } from "../components/i18n-provider";
import { usePageHeader } from "../hooks/use-page-header";
import { QueryProvider } from "../components/query-provider";

function TestChildWithHeader() {
  usePageHeader({
    title: "Overview Header",
    controls: <button type="button">Filter Month</button>,
    actions: <button type="button">Add Item</button>,
  });
  return <div>Child Content</div>;
}

function TestChildWithoutHeader() {
  return <div>Child No Header</div>;
}

describe("AppShell Persistent Top Header", () => {
  beforeEach(() => {
    navMocks.pathname = "/";
  });

  it("renders top header slot when page sets header configuration", () => {
    render(
      <QueryProvider>
        <I18nProvider>
          <AppShell>
            <TestChildWithHeader />
          </AppShell>
        </I18nProvider>
      </QueryProvider>,
    );

    expect(screen.getByTestId("app-shell-top-header")).toBeInTheDocument();
    expect(screen.getByText("Overview Header")).toBeInTheDocument();
    expect(screen.getByText("Filter Month")).toBeInTheDocument();
    expect(screen.getByText("Add Item")).toBeInTheDocument();
  });

  it("does not render top header when slot has no content (backward compatible)", () => {
    render(
      <QueryProvider>
        <I18nProvider>
          <AppShell>
            <TestChildWithoutHeader />
          </AppShell>
        </I18nProvider>
      </QueryProvider>,
    );

    expect(screen.queryByTestId("app-shell-top-header")).not.toBeInTheDocument();
    expect(screen.getByText("Child No Header")).toBeInTheDocument();
  });

  it("renders header content within a centered max-w-7xl container matching page width", () => {
    render(
      <QueryProvider>
        <I18nProvider>
          <AppShell>
            <TestChildWithHeader />
          </AppShell>
        </I18nProvider>
      </QueryProvider>,
    );

    const header = screen.getByTestId("app-shell-top-header");
    const container = header.querySelector(".max-w-7xl");
    expect(container).toBeInTheDocument();
  });

  it("keeps the desktop sidebar and content column in one shared flex row", () => {
    render(
      <QueryProvider>
        <I18nProvider>
          <AppShell>
            <TestChildWithHeader />
          </AppShell>
        </I18nProvider>
      </QueryProvider>,
    );

    const shell = screen.getByTestId("app-shell-root");
    const sidebar = screen.getByTestId("app-shell-sidebar");
    const contentColumn = screen.getByTestId("app-shell-content-column");

    expect(shell).toHaveClass("flex");
    expect(sidebar.parentElement).toBe(shell);
    expect(sidebar).toHaveClass("shrink-0");
    expect(contentColumn).toHaveClass("h-full");
    expect(contentColumn).not.toHaveClass("lg:ml-[var(--sidebar-width)]");
  });

  it("keeps the full-height content frame borderless at the header seam", () => {
    render(
      <QueryProvider>
        <I18nProvider>
          <AppShell>
            <TestChildWithHeader />
          </AppShell>
        </I18nProvider>
      </QueryProvider>,
    );

    expect(screen.getByTestId("app-shell-content-column")).toHaveClass("border-0");
  });

  it("keeps the top header mounted with route fallback title across loading transitions", () => {
    navMocks.pathname = "/dashboard";
    const { rerender } = render(
      <QueryProvider>
        <I18nProvider>
          <AppShell>
            <TestChildWithHeader />
          </AppShell>
        </I18nProvider>
      </QueryProvider>,
    );

    expect(screen.getByTestId("app-shell-top-header")).toBeInTheDocument();
    expect(screen.getByRole("heading", { level: 1 })).toHaveTextContent("Overview Header");

    // Simulate navigating to /transactions while ProtectedLoading renders without usePageHeader
    navMocks.pathname = "/transactions";
    rerender(
      <QueryProvider>
        <I18nProvider>
          <AppShell>
            <div aria-label="Loading page">Skeleton</div>
          </AppShell>
        </I18nProvider>
      </QueryProvider>,
    );

    expect(screen.getByTestId("app-shell-top-header")).toBeInTheDocument();
    expect(screen.getByRole("heading", { level: 1 })).toHaveTextContent(/transactions/i);
  });
});
