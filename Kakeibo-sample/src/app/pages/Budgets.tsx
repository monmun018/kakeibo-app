import { useState, useMemo } from "react";
import { RadialBarChart, RadialBar, ResponsiveContainer, Tooltip } from "recharts";
import { Edit2, Check, X, Plus } from "lucide-react";
import { useApp } from "../context/AppContext";
import { C, fmtVND, fmtVNDShort } from "../data/mockData";
import { EmptyState } from "../components/ui/EmptyState";

export default function Budgets() {
  const { categories, transactions, budgets, setBudget, removeBudget } = useApp();
  const [month, setMonth] = useState(4);
  const [year] = useState(2026);
  const [editId, setEditId] = useState<string | null>(null);
  const [editVal, setEditVal] = useState("");
  const [showAdd, setShowAdd] = useState(false);
  const [addCatId, setAddCatId] = useState("");
  const [addLimit, setAddLimit] = useState("");

  const MONTHS = ["Tháng 1","Tháng 2","Tháng 3","Tháng 4","Tháng 5","Tháng 6","Tháng 7","Tháng 8","Tháng 9","Tháng 10","Tháng 11","Tháng 12"];

  const monthTx = transactions.filter(t => {
    const d = new Date(t.date);
    return d.getFullYear() === year && d.getMonth() + 1 === month;
  });

  const budgetStats = useMemo(() => {
    return budgets.map(b => {
      const cat = categories.find(c => c.id === b.categoryId);
      const spent = monthTx.filter(t => t.type === "expense" && t.categoryId === b.categoryId).reduce((s, t) => s + t.amount, 0);
      const pct = Math.min(100, Math.round((spent / b.limit) * 100));
      const remaining = b.limit - spent;
      return { cat, spent, limit: b.limit, pct, remaining, categoryId: b.categoryId };
    }).filter(b => b.cat).sort((a, b) => b.pct - a.pct);
  }, [budgets, monthTx, categories]);

  const totalBudget = budgets.reduce((s, b) => s + b.limit, 0);
  const totalSpent = budgetStats.reduce((s, b) => s + b.spent, 0);
  const totalPct = totalBudget > 0 ? Math.min(100, Math.round(totalSpent / totalBudget * 100)) : 0;
  const overCount = budgetStats.filter(b => b.pct >= 100).length;
  const warnCount = budgetStats.filter(b => b.pct >= 80 && b.pct < 100).length;

  const availableCats = categories.filter(c => c.type === "expense" && !budgets.find(b => b.categoryId === c.id));

  function saveEdit(categoryId: string) {
    const val = Number(editVal.replace(/\D/g, ""));
    if (val > 0) setBudget(categoryId, val);
    setEditId(null);
  }

  function handleAdd() {
    if (!addCatId || !addLimit) return;
    setBudget(addCatId, Number(addLimit.replace(/\D/g, "")));
    setAddCatId(""); setAddLimit(""); setShowAdd(false);
  }

  const gaugeData = [{ value: totalPct, fill: totalPct >= 100 ? C.e600 : totalPct >= 80 ? C.a500 : C.p500 }];

  return (
    <div style={{ minHeight: "100%", background: C.bgCanvas, paddingBottom: 80 }}>
      {/* Header */}
      <div style={{ background: C.surfaceDefault, borderBottom: `1px solid ${C.borderSubtle}`, padding: "16px 20px", position: "sticky", top: 0, zIndex: 20 }}>
        <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between", marginBottom: 12 }}>
          <h1 style={{ margin: 0, fontSize: 18, fontWeight: 800, color: C.textStrong }}>Ngân sách</h1>
          <div style={{ display: "flex", gap: 8 }}>
            <select value={month} onChange={e => setMonth(Number(e.target.value))} style={{ padding: "6px 10px", borderRadius: 8, border: `1px solid ${C.borderDefault}`, background: C.bgSubtle, fontSize: 12, color: C.textBase, outline: "none", fontFamily: "inherit" }}>
              {MONTHS.map((m, i) => <option key={i+1} value={i+1}>{m}</option>)}
            </select>
            {availableCats.length > 0 && (
              <button onClick={() => setShowAdd(!showAdd)} style={{ display: "flex", alignItems: "center", gap: 5, padding: "6px 12px", borderRadius: 8, border: "none", background: `linear-gradient(135deg,${C.p800},${C.p500})`, color: "#fff", fontSize: 12, fontWeight: 700, cursor: "pointer" }}>
                <Plus size={13}/> Thêm
              </button>
            )}
          </div>
        </div>
      </div>

      <div style={{ padding: "16px" }}>
        {/* Overall gauge */}
        <div style={{ background: C.surfaceDefault, borderRadius: 14, border: `1px solid ${C.borderDefault}`, padding: "20px 16px", marginBottom: 16, boxShadow: "0 2px 12px rgba(17,19,18,0.05)", display: "flex", alignItems: "center", gap: 0 }}>
          <div style={{ width: 140, height: 120, flexShrink: 0 }}>
            <ResponsiveContainer width="100%" height="100%">
              <RadialBarChart cx="50%" cy="70%" innerRadius="55%" outerRadius="90%" barSize={12} data={gaugeData} startAngle={180} endAngle={0}>
                <RadialBar dataKey="value" background={{ fill: C.bgSubtle }} />
              </RadialBarChart>
            </ResponsiveContainer>
          </div>
          <div style={{ flex: 1 }}>
            <div style={{ fontSize: 11, color: C.textMuted, fontWeight: 600, textTransform: "uppercase", letterSpacing: "0.05em" }}>{MONTHS[month-1]} {year}</div>
            <div style={{ fontSize: 28, fontWeight: 800, color: totalPct >= 100 ? C.e700 : totalPct >= 80 ? C.a700 : C.p700, letterSpacing: "-0.04em", margin: "4px 0" }}>{totalPct}%</div>
            <div style={{ fontSize: 12, color: C.textMuted }}>ngân sách đã dùng</div>
            <div style={{ marginTop: 8, display: "flex", gap: 12 }}>
              <div>
                <div style={{ fontSize: 10, color: C.textMuted }}>Đã chi</div>
                <div style={{ fontSize: 14, fontWeight: 700, color: C.e700 }}>−{fmtVNDShort(totalSpent)}</div>
              </div>
              <div>
                <div style={{ fontSize: 10, color: C.textMuted }}>Tổng NS</div>
                <div style={{ fontSize: 14, fontWeight: 700, color: C.textBase }}>{fmtVNDShort(totalBudget)}</div>
              </div>
              <div>
                <div style={{ fontSize: 10, color: C.textMuted }}>Còn lại</div>
                <div style={{ fontSize: 14, fontWeight: 700, color: C.s600 }}>{fmtVNDShort(Math.max(0, totalBudget - totalSpent))}</div>
              </div>
            </div>
          </div>
        </div>

        {/* Alert badges */}
        {(overCount > 0 || warnCount > 0) && (
          <div style={{ display: "flex", gap: 8, marginBottom: 14 }}>
            {overCount > 0 && (
              <div style={{ padding: "6px 12px", borderRadius: 8, background: C.e100, border: `1px solid ${C.e200 || "#f8cece"}`, color: C.e900, fontSize: 12, fontWeight: 700 }}>
                ⚠ {overCount} danh mục vượt ngân sách
              </div>
            )}
            {warnCount > 0 && (
              <div style={{ padding: "6px 12px", borderRadius: 8, background: C.a100, border: `1px solid ${C.a400}`, color: C.a900, fontSize: 12, fontWeight: 700 }}>
                ⚡ {warnCount} danh mục sắp hết
              </div>
            )}
          </div>
        )}

        {/* Add budget */}
        {showAdd && availableCats.length > 0 && (
          <div style={{ background: C.surfaceDefault, borderRadius: 14, border: `1px solid ${C.p200}`, padding: "16px", marginBottom: 14, boxShadow: `0 4px 16px ${C.p700}12` }}>
            <div style={{ fontSize: 13, fontWeight: 700, color: C.textBase, marginBottom: 12 }}>Thêm ngân sách</div>
            <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 10, marginBottom: 10 }}>
              <div>
                <label style={{ fontSize: 10, fontWeight: 700, color: C.textMuted, display: "block", marginBottom: 4 }}>Danh mục</label>
                <select value={addCatId} onChange={e => setAddCatId(e.target.value)} style={{ width: "100%", padding: "8px 10px", borderRadius: 8, border: `1px solid ${C.borderDefault}`, background: C.bgSubtle, fontSize: 13, color: C.textBase, outline: "none", fontFamily: "inherit" }}>
                  <option value="">Chọn danh mục...</option>
                  {availableCats.map(c => <option key={c.id} value={c.id}>{c.emoji} {c.name}</option>)}
                </select>
              </div>
              <div>
                <label style={{ fontSize: 10, fontWeight: 700, color: C.textMuted, display: "block", marginBottom: 4 }}>Hạn mức (VNĐ)</label>
                <input value={addLimit} onChange={e => setAddLimit(e.target.value)} type="number" placeholder="0" style={{ width: "100%", padding: "8px 10px", borderRadius: 8, border: `1px solid ${C.borderDefault}`, background: C.bgSubtle, fontSize: 13, color: C.textBase, outline: "none", fontFamily: "inherit", boxSizing: "border-box" }} />
              </div>
            </div>
            <div style={{ display: "flex", gap: 8 }}>
              <button onClick={handleAdd} style={{ flex: 1, padding: "9px", borderRadius: 8, border: "none", background: `linear-gradient(135deg,${C.p800},${C.p500})`, color: "#fff", fontSize: 13, fontWeight: 700, cursor: "pointer" }}>Thêm</button>
              <button onClick={() => setShowAdd(false)} style={{ padding: "9px 14px", borderRadius: 8, border: `1px solid ${C.borderDefault}`, background: "transparent", color: C.textMuted, fontSize: 13, cursor: "pointer" }}>Hủy</button>
            </div>
          </div>
        )}

        {/* Budget list */}
        {budgetStats.length === 0 ? (
          <EmptyState icon="📊" title="Chưa có ngân sách" desc="Thiết lập ngân sách cho từng danh mục để kiểm soát chi tiêu tốt hơn." />
        ) : (
          <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
            {budgetStats.map(b => (
              <div key={b.categoryId} style={{ background: C.surfaceDefault, borderRadius: 12, border: `2px solid ${b.pct >= 100 ? C.e200 || "#f8cece" : b.pct >= 80 ? C.a400 : C.borderDefault}`, padding: "14px 16px", boxShadow: "0 1px 6px rgba(17,19,18,0.04)" }}>
                <div style={{ display: "flex", alignItems: "center", gap: 10, marginBottom: 10 }}>
                  <div style={{ width: 36, height: 36, borderRadius: 10, background: (b.cat?.color || C.p500) + "20", display: "flex", alignItems: "center", justifyContent: "center", fontSize: 18, flexShrink: 0 }}>{b.cat?.emoji}</div>
                  <div style={{ flex: 1 }}>
                    <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                      <span style={{ fontSize: 13, fontWeight: 700, color: C.textBase }}>{b.cat?.name}</span>
                      <div style={{ display: "flex", alignItems: "center", gap: 6 }}>
                        {b.pct >= 100 && <span style={{ fontSize: 10, padding: "2px 7px", borderRadius: 999, background: C.e100, color: C.e900, fontWeight: 700 }}>Vượt NS</span>}
                        {b.pct >= 80 && b.pct < 100 && <span style={{ fontSize: 10, padding: "2px 7px", borderRadius: 999, background: C.a100, color: C.a900, fontWeight: 700 }}>Sắp hết</span>}
                        <span style={{ fontSize: 13, fontWeight: 800, color: b.pct >= 100 ? C.e700 : b.pct >= 80 ? C.a700 : C.textBase }}>{b.pct}%</span>
                      </div>
                    </div>
                  </div>
                </div>

                {/* Progress bar */}
                <div style={{ height: 8, borderRadius: 999, background: C.bgSubtle, overflow: "hidden", marginBottom: 8 }}>
                  <div style={{ height: "100%", width: `${b.pct}%`, borderRadius: 999, background: b.pct >= 100 ? `linear-gradient(90deg, ${C.e700}, ${C.e500})` : b.pct >= 80 ? `linear-gradient(90deg, ${C.a600}, ${C.a400})` : `linear-gradient(90deg, ${C.p700}, ${C.p400})`, transition: "width 0.4s ease" }}/>
                </div>

                {/* Numbers */}
                <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                  <div style={{ display: "flex", gap: 16 }}>
                    <div>
                      <div style={{ fontSize: 10, color: C.textMuted }}>Đã chi</div>
                      <div style={{ fontSize: 13, fontWeight: 700, color: C.e700 }}>−{fmtVNDShort(b.spent)}</div>
                    </div>
                    <div>
                      <div style={{ fontSize: 10, color: C.textMuted }}>Còn lại</div>
                      <div style={{ fontSize: 13, fontWeight: 700, color: b.remaining >= 0 ? C.s600 : C.e700 }}>
                        {b.remaining >= 0 ? fmtVNDShort(b.remaining) : `−${fmtVNDShort(Math.abs(b.remaining))}`}
                      </div>
                    </div>
                  </div>

                  {/* Edit controls */}
                  {editId === b.categoryId ? (
                    <div style={{ display: "flex", alignItems: "center", gap: 6 }}>
                      <input value={editVal} onChange={e => setEditVal(e.target.value)} type="number" style={{ width: 80, padding: "4px 8px", borderRadius: 6, border: `1px solid ${C.p400}`, background: C.p50, fontSize: 12, color: C.textBase, outline: "none", fontFamily: "inherit" }} />
                      <button onClick={() => saveEdit(b.categoryId)} style={{ border: "none", background: C.p100, borderRadius: 6, padding: "5px 7px", cursor: "pointer", color: C.p900, display: "flex" }}><Check size={12}/></button>
                      <button onClick={() => setEditId(null)} style={{ border: "none", background: C.e100, borderRadius: 6, padding: "5px 7px", cursor: "pointer", color: C.e900, display: "flex" }}><X size={12}/></button>
                    </div>
                  ) : (
                    <div style={{ display: "flex", alignItems: "center", gap: 6 }}>
                      <div style={{ textAlign: "right" }}>
                        <div style={{ fontSize: 10, color: C.textMuted }}>Hạn mức</div>
                        <div style={{ fontSize: 13, fontWeight: 700, color: C.textMuted }}>{fmtVNDShort(b.limit)}</div>
                      </div>
                      <button onClick={() => { setEditId(b.categoryId); setEditVal(String(b.limit)); }} style={{ border: "none", background: C.bgSubtle, borderRadius: 6, padding: "5px 7px", cursor: "pointer", color: C.textMuted, display: "flex" }}><Edit2 size={12}/></button>
                      <button onClick={() => removeBudget(b.categoryId)} style={{ border: "none", background: C.e100, borderRadius: 6, padding: "5px 7px", cursor: "pointer", color: C.e900, display: "flex" }}><X size={12}/></button>
                    </div>
                  )}
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
}
