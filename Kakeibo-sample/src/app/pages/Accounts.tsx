import { useState } from "react";
import { Plus, Trash2, TrendingUp, TrendingDown, Wallet } from "lucide-react";
import { useApp } from "../context/AppContext";
import { C, AccountType, fmtVND, fmtVNDShort } from "../data/mockData";
import { TxItem } from "../components/ui/TxItem";
import { EmptyState } from "../components/ui/EmptyState";

const ACCOUNT_TYPES: { value: AccountType; label: string; emoji: string }[] = [
  { value: "cash", label: "Tiền mặt", emoji: "👛" },
  { value: "bank", label: "Ngân hàng", emoji: "🏦" },
  { value: "savings", label: "Tiết kiệm", emoji: "🐷" },
  { value: "credit", label: "Thẻ tín dụng", emoji: "💳" },
];

const COLORS = ["#2cb896","#ddbf42","#67a1eb","#ea6767","#31b556","#ab9121","#d92e2e","#957d6a"];

export default function Accounts() {
  const { accounts, transactions, deleteAccount, addAccount } = useApp();
  const [selectedId, setSelectedId] = useState(accounts[0]?.id || "");
  const [showAdd, setShowAdd] = useState(false);
  const [newName, setNewName] = useState("");
  const [newType, setNewType] = useState<AccountType>("bank");
  const [newBalance, setNewBalance] = useState("");
  const [newColor, setNewColor] = useState(COLORS[0]);
  const [newNote, setNewNote] = useState("");

  const totalAssets = accounts.filter(a => a.balance >= 0).reduce((s, a) => s + a.balance, 0);
  const totalDebts = accounts.filter(a => a.balance < 0).reduce((s, a) => s + a.balance, 0);
  const netWorth = totalAssets + totalDebts;

  const selected = accounts.find(a => a.id === selectedId);
  const accTxs = transactions.filter(t => t.accountId === selectedId || t.toAccountId === selectedId).slice(0, 10);

  function handleAdd() {
    if (!newName || !newBalance) return;
    const typeInfo = ACCOUNT_TYPES.find(t => t.value === newType)!;
    addAccount({ name: newName, type: newType, balance: Number(newBalance.replace(/\D/g, "")), color: newColor, emoji: typeInfo.emoji, note: newNote });
    setNewName(""); setNewBalance(""); setNewNote(""); setShowAdd(false);
  }

  const typeLabel = (type: AccountType) => ACCOUNT_TYPES.find(t => t.value === type)?.label || type;

  return (
    <div style={{ minHeight: "100%", background: C.bgCanvas, paddingBottom: 80 }}>
      {/* Header */}
      <div style={{ background: C.surfaceDefault, borderBottom: `1px solid ${C.borderSubtle}`, padding: "16px 20px", position: "sticky", top: 0, zIndex: 20 }}>
        <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between", marginBottom: 12 }}>
          <h1 style={{ margin: 0, fontSize: 18, fontWeight: 800, color: C.textStrong }}>Tài khoản</h1>
          <button onClick={() => setShowAdd(!showAdd)} style={{ display: "flex", alignItems: "center", gap: 6, padding: "7px 14px", borderRadius: 8, border: "none", background: `linear-gradient(135deg,${C.p800},${C.p500})`, color: "#fff", fontSize: 13, fontWeight: 700, cursor: "pointer" }}>
            <Plus size={14}/> Thêm tài khoản
          </button>
        </div>

        {/* Net worth summary */}
        <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr 1fr", gap: 10 }}>
          {[
            { label: "Tài sản ròng", value: netWorth, color: netWorth >= 0 ? C.p700 : C.e700, prefix: "" },
            { label: "Tổng tài sản", value: totalAssets, color: C.s600, prefix: "+" },
            { label: "Tổng nợ", value: Math.abs(totalDebts), color: C.e700, prefix: "−" },
          ].map(s => (
            <div key={s.label} style={{ padding: "10px 12px", borderRadius: 10, background: C.bgSubtle }}>
              <div style={{ fontSize: 10, color: C.textMuted, fontWeight: 600, marginBottom: 3 }}>{s.label}</div>
              <div style={{ fontSize: 14, fontWeight: 800, color: s.color, letterSpacing: "-0.02em" }}>{s.prefix}{fmtVNDShort(s.value)}</div>
            </div>
          ))}
        </div>
      </div>

      <div style={{ padding: "16px" }}>
        {/* Add account form */}
        {showAdd && (
          <div style={{ background: C.surfaceDefault, borderRadius: 14, border: `1px solid ${C.p200}`, padding: "18px", marginBottom: 16, boxShadow: `0 4px 20px ${C.p700}15` }}>
            <div style={{ fontSize: 14, fontWeight: 700, color: C.textBase, marginBottom: 14 }}>Thêm tài khoản mới</div>
            <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 10, marginBottom: 10 }}>
              <div>
                <label style={{ fontSize: 10, fontWeight: 700, color: C.textMuted, textTransform: "uppercase", letterSpacing: "0.05em", display: "block", marginBottom: 5 }}>Tên tài khoản</label>
                <input value={newName} onChange={e => setNewName(e.target.value)} placeholder="VD: Ví MoMo" style={{ width: "100%", padding: "9px 12px", borderRadius: 8, border: `1px solid ${C.borderDefault}`, background: C.bgSubtle, fontSize: 13, color: C.textBase, outline: "none", fontFamily: "inherit", boxSizing: "border-box" }} />
              </div>
              <div>
                <label style={{ fontSize: 10, fontWeight: 700, color: C.textMuted, textTransform: "uppercase", letterSpacing: "0.05em", display: "block", marginBottom: 5 }}>Số dư ban đầu</label>
                <input value={newBalance} onChange={e => setNewBalance(e.target.value)} placeholder="0" type="number" style={{ width: "100%", padding: "9px 12px", borderRadius: 8, border: `1px solid ${C.borderDefault}`, background: C.bgSubtle, fontSize: 13, color: C.textBase, outline: "none", fontFamily: "inherit", boxSizing: "border-box" }} />
              </div>
            </div>
            <div style={{ marginBottom: 10 }}>
              <label style={{ fontSize: 10, fontWeight: 700, color: C.textMuted, textTransform: "uppercase", letterSpacing: "0.05em", display: "block", marginBottom: 5 }}>Loại tài khoản</label>
              <div style={{ display: "flex", gap: 6 }}>
                {ACCOUNT_TYPES.map(t => (
                  <button key={t.value} onClick={() => setNewType(t.value)} style={{ flex: 1, padding: "7px 8px", borderRadius: 8, border: `1px solid ${newType === t.value ? C.p400 : C.borderDefault}`, background: newType === t.value ? C.p50 : "transparent", color: newType === t.value ? C.p900 : C.textBase, fontSize: 11, fontWeight: newType === t.value ? 700 : 500, cursor: "pointer" }}>
                    {t.emoji} {t.label}
                  </button>
                ))}
              </div>
            </div>
            <div style={{ marginBottom: 12 }}>
              <label style={{ fontSize: 10, fontWeight: 700, color: C.textMuted, textTransform: "uppercase", letterSpacing: "0.05em", display: "block", marginBottom: 5 }}>Màu</label>
              <div style={{ display: "flex", gap: 6 }}>
                {COLORS.map(col => (
                  <button key={col} onClick={() => setNewColor(col)} style={{ width: 28, height: 28, borderRadius: 999, background: col, border: `2px solid ${newColor === col ? C.textStrong : "transparent"}`, cursor: "pointer", flexShrink: 0 }} />
                ))}
              </div>
            </div>
            <div style={{ display: "flex", gap: 8 }}>
              <button onClick={handleAdd} style={{ flex: 1, padding: "10px", borderRadius: 9, border: "none", background: `linear-gradient(135deg,${C.p800},${C.p500})`, color: "#fff", fontSize: 13, fontWeight: 700, cursor: "pointer" }}>Thêm tài khoản</button>
              <button onClick={() => setShowAdd(false)} style={{ padding: "10px 16px", borderRadius: 9, border: `1px solid ${C.borderDefault}`, background: "transparent", color: C.textMuted, fontSize: 13, cursor: "pointer" }}>Hủy</button>
            </div>
          </div>
        )}

        {/* Account cards */}
        <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fill, minmax(260px, 1fr))", gap: 12, marginBottom: 16 }}>
          {accounts.map(acc => {
            const isSelected = acc.id === selectedId;
            const usage = acc.type === "credit" && acc.limit ? Math.abs(acc.balance) / acc.limit * 100 : 0;
            return (
              <div key={acc.id} onClick={() => setSelectedId(acc.id)}
                style={{ background: isSelected ? `linear-gradient(135deg, ${acc.color}22 0%, ${C.surfaceDefault} 100%)` : C.surfaceDefault, borderRadius: 14, border: `2px solid ${isSelected ? acc.color : C.borderDefault}`, padding: "16px", cursor: "pointer", boxShadow: isSelected ? `0 4px 16px ${acc.color}30` : "0 2px 8px rgba(17,19,18,0.04)", transition: "all 0.15s" }}>
                <div style={{ display: "flex", alignItems: "flex-start", justifyContent: "space-between", marginBottom: 12 }}>
                  <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
                    <div style={{ width: 40, height: 40, borderRadius: 12, background: acc.color + "22", border: `1px solid ${acc.color}44`, display: "flex", alignItems: "center", justifyContent: "center", fontSize: 20 }}>{acc.emoji}</div>
                    <div>
                      <div style={{ fontSize: 13, fontWeight: 700, color: C.textBase }}>{acc.name}</div>
                      <div style={{ fontSize: 11, color: C.textMuted }}>{typeLabel(acc.type)}</div>
                    </div>
                  </div>
                  <button onClick={e => { e.stopPropagation(); if (accounts.length > 1) deleteAccount(acc.id); }} style={{ border: "none", background: "transparent", cursor: "pointer", color: C.textMuted, padding: 4, opacity: 0.5 }}><Trash2 size={13}/></button>
                </div>
                <div style={{ fontSize: 22, fontWeight: 800, color: acc.balance < 0 ? C.e700 : C.textStrong, letterSpacing: "-0.03em" }}>
                  {acc.balance < 0 ? "−" : ""}{fmtVND(Math.abs(acc.balance))}đ
                </div>
                {acc.note && <div style={{ fontSize: 11, color: C.textMuted, marginTop: 4 }}>{acc.note}</div>}
                {acc.type === "credit" && acc.limit && (
                  <div style={{ marginTop: 10 }}>
                    <div style={{ display: "flex", justifyContent: "space-between", marginBottom: 4 }}>
                      <span style={{ fontSize: 10, color: C.textMuted }}>Hạn mức đã dùng</span>
                      <span style={{ fontSize: 10, fontWeight: 700, color: usage > 80 ? C.e700 : C.textMuted }}>{Math.round(usage)}%</span>
                    </div>
                    <div style={{ height: 4, borderRadius: 999, background: C.bgSubtle }}>
                      <div style={{ height: "100%", width: `${usage}%`, borderRadius: 999, background: usage > 80 ? C.e600 : usage > 60 ? C.a500 : C.p500 }}/>
                    </div>
                    <div style={{ fontSize: 10, color: C.textMuted, marginTop: 3 }}>Hạn mức: {fmtVNDShort(acc.limit)}</div>
                  </div>
                )}
              </div>
            );
          })}
        </div>

        {/* Selected account transactions */}
        {selected && (
          <div style={{ background: C.surfaceDefault, borderRadius: 14, border: `1px solid ${C.borderDefault}`, overflow: "hidden", boxShadow: "0 2px 10px rgba(17,19,18,0.05)" }}>
            <div style={{ padding: "14px 16px", borderBottom: `1px solid ${C.borderSubtle}`, display: "flex", alignItems: "center", gap: 10 }}>
              <span style={{ fontSize: 18 }}>{selected.emoji}</span>
              <div style={{ flex: 1 }}>
                <div style={{ fontSize: 13, fontWeight: 700, color: C.textBase }}>Lịch sử — {selected.name}</div>
                <div style={{ fontSize: 11, color: C.textMuted }}>{accTxs.length} giao dịch gần đây</div>
              </div>
            </div>
            <div style={{ padding: "0 16px" }}>
              {accTxs.length === 0
                ? <EmptyState icon="📭" title="Chưa có giao dịch" desc="Tài khoản này chưa có lịch sử giao dịch." />
                : accTxs.map(tx => <TxItem key={tx.id} tx={tx} />)
              }
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
