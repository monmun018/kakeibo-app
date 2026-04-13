import { useState } from "react";
import { useNavigate } from "react-router";
import { ArrowDownLeft, ArrowUpRight, ArrowLeftRight, Zap, X, Info, ChevronLeft } from "lucide-react";
import { useApp } from "../context/AppContext";
import { C, TxType, fmtVND } from "../data/mockData";

const TYPE_CFG = {
  expense: { label:"Chi tiêu", icon:ArrowDownLeft, color:C.e700, bg:"#fff0f0", border:"#f3acac", textColor:C.e900 },
  income:  { label:"Thu nhập", icon:ArrowUpRight,  color:C.s600, bg:"#f0fdf4", border:"#b6e9c4", textColor:C.s900 },
  transfer:{ label:"Chuyển khoản", icon:ArrowLeftRight, color:C.i700, bg:C.i50, border:"#b1d2f6", textColor:C.i900 },
};

export default function NewTransaction() {
  const navigate = useNavigate();
  const { accounts, categories, addTransaction } = useApp();

  const [type, setType] = useState<TxType>("expense");
  const [amount, setAmount] = useState("");
  const [accountId, setAccountId] = useState(accounts[0]?.id || "");
  const [toAccountId, setToAccountId] = useState(accounts[1]?.id || "");
  const [categoryId, setCategoryId] = useState("");
  const [note, setNote] = useState("");
  const [date, setDate] = useState("2026-04-13");
  const [showHint, setShowHint] = useState(false);
  const [saved, setSaved] = useState(false);

  const cfg = TYPE_CFG[type];
  const Icon = cfg.icon;
  const cats = categories.filter(c => c.type === (type === "transfer" ? "income" : type));
  const amtNum = Number(amount.replace(/\D/g, ""));
  const amtColor = type === "expense" ? C.e700 : type === "income" ? C.s600 : C.i700;

  function handleSave() {
    if (!amtNum || !accountId || (type !== "transfer" && !categoryId)) return;
    addTransaction({
      type, amount: amtNum, date, note,
      accountId, categoryId: categoryId || "ci1",
      toAccountId: type === "transfer" ? toAccountId : undefined,
    });
    setSaved(true);
    setAmount(""); setNote(""); setCategoryId("");
    setTimeout(() => { setSaved(false); }, 1500);
  }

  function handleAmountChange(val: string) {
    const digits = val.replace(/\D/g, "");
    setAmount(digits);
  }

  const canSave = amtNum > 0 && accountId && (type === "transfer" ? toAccountId && toAccountId !== accountId : categoryId);

  return (
    <div style={{ minHeight: "100%", background: C.bgCanvas, paddingBottom: 80 }}>
      {/* Header */}
      <div style={{ background: C.surfaceDefault, borderBottom: `1px solid ${C.borderSubtle}`, padding: "16px 20px", display: "flex", alignItems: "center", gap: 12, position: "sticky", top: 0, zIndex: 20 }}>
        <button onClick={() => navigate(-1)} style={{ border: "none", background: C.bgSubtle, borderRadius: 8, padding: 7, cursor: "pointer", display: "flex", color: C.textBase }}>
          <ChevronLeft size={16} />
        </button>
        <div style={{ flex: 1 }}>
          <h1 style={{ margin: 0, fontSize: 16, fontWeight: 800, color: C.textStrong }}>Ghi giao dịch</h1>
          <p style={{ margin: "2px 0 0", fontSize: 11, color: C.textMuted }}>Thứ Hai, 13/4/2026</p>
        </div>
        <button onClick={() => setShowHint(!showHint)} style={{ display: "flex", alignItems: "center", gap: 4, padding: "5px 10px", borderRadius: 999, border: `1px solid ${C.borderDefault}`, background: showHint ? C.bgSubtle : "transparent", color: C.textMuted, fontSize: 11, fontWeight: 600, cursor: "pointer" }}>
          <Info size={12}/> Hướng dẫn
        </button>
      </div>

      <div style={{ padding: "16px 16px 0", maxWidth: 580, margin: "0 auto" }}>
        {/* Collapsible hint */}
        {showHint && (
          <div style={{ background: C.p50, border: `1px solid ${C.p100}`, borderRadius: 12, padding: "14px 16px", marginBottom: 14, position: "relative" }}>
            <button onClick={() => setShowHint(false)} style={{ position: "absolute", top: 8, right: 8, border: "none", background: "transparent", cursor: "pointer", color: C.textMuted }}>
              <X size={12}/>
            </button>
            <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr 1fr", gap: 12 }}>
              {[
                ["3 loại giao dịch", "Chi tiêu, Thu nhập, hoặc Chuyển khoản — chọn đúng loại."],
                ["Nhấn Enter để lưu", "Sau khi nhập số tiền, nhấn Enter để lưu nhanh."],
                ["Ghi chú tùy ý", "Ghi chú giúp tìm kiếm giao dịch dễ hơn sau này."],
              ].map(([t, d], i) => (
                <div key={i}>
                  <div style={{ fontSize: 12, fontWeight: 700, color: C.p900, marginBottom: 3 }}>{t}</div>
                  <p style={{ margin: 0, fontSize: 11, color: C.textMuted, lineHeight: 1.5 }}>{d}</p>
                </div>
              ))}
            </div>
          </div>
        )}

        {/* Form card */}
        <div style={{ background: C.surfaceDefault, borderRadius: 16, border: `1px solid ${C.borderDefault}`, overflow: "hidden", boxShadow: "0 4px 20px rgba(17,19,18,0.06)" }}>
          {/* Type switcher */}
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr 1fr", borderBottom: `1px solid ${C.borderSubtle}` }}>
            {(["expense","income","transfer"] as TxType[]).map(t => {
              const c = TYPE_CFG[t]; const active = type === t; const TIcon = c.icon;
              return (
                <button key={t} onClick={() => { setType(t); setCategoryId(""); }}
                  style={{ padding: "14px 8px", border: "none", borderRight: t !== "transfer" ? `1px solid ${C.borderSubtle}` : "none", background: active ? c.bg : "transparent", color: active ? c.color : C.textMuted, fontSize: 13, fontWeight: active ? 700 : 500, cursor: "pointer", display: "flex", alignItems: "center", justifyContent: "center", gap: 7, position: "relative", transition: "all 0.15s" }}>
                  {active && <span style={{ position: "absolute", bottom: 0, left: "15%", right: "15%", height: 2, borderRadius: 2, background: c.color }}/>}
                  <TIcon size={15}/>{c.label}
                </button>
              );
            })}
          </div>

          {/* Amount hero */}
          <div style={{ padding: "28px 24px 20px", borderBottom: `1px solid ${C.borderSubtle}`, textAlign: "center", background: type === "expense" ? "linear-gradient(180deg,#fff8f8 0%,#fff 60%)" : type === "income" ? "linear-gradient(180deg,#f5fdf7 0%,#fff 60%)" : `linear-gradient(180deg,${C.i50} 0%,#fff 60%)` }}>
            <div style={{ fontSize: 11, fontWeight: 600, color: C.textMuted, letterSpacing: "0.05em", textTransform: "uppercase", marginBottom: 10 }}>Số tiền (VNĐ)</div>
            <div style={{ display: "flex", alignItems: "center", justifyContent: "center", gap: 4 }}>
              <span style={{ fontSize: 32, fontWeight: 800, color: amtNum ? amtColor : C.borderDefault }}>
                {type === "expense" ? "−" : type === "income" ? "+" : "⇄"}
              </span>
              <input type="number" value={amount} onChange={e => handleAmountChange(e.target.value)} onKeyDown={e => e.key === "Enter" && canSave && handleSave()} placeholder="0"
                style={{ border: "none", background: "transparent", fontSize: 42, fontWeight: 800, color: amtNum ? amtColor : C.borderDefault, textAlign: "center", outline: "none", letterSpacing: "-0.04em", width: "100%", maxWidth: 300, fontFamily: "inherit" }} />
            </div>
            {amtNum > 0 && <div style={{ fontSize: 12, color: C.textMuted, marginTop: 6 }}>{fmtVND(amtNum)} đồng</div>}
          </div>

          {/* Date + Note */}
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", borderBottom: `1px solid ${C.borderSubtle}` }}>
            <div style={{ padding: "14px 18px", borderRight: `1px solid ${C.borderSubtle}` }}>
              <label style={{ fontSize: 10, fontWeight: 700, color: C.textMuted, textTransform: "uppercase", letterSpacing: "0.05em", display: "block", marginBottom: 5 }}>Ngày</label>
              <input type="date" value={date} onChange={e => setDate(e.target.value)} style={{ border: "none", background: "transparent", fontSize: 13, color: C.textBase, fontWeight: 600, outline: "none", fontFamily: "inherit", width: "100%", cursor: "pointer" }} />
            </div>
            <div style={{ padding: "14px 18px" }}>
              <label style={{ fontSize: 10, fontWeight: 700, color: C.textMuted, textTransform: "uppercase", letterSpacing: "0.05em", display: "block", marginBottom: 5 }}>Ghi chú</label>
              <input type="text" value={note} onChange={e => setNote(e.target.value)} placeholder="Mô tả giao dịch..." style={{ border: "none", background: "transparent", fontSize: 13, color: C.textBase, outline: "none", fontFamily: "inherit", width: "100%", }} />
            </div>
          </div>

          {/* Account */}
          <div style={{ borderBottom: `1px solid ${C.borderSubtle}`, padding: "4px 8px 4px 18px", display: "flex", alignItems: "center", minHeight: 52 }}>
            <span style={{ fontSize: 10, fontWeight: 700, color: C.textMuted, width: 90, flexShrink: 0, textTransform: "uppercase", letterSpacing: "0.05em" }}>
              {type === "transfer" ? "Từ" : "Tài khoản"}
            </span>
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", flex: 1, padding: "8px 0" }}>
              {accounts.map(acc => (
                <button key={acc.id} onClick={() => setAccountId(acc.id)} style={{ padding: "5px 10px", borderRadius: 999, border: `1px solid ${accountId === acc.id ? C.p400 : C.borderDefault}`, background: accountId === acc.id ? C.p50 : "transparent", color: accountId === acc.id ? C.p900 : C.textBase, fontSize: 12, fontWeight: accountId === acc.id ? 700 : 500, cursor: "pointer" }}>
                  {acc.emoji} {acc.name}
                </button>
              ))}
            </div>
          </div>

          {/* To Account (transfer only) */}
          {type === "transfer" && (
            <div style={{ borderBottom: `1px solid ${C.borderSubtle}`, padding: "4px 8px 4px 18px", display: "flex", alignItems: "center", minHeight: 52 }}>
              <span style={{ fontSize: 10, fontWeight: 700, color: C.textMuted, width: 90, flexShrink: 0, textTransform: "uppercase", letterSpacing: "0.05em" }}>Đến</span>
              <div style={{ display: "flex", gap: 6, flexWrap: "wrap", flex: 1, padding: "8px 0" }}>
                {accounts.filter(a => a.id !== accountId).map(acc => (
                  <button key={acc.id} onClick={() => setToAccountId(acc.id)} style={{ padding: "5px 10px", borderRadius: 999, border: `1px solid ${toAccountId === acc.id ? C.i500 : C.borderDefault}`, background: toAccountId === acc.id ? C.i50 : "transparent", color: toAccountId === acc.id ? C.i900 : C.textBase, fontSize: 12, fontWeight: toAccountId === acc.id ? 700 : 500, cursor: "pointer" }}>
                    {acc.emoji} {acc.name}
                  </button>
                ))}
              </div>
            </div>
          )}

          {/* Category (not for transfer) */}
          {type !== "transfer" && (
            <div style={{ borderBottom: `1px solid ${C.borderSubtle}`, padding: "4px 8px 4px 18px", display: "flex", alignItems: "flex-start", minHeight: 52 }}>
              <span style={{ fontSize: 10, fontWeight: 700, color: C.textMuted, width: 90, flexShrink: 0, textTransform: "uppercase", letterSpacing: "0.05em", paddingTop: 14 }}>Danh mục</span>
              <div style={{ display: "flex", gap: 6, flexWrap: "wrap", flex: 1, padding: "8px 0" }}>
                {cats.map(cat => (
                  <button key={cat.id} onClick={() => setCategoryId(cat.id)} style={{ padding: "5px 10px", borderRadius: 999, border: `1px solid ${categoryId === cat.id ? cfg.border : C.borderDefault}`, background: categoryId === cat.id ? cfg.bg : "transparent", color: categoryId === cat.id ? cfg.textColor : C.textBase, fontSize: 12, fontWeight: categoryId === cat.id ? 700 : 500, cursor: "pointer" }}>
                    {cat.emoji} {cat.name}
                  </button>
                ))}
              </div>
            </div>
          )}

          {/* CTA */}
          <div style={{ padding: "14px 16px", display: "flex", gap: 8 }}>
            <button onClick={handleSave} disabled={!canSave}
              style={{ flex: 1, padding: "13px", borderRadius: 10, border: "none", background: canSave ? `linear-gradient(135deg, ${C.p800} 0%, ${C.p500} 100%)` : C.bgSubtle, color: canSave ? "#fff" : C.textMuted, fontSize: 14, fontWeight: 700, cursor: canSave ? "pointer" : "not-allowed", display: "flex", alignItems: "center", justifyContent: "center", gap: 7, boxShadow: canSave ? `0 3px 14px ${C.p700}40` : "none", transition: "all 0.15s" }}>
              <Zap size={15}/>
              {saved ? "✓ Đã lưu!" : "Lưu giao dịch"}
            </button>
            <button onClick={() => { setAmount(""); setNote(""); setCategoryId(""); }} style={{ padding: "13px 18px", borderRadius: 10, border: `1px solid ${C.borderDefault}`, background: "transparent", color: C.textMuted, fontSize: 13, fontWeight: 600, cursor: "pointer" }}>
              Xóa
            </button>
          </div>
        </div>

        <p style={{ textAlign: "center", fontSize: 11, color: C.textMuted, marginTop: 12 }}>
          Nhấn <kbd style={{ padding: "1px 5px", borderRadius: 4, border: `1px solid ${C.borderDefault}`, background: C.bgSubtle, fontSize: 10 }}>Enter</kbd> để lưu nhanh sau khi nhập số tiền
        </p>
      </div>
    </div>
  );
}
