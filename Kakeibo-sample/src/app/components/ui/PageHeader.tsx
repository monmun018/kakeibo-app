import { ReactNode } from "react";
import { C } from "../../data/mockData";

interface Props {
  title: string;
  subtitle?: string;
  actions?: ReactNode;
}

export function PageHeader({ title, subtitle, actions }: Props) {
  return (
    <div style={{
      padding: "20px 24px 16px",
      borderBottom: `1px solid ${C.borderSubtle}`,
      display: "flex", alignItems: "center", justifyContent: "space-between",
      background: C.surfaceDefault, flexShrink: 0,
      position: "sticky", top: 0, zIndex: 20,
    }}>
      <div>
        <h1 style={{ margin: 0, fontSize: 18, fontWeight: 800, color: C.textStrong, lineHeight: 1.2 }}>{title}</h1>
        {subtitle && <p style={{ margin: "3px 0 0", fontSize: 12, color: C.textMuted }}>{subtitle}</p>}
      </div>
      {actions && <div style={{ display: "flex", gap: 8, alignItems: "center" }}>{actions}</div>}
    </div>
  );
}
