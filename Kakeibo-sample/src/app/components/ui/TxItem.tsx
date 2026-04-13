import { Trash2 } from "lucide-react";
import { Transaction, C, fmtVND } from "../../data/mockData";
import { useApp } from "../../context/AppContext";

interface Props {
  tx: Transaction;
  showDelete?: boolean;
}

export function TxItem({ tx, showDelete = false }: Props) {
  const { categories, accounts, deleteTransaction } = useApp();
  const cat = categories.find(c => c.id === tx.categoryId);
  const acc = accounts.find(a => a.id === tx.accountId);
  const toAcc = tx.toAccountId ? accounts.find(a => a.id === tx.toAccountId) : null;

  const amtColor = tx.type === "expense" ? C.e700 : tx.type === "income" ? C.s600 : C.i700;
  const amtPrefix = tx.type === "expense" ? "−" : tx.type === "income" ? "+" : "⇄";
  const bgColor = tx.type === "expense" ? C.e100 : tx.type === "income" ? C.s100 : C.i100;

  const d = new Date(tx.date);
  const timeStr = d.toLocaleDateString("vi-VN", { day:"2-digit", month:"2-digit" });

  return (
    <div style={{
      display: "flex", alignItems: "center", gap: 12,
      padding: "11px 0", borderBottom: `1px solid ${C.borderSubtle}`,
    }}>
      {/* Icon */}
      <div style={{
        width: 36, height: 36, borderRadius: 10,
        background: cat ? cat.color + "20" : bgColor,
        display: "flex", alignItems: "center", justifyContent: "center",
        fontSize: 16, flexShrink: 0,
      }}>
        {cat?.emoji || (tx.type === "transfer" ? "↔" : "?")}
      </div>

      {/* Info */}
      <div style={{ flex: 1, minWidth: 0 }}>
        <div style={{ fontSize: 13, fontWeight: 700, color: C.textBase, overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>
          {tx.note || cat?.name}
        </div>
        <div style={{ fontSize: 11, color: C.textMuted, marginTop: 1 }}>
          {cat?.name}
          {toAcc ? ` → ${toAcc.name}` : acc ? ` · ${acc.emoji} ${acc.name}` : ""}
        </div>
      </div>

      {/* Amount + date */}
      <div style={{ textAlign: "right", flexShrink: 0 }}>
        <div style={{ fontSize: 13, fontWeight: 700, color: amtColor }}>
          {amtPrefix}{fmtVND(tx.amount)}đ
        </div>
        <div style={{ fontSize: 10, color: C.textMuted, marginTop: 1 }}>{timeStr}</div>
      </div>

      {/* Delete */}
      {showDelete && (
        <button
          onClick={() => deleteTransaction(tx.id)}
          style={{ border: "none", background: "transparent", cursor: "pointer", color: C.textMuted, padding: "4px 4px 4px 0", opacity: 0.5, flexShrink: 0 }}
        >
          <Trash2 size={13} />
        </button>
      )}
    </div>
  );
}
