import { useState, useMemo } from "react";
import { Plus, Trash2 } from "lucide-react";
import { useApp } from "../context/AppContext";
import { C, fmtVNDShort } from "../data/mockData";

const EMOJIS = ["🍜","🚗","🛍️","💊","🎬","💡","📚","🏠","💅","📦","💰","🎁","📈","💳","💸","🏋️","🎮","✈️","🍕","☕","🎵","🐾","🌿","🏥","📱","💻","🎓","🤝"];
const COLORS = ["#ea6767","#ddbf42","#67a1eb","#31b556","#ab9121","#2a75d8","#1d8c70","#59615d","#d92e2e","#959d99","#279948","#2cb896","#ea6767","#e6cf6c"];

export default function Categories() {
  const { categories, transactions, budgets, addCategory, deleteCategory } = useApp();
  const [tab, setTab] = useState<"expense"|"income">("expense");
  const [showAdd, setShowAdd] = useState(false);
  const [newName, setNewName] = useState("");
  const [newEmoji, setNewEmoji] = useState("📦");
  const [newColor, setNewColor] = useState(COLORS[0]);

  const currentMonth = 4; const currentYear = 2026;
  const monthTx = transactions.filter(t => {
    const d = new Date(t.date);
    return d.getFullYear() === currentYear && d.getMonth() + 1 === currentMonth;
  });

  const cats = categories.filter(c => c.type === tab);

  const catStats = useMemo(() => {
    return cats.map(cat => {
      const spent = monthTx.filter(t => t.categoryId === cat.id && t.type === tab).reduce((s, t) => s + t.amount, 0);
      const budget = budgets.find(b => b.categoryId === cat.id);
      const count = monthTx.filter(t => t.categoryId === cat.id).length;
      return { cat, spent, budget: budget?.limit || 0, count };
    }).sort((a, b) => b.spent - a.spent);
  }, [cats, monthTx, budgets, tab]);

  function handleAdd() {
    if (!newName) return;
    addCategory({ name: newName, emoji: newEmoji, color: newColor, type: tab });
    setNewName(""); setShowAdd(false);
  }

  return (
    <div style={{ minHeight: "100%", background: C.bgCanvas, paddingBottom: 80 }}>
      {/* Header */}
      <div style={{ background: C.surfaceDefault, borderBottom: `1px solid ${C.borderSubtle}`, padding: "16px 20px", position: "sticky", top: 0, zIndex: 20 }}>
        <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between", marginBottom: 12 }}>
          <h1 style={{ margin: 0, fontSize: 18, fontWeight: 800, color: C.textStrong }}>Danh mục</h1>
          <button onClick={() => setShowAdd(!showAdd)} style={{ display: "flex", alignItems: "center", gap: 6, padding: "7px 14px", borderRadius: 8, border: "none", background: `linear-gradient(135deg,${C.p800},${C.p500})`, color: "#fff", fontSize: 13, fontWeight: 700, cursor: "pointer" }}>
            <Plus size={14}/> Thêm danh mục
          </button>
        </div>
        {/* Tabs */}
        <div style={{ display: "flex", background: C.bgSubtle, borderRadius: 10, padding: 3, gap: 3, width: "fit-content" }}>
          {(["expense","income"] as const).map(t => (
            <button key={t} onClick={() => setTab(t)} style={{ padding: "7px 20px", borderRadius: 8, border: "none", background: tab === t ? C.surfaceDefault : "transparent", color: tab === t ? C.textStrong : C.textMuted, fontSize: 13, fontWeight: tab === t ? 700 : 500, cursor: "pointer", boxShadow: tab === t ? "0 1px 4px rgba(0,0,0,0.08)" : "none", transition: "all 0.12s" }}>
              {t === "expense" ? "Chi tiêu" : "Thu nhập"}
            </button>
          ))}
        </div>
      </div>

      <div style={{ padding: "16px" }}>
        {/* Add form */}
        {showAdd && (
          <div style={{ background: C.surfaceDefault, borderRadius: 14, border: `1px solid ${C.p200}`, padding: "18px", marginBottom: 16, boxShadow: `0 4px 20px ${C.p700}12` }}>
            <div style={{ fontSize: 14, fontWeight: 700, color: C.textBase, marginBottom: 14 }}>
              Thêm danh mục {tab === "expense" ? "chi tiêu" : "thu nhập"}
            </div>
            <div style={{ marginBottom: 10 }}>
              <label style={{ fontSize: 10, fontWeight: 700, color: C.textMuted, textTransform: "uppercase", letterSpacing: "0.05em", display: "block", marginBottom: 5 }}>Tên danh mục</label>
              <input value={newName} onChange={e => setNewName(e.target.value)} placeholder="VD: Mua sắm online" style={{ width: "100%", padding: "9px 12px", borderRadius: 8, border: `1px solid ${C.borderDefault}`, background: C.bgSubtle, fontSize: 13, color: C.textBase, outline: "none", fontFamily: "inherit", boxSizing: "border-box" }} />
            </div>
            <div style={{ marginBottom: 10 }}>
              <label style={{ fontSize: 10, fontWeight: 700, color: C.textMuted, textTransform: "uppercase", letterSpacing: "0.05em", display: "block", marginBottom: 5 }}>Icon</label>
              <div style={{ display: "flex", flexWrap: "wrap", gap: 6 }}>
                {EMOJIS.map(e => (
                  <button key={e} onClick={() => setNewEmoji(e)} style={{ width: 36, height: 36, borderRadius: 8, border: `2px solid ${newEmoji === e ? C.p400 : C.borderDefault}`, background: newEmoji === e ? C.p50 : "transparent", fontSize: 18, cursor: "pointer" }}>{e}</button>
                ))}
              </div>
            </div>
            <div style={{ marginBottom: 14 }}>
              <label style={{ fontSize: 10, fontWeight: 700, color: C.textMuted, textTransform: "uppercase", letterSpacing: "0.05em", display: "block", marginBottom: 5 }}>Màu</label>
              <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
                {COLORS.map(col => (
                  <button key={col} onClick={() => setNewColor(col)} style={{ width: 28, height: 28, borderRadius: 999, background: col, border: `2px solid ${newColor === col ? C.textStrong : "transparent"}`, cursor: "pointer" }}/>
                ))}
              </div>
            </div>
            <div style={{ display: "flex", gap: 8 }}>
              <button onClick={handleAdd} style={{ flex: 1, padding: "10px", borderRadius: 9, border: "none", background: `linear-gradient(135deg,${C.p800},${C.p500})`, color: "#fff", fontSize: 13, fontWeight: 700, cursor: "pointer" }}>Thêm</button>
              <button onClick={() => setShowAdd(false)} style={{ padding: "10px 16px", borderRadius: 9, border: `1px solid ${C.borderDefault}`, background: "transparent", color: C.textMuted, fontSize: 13, cursor: "pointer" }}>Hủy</button>
            </div>
          </div>
        )}

        {/* Category grid */}
        <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fill, minmax(280px, 1fr))", gap: 10 }}>
          {catStats.map(({ cat, spent, budget, count }) => {
            const pct = budget > 0 ? Math.min(100, Math.round(spent / budget * 100)) : 0;
            return (
              <div key={cat.id} style={{ background: C.surfaceDefault, borderRadius: 12, border: `1px solid ${C.borderDefault}`, padding: "14px 16px", boxShadow: "0 1px 6px rgba(17,19,18,0.04)" }}>
                <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between", marginBottom: 10 }}>
                  <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
                    <div style={{ width: 38, height: 38, borderRadius: 10, background: cat.color + "20", display: "flex", alignItems: "center", justifyContent: "center", fontSize: 20 }}>{cat.emoji}</div>
                    <div>
                      <div style={{ fontSize: 13, fontWeight: 700, color: C.textBase }}>{cat.name}</div>
                      <div style={{ fontSize: 11, color: C.textMuted }}>{count} giao dịch tháng này</div>
                    </div>
                  </div>
                  <button onClick={() => deleteCategory(cat.id)} style={{ border: "none", background: "transparent", cursor: "pointer", color: C.textMuted, padding: 4, opacity: 0.4 }}><Trash2 size={13}/></button>
                </div>

                <div style={{ display: "flex", justifyContent: "space-between", marginBottom: spent > 0 ? 8 : 0 }}>
                  <div>
                    <div style={{ fontSize: 10, color: C.textMuted, fontWeight: 600 }}>Tháng này</div>
                    <div style={{ fontSize: 15, fontWeight: 800, color: tab === "expense" ? (spent > 0 ? C.e700 : C.textMuted) : C.s600, letterSpacing: "-0.02em" }}>
                      {spent > 0 ? (tab === "expense" ? "−" : "+") : "—"}{spent > 0 ? fmtVNDShort(spent) : ""}
                    </div>
                  </div>
                  {budget > 0 && (
                    <div style={{ textAlign: "right" }}>
                      <div style={{ fontSize: 10, color: C.textMuted, fontWeight: 600 }}>Ngân sách</div>
                      <div style={{ fontSize: 14, fontWeight: 700, color: C.textMuted }}>{fmtVNDShort(budget)}</div>
                    </div>
                  )}
                </div>

                {budget > 0 && spent > 0 && (
                  <>
                    <div style={{ height: 4, borderRadius: 999, background: C.bgSubtle, overflow: "hidden" }}>
                      <div style={{ height: "100%", width: `${pct}%`, borderRadius: 999, background: pct >= 90 ? C.e600 : pct >= 70 ? C.a500 : cat.color }}/>
                    </div>
                    <div style={{ fontSize: 10, color: pct >= 90 ? C.e700 : C.textMuted, marginTop: 3, fontWeight: pct >= 90 ? 700 : 400 }}>
                      {pct >= 100 ? "⚠ Vượt ngân sách!" : `${pct}% ngân sách đã dùng`}
                    </div>
                  </>
                )}
              </div>
            );
          })}
        </div>

        {cats.length === 0 && (
          <div style={{ textAlign: "center", padding: "48px 24px" }}>
            <div style={{ fontSize: 36, marginBottom: 12 }}>🏷️</div>
            <div style={{ fontSize: 15, fontWeight: 700, color: C.textBase, marginBottom: 6 }}>Chưa có danh mục</div>
            <p style={{ fontSize: 13, color: C.textMuted, marginBottom: 16 }}>Thêm danh mục để phân loại giao dịch của bạn.</p>
          </div>
        )}
      </div>
    </div>
  );
}
