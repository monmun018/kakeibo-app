import { useState, ElementType, ReactNode } from "react";
import { Shield, Moon, ChevronRight, Check, CreditCard } from "lucide-react";
import { C } from "../data/mockData";

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <div style={{ marginBottom: 20 }}>
      <div style={{ fontSize: 11, fontWeight: 700, color: C.textMuted, textTransform: "uppercase", letterSpacing: "0.06em", padding: "0 4px", marginBottom: 8 }}>{title}</div>
      <div style={{ background: C.surfaceDefault, borderRadius: 14, border: `1px solid ${C.borderDefault}`, overflow: "hidden", boxShadow: "0 1px 6px rgba(17,19,18,0.04)" }}>
        {children}
      </div>
    </div>
  );
}

function Row({ icon: Icon, emoji, label, value, onClick, toggle, toggled, last = false }: {
  icon?: ElementType; emoji?: string; label: string; value?: string;
  onClick?: () => void; toggle?: boolean; toggled?: boolean; last?: boolean;
}) {
  return (
    <div onClick={onClick} style={{ display: "flex", alignItems: "center", gap: 12, padding: "13px 16px", borderBottom: last ? "none" : `1px solid ${C.borderSubtle}`, cursor: onClick ? "pointer" : "default" }}>
      <div style={{ width: 32, height: 32, borderRadius: 9, background: C.bgSubtle, display: "flex", alignItems: "center", justifyContent: "center", flexShrink: 0 }}>
        {emoji ? <span style={{ fontSize: 16 }}>{emoji}</span> : Icon ? <Icon size={15} style={{ color: C.textMuted }} /> : null}
      </div>
      <div style={{ flex: 1 }}>
        <div style={{ fontSize: 13, fontWeight: 600, color: C.textBase }}>{label}</div>
        {value && <div style={{ fontSize: 11, color: C.textMuted, marginTop: 1 }}>{value}</div>}
      </div>
      {toggle ? (
        <div
          onClick={e => { e.stopPropagation(); onClick && onClick(); }}
          style={{ width: 42, height: 24, borderRadius: 999, background: toggled ? C.p500 : C.bgEmphasis, cursor: "pointer", position: "relative", transition: "background 0.2s", flexShrink: 0 }}
        >
          <div style={{ position: "absolute", top: 3, left: toggled ? 21 : 3, width: 18, height: 18, borderRadius: 999, background: "#fff", transition: "left 0.2s", boxShadow: "0 1px 4px rgba(0,0,0,0.15)" }}/>
        </div>
      ) : onClick ? (
        <ChevronRight size={14} style={{ color: C.textMuted, flexShrink: 0 }}/>
      ) : value ? null : null}
    </div>
  );
}

