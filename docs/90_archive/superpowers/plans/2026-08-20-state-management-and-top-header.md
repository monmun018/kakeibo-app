# State Management & Persistent Top Header Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Establish the foundation for server state management using `@tanstack/react-query` and global client UI state using `zustand`, implement a zero-flicker persistent Top Header in `AppShell`, and migrate the Dashboard/Analytics feature as a pilot.

**Architecture:** 
- Root wraps `QueryProvider` (React Query v5) alongside existing Context Providers.
- Zustand store (`useHeaderStore`) manages top header slot content (`title`, `controls`, `actions`, `hidden`).
- `AppShell` renders a sticky persistent 72px header bar using data from `useHeaderStore`.
- `DashboardClient` migrates from manual `useState` + `useEffect` fetch to `useDashboardData` (React Query) and pushes header configuration via `usePageHeader`.

**Tech Stack:** React 19, Next.js 16 (App Router), `@tanstack/react-query` v5, `zustand` v5, TypeScript, Tailwind CSS, Vitest.

**Spec:** `docs/90_archive/superpowers/specs/2026-08-20-state-management-and-top-header-design.md`

## Global Constraints
- Node engine: `>=24.14.0 <25`.
- Package manager: npm.
- Format and conventions: Follow repository guidelines in `AGENTS.md` (2-space indent for frontend TSX, Conventional Commits, no hardcoded secret tokens).
- Maintain backward compatibility for all unmigrated pages (Transactions, Budgets, Calendar, etc.).

---

### Task 1: Install Dependencies & Setup QueryClient + QueryProvider

**Files:**
- Modify: `frontend/package.json`
- Create: `frontend/src/lib/query-client.ts`
- Create: `frontend/src/components/query-provider.tsx`
- Modify: `frontend/src/app/layout.tsx`
- Create: `frontend/src/__tests__/query-provider.test.tsx`

**Interfaces:**
- Produces: `getQueryClient(): QueryClient`, `<QueryProvider>{children}</QueryProvider>`

- [ ] **Step 1: Write failing test for QueryProvider**

Create `frontend/src/__tests__/query-provider.test.tsx`:
```tsx
import { render, screen } from "@testing-library/react";
import { useQuery } from "@tanstack/react-query";
import { describe, expect, it } from "vitest";
import { QueryProvider } from "../components/query-provider";

function TestConsumer() {
  const { data } = useQuery({
    queryKey: ["test"],
    queryFn: () => Promise.resolve("hello-query"),
  });
  return <div>{data ?? "loading"}</div>;
}

describe("QueryProvider", () => {
  it("provides QueryClient context to consumers", async () => {
    render(
      <QueryProvider>
        <TestConsumer />
      </QueryProvider>,
    );
    expect(screen.getByText("loading")).toBeInTheDocument();
    expect(await screen.findByText("hello-query")).toBeInTheDocument();
  });
});
```

- [ ] **Step 2: Run test to verify it fails**

Run: `npm --prefix frontend test frontend/src/__tests__/query-provider.test.tsx`
Expected: FAIL due to missing `@tanstack/react-query` or missing `QueryProvider`.

- [ ] **Step 3: Install dependencies and implement QueryClient + QueryProvider**

Install dependencies in `frontend`:
```bash
cd frontend && npm install @tanstack/react-query@^5 zustand@^5
```

Create `frontend/src/lib/query-client.ts`:
```ts
import { QueryClient, isServer } from "@tanstack/react-query";

function makeQueryClient() {
  return new QueryClient({
    defaultOptions: {
      queries: {
        staleTime: 60 * 1000,
        gcTime: 5 * 60 * 1000,
        refetchOnWindowFocus: false,
        retry: 1,
      },
    },
  });
}

let browserQueryClient: QueryClient | undefined = undefined;

export function getQueryClient() {
  if (isServer) {
    return makeQueryClient();
  }
  if (!browserQueryClient) {
    browserQueryClient = makeQueryClient();
  }
  return browserQueryClient;
}
```

Create `frontend/src/components/query-provider.tsx`:
```tsx
"use client";

import { QueryClientProvider } from "@tanstack/react-query";
import { type ReactNode } from "react";
import { getQueryClient } from "../lib/query-client";

export function QueryProvider({ children }: { children: ReactNode }) {
  const queryClient = getQueryClient();
  return <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>;
}
```

