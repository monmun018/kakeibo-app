# Nâng cấp Next.js & Tối ưu Hiệu năng Frontend

## Bối cảnh

Kakeibo frontend hiện đang chạy **Next.js 16.2.1** với cấu hình `next.config.mjs` rất tối giản (chỉ có `reactStrictMode` + `output: "standalone"`). Rất nhiều tính năng hiệu năng mới của Next.js 16 chưa được khai thác.

Phiên bản ổn định mới nhất là **Next.js 16.3.3** — bao gồm security patches và cải thiện performance. Plan này chia thành **2 phần**: (A) nâng cấp version + bật các flags hiệu năng cốt lõi, và (B) refactor code để tận dụng các API mới.

```mermaid
graph LR
  A["Phase 1<br/>Config & Dependencies"] --> B["Phase 2<br/>Font Optimization"]
  B --> C["Phase 3<br/>React Compiler"]
  C --> D["Phase 4<br/>PPR + Suspense"]
  D --> E["Phase 5<br/>Route Handler Perf"]
  E --> F["Verification"]
```

---

## User Review Required

> [!IMPORTANT]
> **React Compiler** sẽ tự động memoize tất cả components — thay thế `useMemo`/`useCallback` thủ công. Điều này có thể ảnh hưởng đến behavior của các component phụ thuộc vào reference identity. Cần chạy full test suite sau khi bật.

> [!WARNING]
> **Partial Prerendering (PPR)** thay đổi cách render pages — static shell được serve từ edge, dynamic parts được stream qua `<Suspense>`. Hiện tại app hầu hết là client components, nên PPR sẽ được enable ở mức incremental để có thể áp dụng dần từng route.

---

## Open Questions

1. **PPR scope**: Nên bật PPR cho tất cả routes ngay hay chỉ bắt đầu với dashboard + transactions (2 routes có traffic cao nhất)?
2. **Font selection**: Hiện load 4 font families (Be Vietnam Pro, Inter, Noto Sans JP, Plus Jakarta Sans). Có cần giữ cả 4 không? Be Vietnam Pro dường như không được dùng trong Tailwind config — có thể bỏ để giảm font payload?
3. **`staleTimes` config**: Next.js 16 hỗ trợ built-in `staleTimes` config cho client-side router cache. Có muốn dùng song song với TanStack Query `staleTime`, hay chỉ dùng TanStack Query cho data fetching?

---

## Proposed Changes

### Phase 1: Dependency Upgrade & Core Config

Nâng version và bật các performance flags trong config.

#### [MODIFY] [package.json](file:///Users/quymao/.gemini/antigravity/worktrees/kakeibo-app/upgrade_nextjs_latest_performance/frontend/package.json)

Bump dependencies:
```diff
-  "next": "^16.2.1",
+  "next": "^16.3.3",
-  "eslint-config-next": "^16.2.1",
+  "eslint-config-next": "^16.3.3",
```

#### [MODIFY] [next.config.mjs](file:///Users/quymao/.gemini/antigravity/worktrees/kakeibo-app/upgrade_nextjs_latest_performance/frontend/next.config.mjs)

Bật các performance flags:

```javascript
/** @type {import('next').NextConfig} */
const nextConfig = {
  reactStrictMode: true,
  output: "standalone",

  // ── Performance: React Compiler ──
  // Automatic memoization — eliminates manual useMemo/useCallback
  reactCompiler: true,

  // ── Performance: Partial Prerendering ──
  // Incremental mode: opt-in per route via `experimental_ppr = true`
  experimental: {
    ppr: "incremental",
  },

  // ── Performance: Tree-shake heavy packages ──
  optimizePackageImports: [
    "lucide-react",
    "date-fns",
    "recharts",
    "@headlessui/react",
    "clsx",
    "react-hook-form",
  ],
};

export default nextConfig;
```

**Lý do từng flag:**
| Flag | Tác dụng |
|:---|:---|
| `reactCompiler: true` | React Compiler tự động memoize — giảm client re-renders mà không cần `useMemo`/`useCallback` thủ công |
| `experimental.ppr: "incremental"` | Cho phép bật PPR từng route — static shell serve từ edge, dynamic parts stream qua Suspense |
| `optimizePackageImports` | Tree-shake barrel exports — giảm đáng kể bundle size cho `lucide-react` (~200 icons), `date-fns`, `recharts` |

