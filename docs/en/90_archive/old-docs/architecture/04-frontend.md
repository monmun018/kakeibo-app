## 4. Frontend (Next.js PWA)

* **Responsibilities**

  * Authentication flows (login, register, logout).
  * CRUD UIs: transactions, categories, accounts, budgets.
  * Dashboards & reports (charts).
  * Household switching.
  * Settings (language, currency, theme).

* **Technical aspects**

  * Next.js (App Router) + TypeScript.
  * Tailwind CSS + headless UI components (or shadcn/ui).
  * TanStack Query (React Query) for server state.
  * Optional lightweight global store (Zustand) for UI state.
  * PWA:

    * Service worker for caching static assets.
    * IndexedDB for offline drafts (e.g., transactions created offline).
    * Sync logic to push offline changes when connection is restored.

(Offline data model & sync protocol will be specified in a separate document.)

---