Modify `frontend/src/app/layout.tsx` to wrap children with `<QueryProvider>`:
```tsx
import "./globals.css";
import type { ReactNode } from "react";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationCenter } from "../components/notification-center/NotificationCenter";
import { NotificationCenterProvider } from "../components/notification-center/notification-center-provider";
import { NotificationProvider } from "../components/notification-provider";
import { QueryProvider } from "../components/query-provider";
import { ThemeProvider } from "../components/theme-provider";

export const metadata = {
  title: "Kakeibo",
  description: "Kakeibo MVP",
};

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html lang="en" className="bg-[var(--color-bg-canvas)]">
      <head>
        <link rel="preconnect" href="https://fonts.googleapis.com" />
        <link rel="preconnect" href="https://fonts.gstatic.com" crossOrigin="" />
        <link
          rel="stylesheet"
          href="https://fonts.googleapis.com/css2?family=Be+Vietnam+Pro:wght@400;500;600;700&family=Inter:wght@400;500;600;700&family=Noto+Sans+JP:wght@400;500;700&family=Plus+Jakarta+Sans:wght@400;500;600;700;800&display=swap"
        />
      </head>
      <body className="min-h-screen bg-[var(--color-bg-canvas)] text-[var(--color-text-strong)]">
        <ThemeProvider>
          <QueryProvider>
            <I18nProvider>
              <NotificationCenterProvider>
                <NotificationProvider>
                  {children}
                  <NotificationCenter />
                </NotificationProvider>
              </NotificationCenterProvider>
            </I18nProvider>
          </QueryProvider>
        </ThemeProvider>
      </body>
    </html>
  );
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `npm --prefix frontend test frontend/src/__tests__/query-provider.test.tsx`
Expected: PASS.

---

### Task 2: Implement Zustand Header Slot Store & `usePageHeader` Hook

**Files:**
- Create: `frontend/src/stores/header-store.ts`
- Create: `frontend/src/hooks/use-page-header.ts`
- Create: `frontend/src/__tests__/header-store.test.ts`

**Interfaces:**
- Produces:
  - `useHeaderStore: UseBoundStore<StoreApi<HeaderStore>>`
  - `HeaderSlotConfig = { title?: ReactNode; controls?: ReactNode; actions?: ReactNode; hidden?: boolean }`
  - `usePageHeader(config: HeaderSlotConfig, deps?: unknown[]): void`

- [ ] **Step 1: Write failing test for Header Store and Hook**

Create `frontend/src/__tests__/header-store.test.ts`:
```tsx
import { act, renderHook } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { usePageHeader } from "../hooks/use-page-header";
import { useHeaderStore } from "../stores/header-store";

describe("Header Store & usePageHeader Hook", () => {
  it("initializes with default empty state", () => {
    const state = useHeaderStore.getState();
    expect(state.title).toBeNull();
    expect(state.controls).toBeNull();
    expect(state.actions).toBeNull();
    expect(state.hidden).toBe(false);
  });

  it("updates header state and clears on unmount", () => {
    const { unmount } = renderHook(() =>
      usePageHeader({
        title: "Test Title",
        controls: "Test Controls",
        actions: "Test Actions",
      }),
    );

    expect(useHeaderStore.getState().title).toBe("Test Title");
    expect(useHeaderStore.getState().controls).toBe("Test Controls");
    expect(useHeaderStore.getState().actions).toBe("Test Actions");

    unmount();

    expect(useHeaderStore.getState().title).toBeNull();
    expect(useHeaderStore.getState().controls).toBeNull();
    expect(useHeaderStore.getState().actions).toBeNull();
  });
});
```

- [ ] **Step 2: Run test to verify it fails**

Run: `npm --prefix frontend test frontend/src/__tests__/header-store.test.ts`
Expected: FAIL due to missing files.

- [ ] **Step 3: Implement `header-store.ts` and `use-page-header.ts`**

Create `frontend/src/stores/header-store.ts`:
```ts
import { type ReactNode } from "react";
import { create } from "zustand";