---

### Phase 2: Font Optimization (LCP Impact Lớn Nhất)

Hiện tại fonts được load qua external `<link>` stylesheet — đây là **render-blocking resource** và là một trong những nguyên nhân chính làm chậm LCP.

#### [MODIFY] [layout.tsx](file:///Users/quymao/.gemini/antigravity/worktrees/kakeibo-app/upgrade_nextjs_latest_performance/frontend/src/app/layout.tsx) (Root Layout)

Chuyển từ external Google Fonts `<link>` sang `next/font/google`:

```tsx
import "./globals.css";
import type { ReactNode } from "react";
import { Plus_Jakarta_Sans, Noto_Sans_JP, Inter } from "next/font/google";
// ... other imports

const plusJakartaSans = Plus_Jakarta_Sans({
  subsets: ["latin"],
  weight: ["400", "500", "600", "700", "800"],
  variable: "--font-plus-jakarta-sans",
  display: "swap",
});

const notoSansJp = Noto_Sans_JP({
  subsets: ["latin"],
  weight: ["400", "500", "700"],
  variable: "--font-noto-sans-jp",
  display: "swap",
});

const inter = Inter({
  subsets: ["latin"],
  weight: ["400", "500", "600", "700"],
  variable: "--font-inter",
  display: "swap",
});

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html
      lang="en"
      className={`${plusJakartaSans.variable} ${notoSansJp.variable} ${inter.variable} bg-[var(--color-bg-canvas)]`}
    >
      {/* Remove <head> with external font links entirely */}
      <body className="min-h-screen bg-[var(--color-bg-canvas)] text-[var(--color-text-strong)]">
        {/* ... providers unchanged */}
      </body>
    </html>
  );
}
```

