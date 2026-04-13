import { useState, useMemo } from "react";
import { Link } from "react-router";
import { Search, Filter, Download, Plus, X } from "lucide-react";
import { useApp } from "../context/AppContext";
import { C, TxType, fmtVND } from "../data/mockData";
import { TxItem } from "../components/ui/TxItem";
import { EmptyState } from "../components/ui/EmptyState";

const TYPE_OPTS: { label: string; value: "" | TxType }[] = [
  { label: "Tất cả", value: "" },
  { label: "Chi tiêu", value: "expense" },
  { label: "Thu nhập", value: "income" },
  { label: "Chuyển khoản", value: "transfer" },
];

export default function TransactionHistory() {
  const { transactions, categories, accounts } = useApp();
  const [search, setSearch] = useState("");
  const [typeFilter, setTypeFilter] = useState<"" | TxType>("");
  const [accountFilter, setAccountFilter] = useState("");
  const [categoryFilter, setCategoryFilter] = useState("");
  const [showFilter, setShowFilter] = useState(false);

  const filtered = useMemo(() => {
    return transactions.filter(tx => {
      if (typeFilter && tx.type !== typeFilter) return false;
      if (accountFilter && tx.accountId !== accountFilter) return false;
      if (categoryFilter && tx.categoryId !== categoryFilter) return false;
      if (search) {
        const cat = categories.find(c => c.id === tx.categoryId);
        const acc = accounts.find(a => a.id === tx.accountId);
        const term = search.toLowerCase();
        return (
          tx.note.toLowerCase().includes(term) ||
          (cat?.name.toLowerCase().includes(term) ?? false) ||
          (acc?.name.toLowerCase().includes(term) ?? false)
        );
      }
      return true;
    });
  }, [transactions, search, typeFilter, accountFilter, categoryFilter, categories, accounts]);

  const grouped = useMemo(() => {
    const g: Record<string, typeof filtered> = {};
    filtered.forEach(tx => {
      if (!g[tx.date]) g[tx.date] = [];
      g[tx.date].push(tx);
    });
    return Object.entries(g).sort((a, b) => b[0].localeCompare(a[0]));
  }, [filtered]);

  const totalIncome = filtered.filter(t => t.type === "income").reduce((s, t) => s + t.amount, 0);
  const totalExpense = filtered.filter(t => t.type === "expense").reduce((s, t) => s + t.amount, 0);

  function formatGroupDate(dateStr: string) {
    const d = new Date(dateStr);
    const today = "2026-04-13";
    const yesterday = "2026-04-12";
    if (dateStr === today) return "Hôm nay";
    if (dateStr === yesterday) return "Hôm qua";
    return d.toLocaleDateString("vi-VN", { weekday: "long", day: "2-digit", month: "2-digit", year: "numeric" });
  }

  return (
    <div style={{ minHeight: "100%", background: C.bgCanvas, paddingBottom: 80 }}>
      {/* Header */}
      <div style={{ background: C.surfaceDefault, borderBottom: `1px solid ${C.borderSubtle}`, padding: "16px 20px", position: "sticky", top: 0, zIndex: 20 }}>
        <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between", marginBottom: 12 }}>
          <h1 style={{ margin: 0, fontSize: 18, fontWeight: 800, color: C.textStrong }}>Lịch sử giao dịch</h1>
          <div style={{ display: "flex", gap: 8 }}>
            <button onClick={() => setShowFilter(!showFilter)} style={{ display: "flex", alignItems: "center", gap: 5, padding: "6px 12px", borderRadius: 8, border: `1px solid ${showFilter ? C.p400 : C.borderDefault}`, background: showFilter ? C.p50 : "transparent", color: showFilter ? C.p700 : C.textMuted, fontSize: 12, fontWeight: 600, cursor: "pointer" }}>
              <Filter size={13}/> Lọc
            </button>
            <Link to="/new" style={{ display: "flex", alignItems: "center", gap: 5, padding: "6px 12px", borderRadius: 8, border: "none", background: `linear-gradient(135deg,${C.p800},${C.p500})`, color: "#fff", fontSize: 12, fontWeight: 700, textDecoration: "none" }}>
              <Plus size={13}/> Thêm
            </Link>
          </div>
        </div>

        {/* Search */}
        <div style={{ position: "relative", marginBottom: 10 }}>
          <Search size={14} style={{ position: "absolute", left: 12, top: "50%", transform: "translateY(-50%)", color: C.textMuted }}/>
          <input value={search} onChange={e => setSearch(e.target.value)} placeholder="Tìm kiếm giao dịch..."
            style={{ width: "100%", padding: "9px 36px", borderRadius: 10, border: `1px solid ${C.borderDefault}`, background: C.bgSubtle, fontSize: 13, color: C.textBase, outline: "none", fontFamily: "inherit", boxSizing: "border-box" }}/>
          {search && <button onClick={() => setSearch("")} style={{ position: "absolute", right: 10, top: "50%", transform: "translateY(-50%)", border: "none", background: "transparent", cursor: "pointer", color: C.textMuted }}><X size={13}/></button>}
        </div>

        {/* Type tabs */}
        <div style={{ display: "flex", gap: 6 }}>
          {TYPE_OPTS.map(o => (
            <button key={o.value} onClick={() => setTypeFilter(o.value)}
              style={{ padding: "5px 12px", borderRadius: 999, border: `1px solid ${typeFilter === o.value ? C.p400 : C.borderDefault}`, background: typeFilter === o.value ? C.p100 : "transparent", color: typeFilter === o.value ? C.p900 : C.textMuted, fontSize: 12, fontWeight: typeFilter === o.value ? 700 : 500, cursor: "pointer" }}>
              {o.label}
            </button>
          ))}
        </div>

        {/* Extended filters */}
        {showFilter && (
          <div style={{ marginTop: 12, paddingTop: 12, borderTop: `1px solid ${C.borderSubtle}`, display: "grid", gridTemplateColumns: "1fr 1fr", gap: 10 }}>
            <div>
              <label style={{ fontSize: 10, fontWeight: 700, color: C.textMuted, textTransform: "uppercase", letterSpacing: "0.05em", display: "block", marginBottom: 5 }}>Tài khoản</label>
              <select value={accountFilter} onChange={e => setAccountFilter(e.target.value)} style={{ width: "100%", padding: "7px 10px", borderRadius: 8, border: `1px solid ${C.borderDefault}`, background: C.surfaceDefault, fontSize: 12, color: C.textBase, outline: "none", fontFamily: "inherit" }}>
                <option value="">Tất cả tài khoản</option>
                {accounts.map(a => <option key={a.id} value={a.id}>{a.emoji} {a.name}</option>)}
              </select>
            </div>
            <div>
              <label style={{ fontSize: 10, fontWeight: 700, color: C.textMuted, textTransform: "uppercase", letterSpacing: "0.05em", display: "block", marginBottom: 5 }}>Danh mục</label>
              <select value={categoryFilter} onChange={e => setCategoryFilter(e.target.value)} style={{ width: "100%", padding: "7px 10px", borderRadius: 8, border: `1px solid ${C.borderDefault}`, background: C.surfaceDefault, fontSize: 12, color: C.textBase, outline: "none", fontFamily: "inherit" }}>
                <option value="">Tất cả danh mục</option>
                {categories.map(c => <option key={c.id} value={c.id}>{c.emoji} {c.name}</option>)}
              </select>
            </div>
            {(accountFilter || categoryFilter) && (
              <button onClick={() => { setAccountFilter(""); setCategoryFilter(""); }} style={{ gridColumn: "1/-1", padding: "6px", borderRadius: 8, border: `1px solid ${C.borderDefault}`, background: "transparent", color: C.textMuted, fontSize: 12, cursor: "pointer" }}>
                Xóa bộ lọc
              </button>
            )}
          </div>
        )}
      </div>

      {/* Summary bar */}
      {filtered.length > 0 && (
        <div style={{ background: C.surfaceDefault, padding: "10px 20px", borderBottom: `1px solid ${C.borderSubtle}`, display: "flex", gap: 20 }}>
          <span style={{ fontSize: 12, color: C.textMuted }}>{filtered.length} giao dịch</span>
          <span style={{ fontSize: 12, fontWeight: 700, color: C.s600 }}>+{fmtVND(totalIncome)}đ</span>
          <span style={{ fontSize: 12, fontWeight: 700, color: C.e700 }}>−{fmtVND(totalExpense)}đ</span>
        </div>
      )}

      <div style={{ padding: "0 16px 16px" }}>
        {grouped.length === 0 ? (
          <EmptyState icon="🔍" title="Không tìm thấy giao dịch" desc="Thử thay đổi bộ lọc hoặc từ khóa tìm kiếm." />
        ) : (
          grouped.map(([date, txs]) => {
            const dayIncome = txs.filter(t => t.type === "income").reduce((s, t) => s + t.amount, 0);
            const dayExpense = txs.filter(t => t.type === "expense").reduce((s, t) => s + t.amount, 0);
            return (
              <div key={date} style={{ marginTop: 16 }}>
                <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 4 }}>
                  <span style={{ fontSize: 12, fontWeight: 700, color: C.textMuted }}>{formatGroupDate(date)}</span>
                  <div style={{ display: "flex", gap: 10 }}>
                    {dayIncome > 0 && <span style={{ fontSize: 11, fontWeight: 700, color: C.s600 }}>+{fmtVND(dayIncome)}</span>}
                    {dayExpense > 0 && <span style={{ fontSize: 11, fontWeight: 700, color: C.e700 }}>−{fmtVND(dayExpense)}</span>}
                  </div>
                </div>
                <div style={{ background: C.surfaceDefault, borderRadius: 12, border: `1px solid ${C.borderDefault}`, padding: "0 16px", boxShadow: "0 1px 6px rgba(17,19,18,0.04)" }}>
                  {txs.map(tx => <TxItem key={tx.id} tx={tx} showDelete />)}
                </div>
              </div>
            );
          })
        )}
      </div>
    </div>
  );
}
