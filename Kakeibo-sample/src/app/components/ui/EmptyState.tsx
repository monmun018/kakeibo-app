import { ReactNode } from "react";
import { C } from "../../data/mockData";

interface Props {
  icon?: string;
  title: string;
  desc?: string;
  action?: ReactNode;
}

export function EmptyState({ icon = "📭", title, desc, action }: Props) {
  return (
    <div style={{
      display: "flex", flexDirection: "column", alignItems: "center",
      justifyContent: "center", padding: "48px 24px", textAlign: "center", gap: 12,
    }}>
      <div style={{ fontSize: 40, lineHeight: 1 }}>{icon}</div>
      <div style={{ fontSize: 15, fontWeight: 700, color: C.textBase }}>{title}</div>
      {desc && <p style={{ margin: 0, fontSize: 13, color: C.textMuted, maxWidth: 280, lineHeight: 1.6 }}>{desc}</p>}
      {action && <div style={{ marginTop: 4 }}>{action}</div>}
    </div>
  );
}

export function LoadingState() {
  return (
    <div style={{ display: "flex", flexDirection: "column", gap: 12, padding: 24 }}>
      {[1,2,3,4].map(i => (
        <div key={i} style={{ height: 56, borderRadius: 10, background: C.bgSubtle, animation: "pulse 1.5s infinite" }} />
      ))}
      <style>{`@keyframes pulse { 0%,100%{opacity:1} 50%{opacity:0.5} }`}</style>
    </div>
  );
}

export function ErrorState({ message }: { message?: string }) {
  return (
    <EmptyState
      icon="⚠️"
      title="Đã xảy ra lỗi"
      desc={message || "Không thể tải dữ liệu. Vui lòng thử lại."}
      action={
        <button
          onClick={() => window.location.reload()}
          style={{ padding: "8px 18px", borderRadius: 8, border: "none", background: C.p700, color: "#fff", fontSize: 13, fontWeight: 700, cursor: "pointer" }}
        >
          Thử lại
        </button>
      }
    />
  );
}