export default function Settings() {
  const [notifications, setNotifications] = useState({ budget: true, daily: false, weekly: true, overdue: true });
  const [currency, setCurrency] = useState("VND");
  const [language, setLanguage] = useState("vi");
  const [darkMode, setDarkMode] = useState(false);
  const [saved, setSaved] = useState(false);

  const currencies = ["VND","USD","EUR","JPY","SGD","THB"];
  const [showCurrency, setShowCurrency] = useState(false);

  function handleSave() {
    setSaved(true);
    setTimeout(() => setSaved(false), 2000);
  }

  return (
    <div style={{ minHeight: "100%", background: C.bgCanvas, paddingBottom: 80 }}>
      {/* Header */}
      <div style={{ background: C.surfaceDefault, borderBottom: `1px solid ${C.borderSubtle}`, padding: "16px 20px", position: "sticky", top: 0, zIndex: 20 }}>
        <h1 style={{ margin: "0 0 3px", fontSize: 18, fontWeight: 800, color: C.textStrong }}>Cài đặt</h1>
        <p style={{ margin: 0, fontSize: 12, color: C.textMuted }}>Tùy chỉnh ứng dụng theo nhu cầu của bạn</p>
      </div>

      <div style={{ padding: "16px", maxWidth: 600, margin: "0 auto" }}>
        {/* Profile card */}
        <div style={{ background: `linear-gradient(135deg, ${C.p800} 0%, ${C.p500} 100%)`, borderRadius: 16, padding: "20px", marginBottom: 20, boxShadow: `0 4px 20px ${C.p700}40`, display: "flex", alignItems: "center", gap: 14 }}>
          <div style={{ width: 56, height: 56, borderRadius: 999, background: "rgba(255,255,255,0.2)", border: "2px solid rgba(255,255,255,0.4)", display: "flex", alignItems: "center", justifyContent: "center", fontSize: 22, fontWeight: 800, color: "#fff" }}>T</div>
          <div style={{ flex: 1 }}>
            <div style={{ fontSize: 16, fontWeight: 800, color: "#fff" }}>Người dùng</div>
            <div style={{ fontSize: 12, color: "rgba(255,255,255,0.7)", marginTop: 2 }}>user@example.com</div>
            <div style={{ fontSize: 11, marginTop: 6, padding: "3px 10px", background: "rgba(255,255,255,0.15)", borderRadius: 999, color: "rgba(255,255,255,0.9)", display: "inline-block", fontWeight: 600 }}>🆓 Tài khoản miễn phí</div>
          </div>
          <button style={{ padding: "7px 14px", borderRadius: 8, border: "1px solid rgba(255,255,255,0.4)", background: "transparent", color: "#fff", fontSize: 12, fontWeight: 700, cursor: "pointer" }}>Sửa</button>
        </div>

        {/* Preferences */}
        <Section title="Tùy chỉnh">
          <Row emoji="💱" label="Đơn vị tiền tệ" value={currency} onClick={() => setShowCurrency(!showCurrency)} />
          {showCurrency && (
            <div style={{ padding: "8px 16px 12px", borderBottom: `1px solid ${C.borderSubtle}`, display: "flex", flexWrap: "wrap", gap: 7 }}>
              {currencies.map(c => (
                <button key={c} onClick={() => { setCurrency(c); setShowCurrency(false); }} style={{ padding: "5px 14px", borderRadius: 999, border: `1px solid ${currency === c ? C.p400 : C.borderDefault}`, background: currency === c ? C.p50 : "transparent", color: currency === c ? C.p900 : C.textBase, fontSize: 12, fontWeight: currency === c ? 700 : 500, cursor: "pointer" }}>
                  {currency === c && <Check size={11} style={{ display: "inline", marginRight: 4, verticalAlign: "middle" }}/>}{c}
                </button>
              ))}
            </div>
          )}
          <Row emoji="🌐" label="Ngôn ngữ" value={language === "vi" ? "Tiếng Việt" : "English"} onClick={() => setLanguage(l => l === "vi" ? "en" : "vi")} />
          <Row icon={Moon} label="Giao diện tối" toggle toggled={darkMode} onClick={() => setDarkMode(!darkMode)} last />
        </Section>

        {/* Notifications */}
        <Section title="Thông báo">
          <Row emoji="📊" label="Cảnh báo vượt ngân sách" value="Khi chi tiêu vượt hạn mức" toggle toggled={notifications.budget} onClick={() => setNotifications(n => ({...n, budget: !n.budget}))} />
          <Row emoji="🌅" label="Nhắc nhở ghi giao dịch" value="Hàng ngày lúc 21:00" toggle toggled={notifications.daily} onClick={() => setNotifications(n => ({...n, daily: !n.daily}))} />
          <Row emoji="📅" label="Tóm tắt hàng tuần" value="Mỗi Chủ nhật" toggle toggled={notifications.weekly} onClick={() => setNotifications(n => ({...n, weekly: !n.weekly}))} />
          <Row emoji="⚡" label="Nhắc nhở thẻ tín dụng" value="5 ngày trước ngày đáo hạn" toggle toggled={notifications.overdue} onClick={() => setNotifications(n => ({...n, overdue: !n.overdue}))} last />
        </Section>

        {/* Security */}
        <Section title="Bảo mật">
          <Row icon={Shield} label="Đổi mật khẩu" onClick={() => alert("Tính năng đang phát triển!")} />
          <Row emoji="🔑" label="Xác thực hai yếu tố" value="Chưa bật" onClick={() => alert("Tính năng đang phát triển!")} />
          <Row emoji="📱" label="Khoá ứng dụng" value="Face ID / Touch ID" toggle toggled={false} onClick={() => alert("Tính năng đang phát triển!")} last />
        </Section>

        {/* Data */}
        <Section title="Dữ liệu & Tài khoản">
          <Row icon={CreditCard} label="Nâng cấp Premium" value="Mở khoá tất cả tính năng" onClick={() => alert("Tính năng đang phát triển!")} />
          <Row emoji="📤" label="Xuất dữ liệu" onClick={() => alert("Chuyển sang Công cụ để xuất dữ liệu.")} />
          <Row emoji="🗑️" label="Xóa tài khoản" value="Không thể hoàn tác" onClick={() => { if (confirm("Bạn chắc chắn muốn xóa tài khoản?")) alert("Đã hủy (demo)."); }} last />
        </Section>

        {/* About */}
        <Section title="Thông tin">
          <Row emoji="📋" label="Phiên bản" value="Kakeibo v1.0.0 (Demo)" />
          <Row emoji="📜" label="Điều khoản sử dụng" onClick={() => {}} />
          <Row emoji="🔒" label="Chính sách quyền riêng tư" onClick={() => {}} last />
        </Section>

        {/* Save button */}
        <button onClick={handleSave} style={{ width: "100%", padding: "14px", borderRadius: 12, border: "none", background: saved ? C.s600 : `linear-gradient(135deg, ${C.p800} 0%, ${C.p500} 100%)`, color: "#fff", fontSize: 14, fontWeight: 700, cursor: "pointer", boxShadow: `0 3px 14px ${C.p700}40`, transition: "background 0.2s", marginBottom: 8 }}>
          {saved ? "✓ Đã lưu cài đặt" : "Lưu cài đặt"}
        </button>
      </div>
    </div>
  );
}