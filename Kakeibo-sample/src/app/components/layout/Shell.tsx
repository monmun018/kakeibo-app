import { NavLink, Outlet, useNavigate } from "react-router";
import { useState } from "react";
import {
  LayoutDashboard, CalendarDays, List, CreditCard,
  Tag, PieChart, Wrench, Settings, Plus, ChevronLeft, ChevronRight,
} from "lucide-react";
import { C } from "../../data/mockData";

const NAV = [
  { path: "/", icon: LayoutDashboard, label: "Dashboard" },
  { path: "/calendar", icon: CalendarDays, label: "Lịch" },
  { path: "/transactions", icon: List, label: "Lịch sử" },
  { path: "/accounts", icon: CreditCard, label: "Tài khoản" },
  { path: "/categories", icon: Tag, label: "Danh mục" },
  { path: "/budgets", icon: PieChart, label: "Ngân sách" },
  { path: "/tools", icon: Wrench, label: "Công cụ" },
  { path: "/settings", icon: Settings, label: "Cài đặt" },
];

export function Shell() {
  const navigate = useNavigate();
  const [collapsed, setCollapsed] = useState(false);

  return (
    <div style={{ display: "flex", height: "100dvh", background: C.bgCanvas, fontFamily: "'Plus Jakarta Sans', Inter, system-ui, sans-serif" }}>
      {/* ── Desktop Sidebar ─────────────────────────────── */}
      <aside
        className="hidden md:flex"
        style={{
          flexDirection: "column",
          width: collapsed ? 60 : 220,
          flexShrink: 0,
          background: C.surfaceDefault,
          borderRight: `1px solid ${C.borderSubtle}`,
          transition: "width 0.2s ease",
          overflow: "hidden",
          zIndex: 30,
        }}
      >
        {/* Logo */}
        <div style={{ padding: collapsed ? "18px 14px" : "18px 16px", display: "flex", alignItems: "center", gap: 10, borderBottom: `1px solid ${C.borderSubtle}`, flexShrink: 0 }}>
          <div style={{ width: 32, height: 32, borderRadius: 9, background: `linear-gradient(135deg, ${C.p800} 0%, ${C.p500} 100%)`, display: "flex", alignItems: "center", justifyContent: "center", color: "#fff", fontSize: 14, fontWeight: 800, flexShrink: 0, boxShadow: `0 2px 8px ${C.p700}44` }}>K</div>
          {!collapsed && (
            <div style={{ overflow: "hidden" }}>
              <div style={{ fontSize: 14, fontWeight: 800, color: C.textStrong, whiteSpace: "nowrap" }}>Kakeibo</div>
              <div style={{ fontSize: 10, color: C.textMuted, whiteSpace: "nowrap" }}>Quản lý tài chính</div>
            </div>
          )}
        </div>

        {/* Nav */}
        <nav style={{ flex: 1, padding: "10px 8px", overflowY: "auto", overflowX: "hidden" }}>
          {NAV.map(({ path, icon: Icon, label }) => (
            <NavLink
              key={path}
              to={path}
              end={path === "/"}
              style={({ isActive }) => ({
                display: "flex", alignItems: "center", gap: 10,
                padding: collapsed ? "9px 14px" : "9px 12px",
                borderRadius: 8, marginBottom: 2,
                background: isActive ? C.p100 : "transparent",
                color: isActive ? C.p800 : C.textMuted,
                textDecoration: "none", fontWeight: isActive ? 700 : 500,
                fontSize: 13, transition: "all 0.12s", whiteSpace: "nowrap",
              })}
            >
              <Icon size={16} style={{ flexShrink: 0 }} />
              {!collapsed && label}
            </NavLink>
          ))}
        </nav>

        {/* Bottom */}
        <div style={{ padding: "10px 8px", borderTop: `1px solid ${C.borderSubtle}`, flexShrink: 0 }}>
          {/* New Transaction CTA */}
          <button
            onClick={() => navigate("/new")}
            style={{
              width: "100%", display: "flex", alignItems: "center", justifyContent: collapsed ? "center" : "flex-start",
              gap: 8, padding: collapsed ? "10px" : "10px 12px",
              borderRadius: 10, border: "none",
              background: `linear-gradient(135deg, ${C.p800} 0%, ${C.p500} 100%)`,
              color: "#fff", fontSize: 13, fontWeight: 700, cursor: "pointer",
              boxShadow: `0 2px 10px ${C.p700}40`, marginBottom: 10,
            }}
          >
            <Plus size={16} />
            {!collapsed && "Ghi giao dịch"}
          </button>

          {/* User + collapse */}
          <div style={{ display: "flex", alignItems: "center", gap: 8, padding: "6px 4px" }}>
            <div style={{ width: 28, height: 28, borderRadius: 999, background: C.p100, border: `1px solid ${C.p300}`, display: "flex", alignItems: "center", justifyContent: "center", fontSize: 11, fontWeight: 800, color: C.p900, flexShrink: 0 }}>T</div>
            {!collapsed && <div style={{ flex: 1, minWidth: 0 }}><div style={{ fontSize: 12, fontWeight: 700, color: C.textBase, overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>Người dùng</div><div style={{ fontSize: 10, color: C.textMuted }}>Tài khoản miễn phí</div></div>}
            <button onClick={() => setCollapsed(!collapsed)} style={{ border: "none", background: "transparent", cursor: "pointer", color: C.textMuted, padding: 4, borderRadius: 6, display: "flex", flexShrink: 0 }}>
              {collapsed ? <ChevronRight size={14}/> : <ChevronLeft size={14}/>}
            </button>
          </div>
        </div>
      </aside>

      {/* ── Main content ─────────────────────────────────── */}
      <main style={{ flex: 1, overflowY: "auto", display: "flex", flexDirection: "column" }}>
        <Outlet />
      </main>

      {/* ── Mobile Bottom Nav ─────────────────────────────── */}
      <nav
        className="flex md:hidden"
        style={{
          position: "fixed", bottom: 0, left: 0, right: 0,
          background: "rgba(255,255,255,0.96)", backdropFilter: "blur(12px)",
          borderTop: `1px solid ${C.borderSubtle}`,
          display: "flex", zIndex: 50,
          paddingBottom: "env(safe-area-inset-bottom, 0px)",
        }}
      >
        {NAV.slice(0, 4).map(({ path, icon: Icon, label }) => (
          <NavLink
            key={path}
            to={path}
            end={path === "/"}
            style={({ isActive }) => ({
              flex: 1, display: "flex", flexDirection: "column", alignItems: "center",
              justifyContent: "center", padding: "8px 4px", gap: 3,
              color: isActive ? C.p700 : C.textMuted,
              textDecoration: "none", fontSize: 10, fontWeight: isActive ? 700 : 500,
            })}
          >
            <Icon size={20} />
            {label}
          </NavLink>
        ))}
        {/* Center FAB */}
        <button
          onClick={() => navigate("/new")}
          style={{
            flex: 1, display: "flex", flexDirection: "column", alignItems: "center",
            justifyContent: "center", border: "none", background: "transparent",
            cursor: "pointer", gap: 3, padding: "4px",
          }}
        >
          <div style={{ width: 40, height: 40, borderRadius: 999, background: `linear-gradient(135deg, ${C.p800} 0%, ${C.p500} 100%)`, display: "flex", alignItems: "center", justifyContent: "center", boxShadow: `0 3px 12px ${C.p700}50` }}>
            <Plus size={20} color="#fff" />
          </div>
        </button>
        {NAV.slice(4, 8).map(({ path, icon: Icon, label }) => (
          <NavLink
            key={path}
            to={path}
            style={({ isActive }) => ({
              flex: 1, display: "flex", flexDirection: "column", alignItems: "center",
              justifyContent: "center", padding: "8px 4px", gap: 3,
              color: isActive ? C.p700 : C.textMuted,
              textDecoration: "none", fontSize: 10, fontWeight: isActive ? 700 : 500,
            })}
          >
            <Icon size={20} />
            {label}
          </NavLink>
        ))}
      </nav>

      {/* Mobile spacer for bottom nav */}
      <div className="flex md:hidden" style={{ position: "fixed", bottom: 0, height: 64, width: "100%", pointerEvents: "none" }} />
    </div>
  );
}