**Hiệu quả:**
- Font files được self-hosted, inline CSS — **loại bỏ hoàn toàn render-blocking external request** tới Google Fonts
- `display: "swap"` đảm bảo text hiển thị ngay với fallback font trong khi custom font đang load
- `variable` mode cho phép sử dụng CSS variables đã đang dùng trong Tailwind config
- Loại bỏ Be Vietnam Pro vì không thấy được sử dụng trong cấu hình (cần confirm — xem Open Question #2)

#### [MODIFY] [login-page.tsx](file:///Users/quymao/.gemini/antigravity/worktrees/kakeibo-app/upgrade_nextjs_latest_performance/frontend/src/app/(public)/login-page.tsx)

Xóa font import trùng lặp — fonts giờ đã được khai báo globally ở root layout:
```diff
- import { Noto_Sans_JP, Plus_Jakarta_Sans } from "next/font/google";
- const plusJakartaSans = Plus_Jakarta_Sans({ ... });
- const notoSansJp = Noto_Sans_JP({ ... });
```
Thay bằng sử dụng CSS variables `var(--font-plus-jakarta-sans)` / `var(--font-noto-sans-jp)` từ root layout.

---

### Phase 3: React Compiler Compatibility Audit

React Compiler sẽ tự động memoize — nhưng cần kiểm tra code patterns có thể không tương thích.

#### Audit checklist (không tạo file mới — chỉ review & fix nếu cần):

- [ ] Kiểm tra tất cả `useRef` mutations — Compiler giả định refs chỉ mutate trong effects/handlers
- [ ] Kiểm tra custom hooks có side effects trong render phase
- [ ] Tìm và loại bỏ `useMemo`/`useCallback` thừa (Compiler sẽ xử lý)
- [ ] Kiểm tra `zustand` store selectors — đảm bảo compatible với auto-memoization

> [!NOTE]
> Không bắt buộc xóa `useMemo`/`useCallback` hiện tại — Compiler sẽ tự skip chúng nếu thấy đã optimize rồi. Tuy nhiên, nên dọn dẹp để code sạch hơn.

---

### Phase 4: Partial Prerendering (PPR) + Suspense Boundaries

Hiện tại hầu hết pages là thin wrappers import `"use client"` feature components. Để tận dụng PPR, cần tách static shell ra khỏi dynamic content.

#### [MODIFY] [dashboard/page.tsx](file:///Users/quymao/.gemini/antigravity/worktrees/kakeibo-app/upgrade_nextjs_latest_performance/frontend/src/app/(protected)/dashboard/page.tsx)

```tsx
import { Suspense } from "react";
import { DashboardClient } from "../../../features/analytics";
import { DashboardSkeleton } from "../../../features/analytics/components/DashboardSkeleton";

export const experimental_ppr = true;

export default function DashboardPage() {
  return (
    <Suspense fallback={<DashboardSkeleton />}>
      <DashboardClient />
    </Suspense>
  );
}
```

#### [MODIFY] [transactions/page.tsx](file:///Users/quymao/.gemini/antigravity/worktrees/kakeibo-app/upgrade_nextjs_latest_performance/frontend/src/app/(protected)/transactions/page.tsx)

Tương tự — wrap trong `<Suspense>` với skeleton fallback.

#### [NEW] Skeleton components cho dashboard và transactions

Tạo lightweight skeleton components cho các Suspense boundaries:
- `features/analytics/components/DashboardSkeleton.tsx`
- `features/transactions/components/TransactionsSkeleton.tsx`

**Hiệu quả:**
- PPR sẽ pre-render static shell (AppShell/sidebar + skeleton) tại build time → serve ngay từ edge
- Dynamic content (DashboardClient, TransactionsScreen) stream khi ready
- Perceived load time giảm đáng kể — user thấy layout ngay lập tức

---

### Phase 5: Route Handler Performance — `after()` API

BFF proxy route hiện block response cho đến khi mọi xử lý hoàn tất. Có thể dùng `after()` để defer non-critical work.

#### [MODIFY] [route.ts](file:///Users/quymao/.gemini/antigravity/worktrees/kakeibo-app/upgrade_nextjs_latest_performance/frontend/src/app/api/bff/[...path]/route.ts)

```diff
+ import { after } from "next/server";

  const handle: Handler = async (request, context) => {
    // ... existing logic
    try {
      const upstream = await backendFetch(...);
-     return privateResponse(upstream);
+     const response = privateResponse(upstream);
+     // Defer non-critical logging/metrics after response is sent
+     after(() => {
+       // Log BFF proxy metrics (latency, status, path) without blocking response
+       console.info(`[bff] ${request.method} /${path.join("/")} → ${upstream.status}`);
+     });
+     return response;
    } catch { ... }
  };
```

**Hiệu quả:** Response trả về client ngay lập tức, logging/metrics chạy sau — giảm TTFB cho BFF calls.

> [!TIP]
> `after()` hữu ích hơn khi có thêm analytics, audit logging, hoặc cache warming. Hiện tại chỉ áp dụng cho logging trước, có thể mở rộng sau.

---

## Tổng kết Impact dự kiến

| Optimization | Metric | Estimated Impact |
|:---|:---|:---|
| `next@16.3.3` + Turbopack | Build time | **2-3x faster** builds |
| `optimizePackageImports` | JS bundle size | **-15-30%** cho pages dùng lucide/recharts |
| `next/font/google` (thay `<link>`) | LCP | **-200-500ms** (loại bỏ render-blocking requests) |
| React Compiler | Client interactions (INP) | **-10-20%** re-renders, smoother interactions |
| PPR + Suspense (dashboard) | FCP / TTFB | Static shell **~50ms** từ edge vs full SSR |
| `after()` API | TTFB cho BFF routes | **-5-15ms** per request |

---

## Verification Plan

### Automated Tests
```bash
# 1. Install updated dependencies
cd frontend && npm install

# 2. TypeScript type-check
npm run lint

# 3. Run Vitest test suite
npm test

# 4. Production build (validates Turbopack + PPR + React Compiler)
npm run build
```

### Manual Verification
- So sánh bundle size trước/sau bằng `npm run build` output
- Kiểm tra font loading trong DevTools Network tab — không còn external request tới `fonts.googleapis.com`
- Kiểm tra React Compiler hoạt động qua React DevTools → Components tab (hiển thị "Compiled" badge)
- Verify PPR routes bằng cách xem build output — pages với PPR sẽ hiện `◐` icon thay vì `○` hoặc `λ`
