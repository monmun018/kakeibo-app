import { useMemo, ReactNode, CSSProperties } from "react";
import { Link } from "react-router";
import {
  AreaChart, Area, BarChart, Bar, PieChart, Pie, Cell,
  XAxis, YAxis, Tooltip, ResponsiveContainer,
} from "recharts";
import { ArrowUpRight, ArrowDownLeft, TrendingUp, Plus, ChevronRight } from "lucide-react";
import { useApp } from "../context/AppContext";
import { C, fmtVND, fmtVNDShort } from "../data/mockData";
import { TxItem } from "../components/ui/TxItem";

const MONTH = 4; const YEAR = 2026;

function card(children: ReactNode, style?: CSSProperties) {
  return (
    <div style={{ background: C.surfaceDefault, borderRadius: 14, border: `1px solid ${C.borderDefault}`, boxShadow: "0 2px 12px rgba(17,19,18,0.05)", ...style }}>
      {children}
    </div>
  );
}

export default function Dashboard() {
  const { transactions, accounts, categories, budgets } = useApp();

  const monthTx = transactions.filter(t => {
    const d = new Date(t.date);
    return d.getFullYear() === YEAR && d.getMonth() + 1 === MONTH;
  });

  const income = monthTx.filter(t => t.type === "income").reduce((s, t) => s + t.amount, 0);
  const expense = monthTx.filter(t => t.type === "expense").reduce((s, t) => s + t.amount, 0);
  const net = income - expense;
  const totalBalance = accounts.reduce((s, a) => s + a.balance, 0);

  // Daily cashflow for last 14 days
  const dailyData = useMemo(() => {
    const days: { label: string; income: number; expense: number }[] = [];
    for (let i = 13; i >= 0; i--) {
      const d = new Date("2026-04-13");
      d.setDate(d.getDate() - i);
      const dateStr = d.toISOString().slice(0, 10);
      const dayTx = transactions.filter(t => t.date === dateStr);
      days.push({
        label: `${d.getDate()}/${d.getMonth()+1}`,
        income: dayTx.filter(t => t.type === "income").reduce((s, t) => s + t.amount, 0),
        expense: dayTx.filter(t => t.type === "expense").reduce((s, t) => s + t.amount, 0),
      });
    }
    return days;
  }, [transactions]);

  // Spending by category
  const catSpend = useMemo(() => {
    const map: Record<string, number> = {};
    monthTx.filter(t => t.type === "expense").forEach(t => {
      map[t.categoryId] = (map[t.categoryId] || 0) + t.amount;
    });
    return Object.entries(map)
      .map(([id, amount]) => ({ cat: categories.find(c => c.id === id), amount }))
      .filter(x => x.cat)
      .sort((a, b) => b.amount - a.amount)
      .slice(0, 5);
  }, [monthTx, categories]);

  // Budget highlights
  const budgetHighlights = useMemo(() => {
    return budgets.slice(0, 4).map(b => {
      const cat = categories.find(c => c.id === b.categoryId);
      const spent = monthTx.filter(t => t.type === "expense" && t.categoryId === b.categoryId).reduce((s, t) => s + t.amount, 0);
      const pct = Math.min(100, Math.round((spent / b.limit) * 100));
      return { cat, spent, limit: b.limit, pct };
    });
  }, [budgets, monthTx, categories]);

  const recentTx = transactions.slice(0, 6);

  const today = new Date("2026-04-13");
  const greeting = today.getHours() < 12 ? "Chào buổi sáng" : today.getHours() < 18 ? "Chào buổi chiều" : "Chào buổi tối";

  return (
    <div style={{ minHeight: "100%", background: C.bgCanvas }}>
      {/* ── Hero header ── */}
      <div style={{ background: `linear-gradient(135deg, ${C.p950} 0%, ${C.p700} 100%)`, padding: "28px 24px 56px", position: "relative", overflow: "hidden" }}>
        <div style={{ position: "absolute", top: -40, right: -40, width: 200, height: 200, borderRadius: 999, background: "rgba(255,255,255,0.06)" }}/>
        <div style={{ position: "absolute", bottom: -20, right: 60, width: 120, height: 120, borderRadius: 999, background: "rgba(255,255,255,0.04)" }}/>
        <div style={{ position: "relative" }}>
          <p style={{ margin: "0 0 4px", fontSize: 13, color: `${C.p200}cc` }}>{greeting}, Người dùng 👋</p>
          <h1 style={{ margin: "0 0 20px", fontSize: 16, fontWeight: 700, color: "#fff" }}>
            Thứ Hai, 13 tháng 4 năm 2026
          </h1>
          {/* Net worth */}
          <div style={{ marginBottom: 6 }}>
            <div style={{ fontSize: 11, color: `${C.p200}aa`, letterSpacing: "0.05em", textTransform: "uppercase", fontWeight: 700 }}>Tổng tài sản ròng</div>
            <div style={{ fontSize: 36, fontWeight: 800, color: "#fff", letterSpacing: "-0.04em", marginTop: 4 }}>
              {fmtVND(totalBalance)}đ
            </div>
          </div>
          {/* Stats row */}
          <div style={{ display: "flex", gap: 16, marginTop: 16 }}>
            {[
              { label: "Thu nhập", value: income, color: C.s300, icon: "+" },
              { label: "Chi tiêu", value: expense, color: C.e400, icon: "−" },
              { label: "Tiết kiệm", value: net, color: net >= 0 ? C.p300 : C.e400, icon: net >= 0 ? "↑" : "↓" },
            ].map(s => (
              <div key={s.label} style={{ flex: 1, background: "rgba(255,255,255,0.1)", borderRadius: 10, padding: "10px 12px", backdropFilter: "blur(8px)" }}>
                <div style={{ fontSize: 10, color: "rgba(255,255,255,0.6)", fontWeight: 600, textTransform: "uppercase", letterSpacing: "0.04em" }}>{s.label}</div>
                <div style={{ fontSize: 15, fontWeight: 800, color: s.color, marginTop: 3, letterSpacing: "-0.02em" }}>
                  {s.icon}{fmtVNDShort(s.value)}
                </div>
              </div>
            ))}
          </div>
        </div>
      </div>

      <div style={{ padding: "0 16px 100px", marginTop: -24 }}>
        {/* ── Account cards ── */}
        <div style={{ display: "flex", gap: 10, overflowX: "auto", marginBottom: 16, paddingBottom: 4 }}>
          {accounts.map(acc => (
            <div key={acc.id} style={{ background: C.surfaceDefault, borderRadius: 12, border: `1px solid ${C.borderDefault}`, padding: "12px 14px", minWidth: 140, flexShrink: 0, boxShadow: "0 2px 8px rgba(17,19,18,0.05)" }}>
              <div style={{ display: "flex", alignItems: "center", gap: 6, marginBottom: 8 }}>
                <span style={{ fontSize: 16 }}>{acc.emoji}</span>
                <span style={{ fontSize: 11, color: C.textMuted, fontWeight: 600, overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>{acc.name}</span>
              </div>
              <div style={{ fontSize: 15, fontWeight: 800, color: acc.balance < 0 ? C.e700 : C.textStrong, letterSpacing: "-0.02em" }}>
                {acc.balance < 0 ? "−" : ""}{fmtVNDShort(Math.abs(acc.balance))}
              </div>
            </div>
          ))}
          <Link to="/accounts" style={{ background: C.bgSubtle, borderRadius: 12, border: `1px dashed ${C.borderDefault}`, padding: "12px 14px", minWidth: 100, flexShrink: 0, display: "flex", flexDirection: "column", alignItems: "center", justifyContent: "center", gap: 6, textDecoration: "none", color: C.textMuted }}>
            <Plus size={18} />
            <span style={{ fontSize: 11, fontWeight: 600 }}>Thêm</span>
          </Link>
        </div>

        {/* ── Cashflow Chart ── */}
        {card(
          <div style={{ padding: "16px 16px 8px" }}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 12 }}>
              <div>
                <div style={{ fontSize: 13, fontWeight: 700, color: C.textBase }}>Dòng tiền 14 ngày qua</div>
                <div style={{ fontSize: 11, color: C.textMuted }}>Thu nhập & chi tiêu theo ngày</div>
              </div>
              <TrendingUp size={16} style={{ color: C.p500 }} />
            </div>
            <ResponsiveContainer width="100%" height={140}>
              <AreaChart data={dailyData} margin={{ top: 0, right: 0, bottom: 0, left: 0 }}>
                <defs>
                  <linearGradient id="incGrad" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="5%" stopColor={C.s500} stopOpacity={0.25}/>
                    <stop offset="95%" stopColor={C.s500} stopOpacity={0}/>
                  </linearGradient>
                  <linearGradient id="expGrad" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="5%" stopColor={C.e500} stopOpacity={0.2}/>
                    <stop offset="95%" stopColor={C.e500} stopOpacity={0}/>
                  </linearGradient>
                </defs>
                <XAxis dataKey="label" tick={{ fontSize: 9, fill: C.textMuted }} tickLine={false} axisLine={false} interval={2} />
                <YAxis hide />
                <Tooltip
                  contentStyle={{ background: C.surfaceDefault, border: `1px solid ${C.borderDefault}`, borderRadius: 8, fontSize: 11 }}
                  formatter={(v: number, name: string) => [`${fmtVNDShort(v)}đ`, name === "income" ? "Thu nhập" : "Chi tiêu"]}
                  labelStyle={{ color: C.textMuted }}
                />
                <Area type="monotone" dataKey="income" stroke={C.s500} fill="url(#incGrad)" strokeWidth={2} dot={false} />
                <Area type="monotone" dataKey="expense" stroke={C.e500} fill="url(#expGrad)" strokeWidth={2} dot={false} />
              </AreaChart>
            </ResponsiveContainer>
            <div style={{ display: "flex", gap: 16, marginTop: 4, paddingLeft: 8 }}>
              {[{ label: "Thu nhập", color: C.s500 }, { label: "Chi tiêu", color: C.e500 }].map(l => (
                <div key={l.label} style={{ display: "flex", alignItems: "center", gap: 5 }}>
                  <div style={{ width: 8, height: 8, borderRadius: 999, background: l.color }}/>
                  <span style={{ fontSize: 10, color: C.textMuted, fontWeight: 600 }}>{l.label}</span>
                </div>
              ))}
            </div>
          </div>,
          { marginBottom: 12 }
        )}

        {/* ── Two column row: categories + budgets ── */}
        <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12, marginBottom: 12 }}>
          {/* Spending by category */}
          {card(
            <div style={{ padding: "16px" }}>
              <div style={{ fontSize: 13, fontWeight: 700, color: C.textBase, marginBottom: 12 }}>Chi tiêu theo danh mục</div>
              {catSpend.length === 0 ? (
                <div style={{ fontSize: 12, color: C.textMuted, textAlign: "center", padding: "16px 0" }}>Chưa có dữ liệu</div>
              ) : (
                <>
                  <ResponsiveContainer width="100%" height={110}>
                    <PieChart>
                      <Pie data={catSpend.map(x => ({ name: x.cat?.name, value: x.amount, color: x.cat?.color }))} cx="50%" cy="50%" innerRadius={28} outerRadius={50} paddingAngle={2} dataKey="value">
                        {catSpend.map((x, i) => <Cell key={i} fill={x.cat?.color || C.p500} />)}
                      </Pie>
                      <Tooltip formatter={(v: number) => `${fmtVNDShort(v)}đ`} contentStyle={{ fontSize: 11, borderRadius: 8, border: `1px solid ${C.borderDefault}` }} />
                    </PieChart>
                  </ResponsiveContainer>
                  <div style={{ display: "flex", flexDirection: "column", gap: 5, marginTop: 4 }}>
                    {catSpend.slice(0, 4).map((x, i) => (
                      <div key={i} style={{ display: "flex", alignItems: "center", gap: 6 }}>
                        <div style={{ width: 8, height: 8, borderRadius: 999, background: x.cat?.color, flexShrink: 0 }}/>
                        <span style={{ fontSize: 11, color: C.textMuted, flex: 1, overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>{x.cat?.name}</span>
                        <span style={{ fontSize: 11, fontWeight: 700, color: C.textBase }}>{fmtVNDShort(x.amount)}</span>
                      </div>
                    ))}
                  </div>
                </>
              )}
            </div>
          )}

          {/* Budget highlights */}
          {card(
            <div style={{ padding: "16px" }}>
              <div style={{ display: "flex", justifyContent: "space-between", marginBottom: 12 }}>
                <div style={{ fontSize: 13, fontWeight: 700, color: C.textBase }}>Ngân sách tháng</div>
                <Link to="/budgets" style={{ fontSize: 11, color: C.p600, fontWeight: 700, textDecoration: "none" }}>Xem thêm</Link>
              </div>
              <div style={{ display: "flex", flexDirection: "column", gap: 12 }}>
                {budgetHighlights.map((b, i) => (
                  <div key={i}>
                    <div style={{ display: "flex", justifyContent: "space-between", marginBottom: 4 }}>
                      <span style={{ fontSize: 11, fontWeight: 600, color: C.textBase }}>{b.cat?.emoji} {b.cat?.name}</span>
                      <span style={{ fontSize: 10, color: b.pct >= 90 ? C.e700 : C.textMuted, fontWeight: 700 }}>{b.pct}%</span>
                    </div>
                    <div style={{ height: 5, borderRadius: 999, background: C.bgSubtle, overflow: "hidden" }}>
                      <div style={{ height: "100%", width: `${b.pct}%`, borderRadius: 999, background: b.pct >= 90 ? C.e600 : b.pct >= 70 ? C.a500 : C.p500, transition: "width 0.3s" }}/>
                    </div>
                    <div style={{ fontSize: 10, color: C.textMuted, marginTop: 2 }}>{fmtVNDShort(b.spent)} / {fmtVNDShort(b.limit)}</div>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>

        {/* ── Recent transactions ── */}
        {card(
          <div style={{ padding: "16px 16px 4px" }}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 4 }}>
              <div style={{ fontSize: 13, fontWeight: 700, color: C.textBase }}>Giao dịch gần đây</div>
              <Link to="/transactions" style={{ display: "flex", alignItems: "center", gap: 2, fontSize: 11, color: C.p600, fontWeight: 700, textDecoration: "none" }}>
                Tất cả <ChevronRight size={13} />
              </Link>
            </div>
            {recentTx.map(tx => <TxItem key={tx.id} tx={tx} />)}
          </div>
        )}
      </div>
    </div>
  );
}