export type HeaderSlotConfig = {
  title?: ReactNode;
  controls?: ReactNode;
  actions?: ReactNode;
  hidden?: boolean;
};

export type HeaderStore = HeaderSlotConfig & {
  setHeader: (config: HeaderSlotConfig) => void;
  clearHeader: () => void;
};

export const useHeaderStore = create<HeaderStore>((set) => ({
  title: null,
  controls: null,
  actions: null,
  hidden: false,
  setHeader: (config) =>
    set({
      title: config.title ?? null,
      controls: config.controls ?? null,
      actions: config.actions ?? null,
      hidden: config.hidden ?? false,
    }),
  clearHeader: () =>
    set({
      title: null,
      controls: null,
      actions: null,
      hidden: false,
    }),
}));
```

Create `frontend/src/hooks/use-page-header.ts`:
```ts
"use client";

import { useEffect } from "react";
import { type HeaderSlotConfig, useHeaderStore } from "../stores/header-store";

export function usePageHeader(config: HeaderSlotConfig, deps: unknown[] = []) {
  const setHeader = useHeaderStore((s) => s.setHeader);
  const clearHeader = useHeaderStore((s) => s.clearHeader);

  useEffect(() => {
    setHeader(config);
    return () => {
      clearHeader();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, deps);
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `npm --prefix frontend test frontend/src/__tests__/header-store.test.ts`
Expected: PASS.

---

### Task 3: Integrate Persistent Top Header into AppShell

**Files:**
- Modify: `frontend/src/components/app-shell.tsx`
- Create: `frontend/src/__tests__/app-shell-header.test.tsx`

**Interfaces:**
- Consumes: `useHeaderStore`
- Produces: Persistent top header bar rendered inside `AppShell` with zero layout shift.

- [ ] **Step 1: Write failing test for persistent AppShell Top Header**

Create `frontend/src/__tests__/app-shell-header.test.tsx`:
```tsx
import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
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
});
```

- [ ] **Step 2: Run test to verify it fails**

Run: `npm --prefix frontend test frontend/src/__tests__/app-shell-header.test.tsx`
Expected: FAIL due to missing `data-testid="app-shell-top-header"`.

- [ ] **Step 3: Update `AppShell` in `frontend/src/components/app-shell.tsx`**

Modify `ShellFrame` in `frontend/src/components/app-shell.tsx`:
```tsx
import { useHeaderStore } from "../stores/header-store";

function ShellFrame({
  pathname,
  sidebarCollapsed,
  sidebarReady,
  sidebarTransitionsEnabled,
  children,
  onToggleCollapsed,
  logout,
  logoutPending,
}: {
  pathname: string;
  sidebarCollapsed: boolean;
  sidebarReady: boolean;
  sidebarTransitionsEnabled: boolean;
  children: ReactNode;
  onToggleCollapsed: () => void;
  logout: () => void;
  logoutPending: boolean;
}) {
  const headerTitle = useHeaderStore((s) => s.title);
  const headerControls = useHeaderStore((s) => s.controls);
  const headerActions = useHeaderStore((s) => s.actions);
  const headerHidden = useHeaderStore((s) => s.hidden);

  const hasHeaderContent = Boolean(headerTitle || headerControls || headerActions);

  return (
    <div
      className="app-shell-bg h-screen overflow-hidden"
      data-sidebar-ready={sidebarReady}
      style={
        {
          "--sidebar-width": sidebarCollapsed ? SIDEBAR_WIDTH_COLLAPSED : SIDEBAR_WIDTH_EXPANDED,
          "--sidebar-transition-duration": sidebarTransitionsEnabled ? "300ms" : "0ms",
        } as React.CSSProperties
      }
    >
      <Sidebar
        primaryItems={primaryDesktopNavItems}
        secondaryItems={secondaryDesktopNavItems}
        utilityItems={utilityDesktopNavItems}
        pathname={pathname}
        collapsed={sidebarCollapsed}
        ready={sidebarReady}
        transitionsEnabled={sidebarTransitionsEnabled}
        onToggleCollapsed={onToggleCollapsed}
        logout={logout}
        logoutPending={logoutPending}
      />

      <div
        className={`flex h-screen flex-1 flex-col min-w-0 overflow-hidden lg:ml-[var(--sidebar-width)] ${
          sidebarReady ? "" : "lg:invisible"
        } ${
          sidebarTransitionsEnabled ? "transition-[margin] duration-300 ease-out" : "transition-none"
        }`}
      >
        {!headerHidden && hasHeaderContent ? (
          <header
            data-testid="app-shell-top-header"
            className="sticky top-0 z-20 flex h-[72px] shrink-0 items-center justify-between border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-default)]/85 px-4 backdrop-blur-md transition-colors sm:px-6 lg:px-8"
          >
            <div className="flex min-w-0 flex-1 items-center gap-2 sm:gap-4">
              <h1 className="shrink-0 whitespace-nowrap text-lg font-bold tracking-normal text-[var(--color-text-strong)] sm:text-2xl">
                {headerTitle}
              </h1>
              {headerControls ? (
                <div className="flex min-w-0 items-center gap-1.5 sm:gap-2">{headerControls}</div>
              ) : null}
            </div>
            {headerActions ? (
              <div className="flex shrink-0 items-center gap-1.5 sm:gap-2">{headerActions}</div>
            ) : null}
          </header>
        ) : null}

        <main
          data-testid="app-shell"
          className="flex-1 min-w-0 overflow-y-auto px-4 pb-24 pt-4 md:px-6 md:pb-12 lg:px-8 lg:pb-12"
        >
          <div className="mx-auto max-w-[1680px]">{children}</div>
        </main>
      </div>

      <MobileBottomNavigation pathname={pathname} />
    </div>
  );
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `npm --prefix frontend test frontend/src/__tests__/app-shell-header.test.tsx`
Expected: PASS.

---

### Task 4: Implement React Query for Analytics & Refactor DashboardClient

**Files:**
- Create: `frontend/src/features/analytics/queries.ts`
- Modify: `frontend/src/features/analytics/components/DashboardClient.tsx`
- Modify: `frontend/src/__tests__/dashboard-client.test.tsx`

**Interfaces:**
- Produces: `analyticsKeys`, `useDashboardData(month: string, range: MonthRange)`
- Refactors: `DashboardClient` to use `useDashboardData` and `usePageHeader`.

- [ ] **Step 1: Create `frontend/src/features/analytics/queries.ts`**

```ts
import { useQuery } from "@tanstack/react-query";
import { fetchDashboardData } from "./api";
import type { MonthRange } from "./dashboard-overview-model";

export const analyticsKeys = {
  all: ["analytics"] as const,
  dashboard: (month: string) => [...analyticsKeys.all, "dashboard", month] as const,
};

export function useDashboardData(month: string, range: MonthRange) {
  return useQuery({
    queryKey: analyticsKeys.dashboard(month),
    queryFn: () => fetchDashboardData(month, range),
    staleTime: 60 * 1000,
  });
}
```

- [ ] **Step 2: Refactor `DashboardClient.tsx`**

Modify `frontend/src/features/analytics/components/DashboardClient.tsx`:
- Replace `CompactHeader` call with `usePageHeader`.
- Replace `useState` + `useEffect` fetch logic with `useDashboardData(month, range)`.
- Replace `DashboardSkeleton` with `DashboardCardsSkeleton` (which only renders cards below the header).
- Ensure errors are cleanly handled by `ErrorState`.

- [ ] **Step 3: Update `dashboard-client.test.tsx`**

Ensure `frontend/src/__tests__/dashboard-client.test.tsx` wraps tests with `<QueryProvider>` and tests month change and data loading.

- [ ] **Step 4: Run test to verify Dashboard passes**

Run: `npm --prefix frontend test frontend/src/__tests__/dashboard-client.test.tsx`
Expected: PASS.

---

### Task 5: End-to-End Verification & Quality Gate

**Files:**
- All touched files in Tasks 1-4.

- [ ] **Step 1: Run TypeScript type check**

Run: `npm --prefix frontend run lint`
Expected: PASS with 0 errors.

- [ ] **Step 2: Run all frontend unit & integration tests**

Run: `npm --prefix frontend test`
Expected: All tests pass.

- [ ] **Step 3: Run Next.js production build**

Run: `npm --prefix frontend run build`
Expected: Successful build with zero errors.
