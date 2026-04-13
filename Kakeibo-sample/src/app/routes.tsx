import { createBrowserRouter } from "react-router";
import { Shell } from "./components/layout/Shell";
import Dashboard from "./pages/Dashboard";
import Calendar from "./pages/Calendar";
import TransactionHistory from "./pages/TransactionHistory";
import NewTransaction from "./pages/NewTransaction";
import Accounts from "./pages/Accounts";
import Categories from "./pages/Categories";
import Budgets from "./pages/Budgets";
import Tools from "./pages/Tools";
import Settings from "./pages/Settings";

function NotFound() {
  return (
    <div style={{ display: "flex", flexDirection: "column", alignItems: "center", justifyContent: "center", height: "100%", gap: 12, fontFamily: "inherit" }}>
      <div style={{ fontSize: 48 }}>🗺️</div>
      <div style={{ fontSize: 18, fontWeight: 800, color: "#171a18" }}>Trang không tìm thấy</div>
      <a href="/" style={{ padding: "8px 20px", borderRadius: 8, background: "#1d8c70", color: "#fff", textDecoration: "none", fontSize: 13, fontWeight: 700 }}>Về Dashboard</a>
    </div>
  );
}

export const router = createBrowserRouter([
  {
    path: "/",
    Component: Shell,
    children: [
      { index: true,              Component: Dashboard },
      { path: "calendar",         Component: Calendar },
      { path: "transactions",     Component: TransactionHistory },
      { path: "new",              Component: NewTransaction },
      { path: "accounts",         Component: Accounts },
      { path: "categories",       Component: Categories },
      { path: "budgets",          Component: Budgets },
      { path: "tools",            Component: Tools },
      { path: "settings",         Component: Settings },
      { path: "*",                Component: NotFound },
    ],
  },
]);
