import { useState, useMemo } from "react";
import { ChevronLeft, ChevronRight } from "lucide-react";
import { useApp } from "../context/AppContext";
import { C, fmtVNDShort } from "../data/mockData";
import { TxItem } from "../components/ui/TxItem";
import { EmptyState } from "../components/ui/EmptyState";

const WEEKDAYS = ["CN", "T2", "T3", "T4", "T5", "T6", "T7"];
const MONTHS_VN = ["Tháng 1","Tháng 2","Tháng 3","Tháng 4","Tháng 5","Tháng 6","Tháng 7","Tháng 8","Tháng 9","Tháng 10","Tháng 11","Tháng 12"];

export default function Calendar() {
  const { transactions, categories } = useApp();
  const [year, setYear] = useState(2026);
  const [month, setMonth] = useState(4);
  const [selectedDate, setSelectedDate] = useState("2026-04-13");

  function prevMonth() { if (month === 1) { setYear(y => y-1); setMonth(12); } else setMonth(m => m-1); }
  function nextMonth() { if (month === 12) { setYear(y => y+1); setMonth(1); } else setMonth(m => m+1); }

  const daysInMonth = new Date(year, month, 0).getDate();
  const firstWeekDay = new Date(year, month - 1, 1).getDay();

  const dayData = useMemo(() => {
    const map: Record<string, { income: number; expense: number; count: number }> = {};
    transactions.forEach(tx => {
      const d = new Date(tx.date);
      if (d.getFullYear() === year && d.getMonth() + 1 === month) {
        const key = tx.date;
        if (!map[key]) map[key] = { income: 0, expense: 0, count: 0 };
        if (tx.type === "income") map[key].income += tx.amount;
        if (tx.type === "expense") map[key].expense += tx.amount;
        map[key].count++;
      }
    });
    return map;
  }, [transactions, year, month]);

  const selectedTxs = transactions.filter(t => t.date === selectedDate).sort((a, b) => b.amount - a.amount);

  const selectedData = dayData[selectedDate];
  const selDate = new Date(selectedDate);
  const selLabel = selDate.toLocaleDateString("vi-VN", { weekday: "long", day: "2-digit", month: "2-digit", year: "numeric" });

  const monthIncome = Object.values(dayData).reduce((s, d) => s + d.income, 0);
  const monthExpense = Object.values(dayData).reduce((s, d) => s + d.expense, 0);

  function dateStr(day: number) {
    return `${year}-${String(month).padStart(2,"0")}-${String(day).padStart(2,"0")}`;
  }

  return (
    <div style={{ minHeight: "100%", background: C.bgCanvas, paddingBottom: 80 }}>
      {/* Header */}
      <div style={{ background: C.surfaceDefault, borderBottom: `1px solid ${C.borderSubtle}`, padding: "16px 20px", position: "sticky", top: 0, zIndex: 20 }}>
        <div style={{ display: "flex", alignItems: "center", gap: 12, marginBottom: 10 }}>
          <h1 style={{ margin: 0, fontSize: 18, fontWeight: 800, color: C.textStrong, flex: 1 }}>Lịch</h1>
          {/* Month nav */}
          <div style={{ display: "flex", alignItems: "center", gap: 8, background: C.bgSubtle, borderRadius: 10, padding: "4px 8px" }}>
            <button onClick={prevMonth} style={{ border: "none", background: "transparent", cursor: "pointer", color: C.textMuted, padding: 4, display: "flex" }}><ChevronLeft size={16}/></button>
            <span style={{ fontSize: 13, fontWeight: 700, color: C.textBase, minWidth: 100, textAlign: "center" }}>{MONTHS_VN[month-1]} {year}</span>
            <button onClick={nextMonth} style={{ border: "none", background: "transparent", cursor: "pointer", color: C.textMuted, padding: 4, display: "flex" }}><ChevronRight size={16}/></button>
          </div>
        </div>

        {/* Month summary */}
        <div style={{ display: "flex", gap: 12 }}>
          {[
            { label: "Thu nhập tháng", value: monthIncome, color: C.s600, prefix: "+" },
            { label: "Chi tiêu tháng", value: monthExpense, color: C.e700, prefix: "−" },
            { label: "Còn lại", value: monthIncome - monthExpense, color: monthIncome >= monthExpense ? C.p700 : C.e700, prefix: monthIncome >= monthExpense ? "+" : "−" },
          ].map(s => (
            <div key={s.label} style={{ flex: 1, padding: "10px 12px", borderRadius: 10, background: C.bgSubtle }}>
              <div style={{ fontSize: 10, color: C.textMuted, fontWeight: 600, marginBottom: 3 }}>{s.label}</div>
              <div style={{ fontSize: 14, fontWeight: 800, color: s.color }}>{s.prefix}{fmtVNDShort(s.value)}</div>
            </div>
          ))}
        </div>
      </div>

      <div style={{ padding: "16px", display: "grid", gap: 12 }}>
        {/* Calendar grid */}
        <div style={{ background: C.surfaceDefault, borderRadius: 14, border: `1px solid ${C.borderDefault}`, overflow: "hidden", boxShadow: "0 2px 10px rgba(17,19,18,0.05)" }}>
          {/* Weekday headers */}
          <div style={{ display: "grid", gridTemplateColumns: "repeat(7, 1fr)", background: C.bgSubtle }}>
            {WEEKDAYS.map(d => (
              <div key={d} style={{ padding: "8px 0", textAlign: "center", fontSize: 11, fontWeight: 700, color: d === "CN" ? C.e600 : C.textMuted }}>{d}</div>
            ))}
          </div>

          {/* Days */}
          <div style={{ display: "grid", gridTemplateColumns: "repeat(7, 1fr)", gap: 0 }}>
            {/* Empty cells for offset */}
            {Array.from({ length: firstWeekDay }).map((_, i) => (
              <div key={`empty-${i}`} style={{ aspectRatio: "1", padding: 4, borderRight: `1px solid ${C.borderSubtle}`, borderBottom: `1px solid ${C.borderSubtle}` }}/>
            ))}

            {Array.from({ length: daysInMonth }).map((_, i) => {
              const day = i + 1;
              const ds = dateStr(day);
              const data = dayData[ds];
              const isSelected = ds === selectedDate;
              const isToday = ds === "2026-04-13";
              const colIndex = (firstWeekDay + i) % 7;
              const isSunday = colIndex === 0;

              return (
                <div key={day} onClick={() => setSelectedDate(ds)}
                  style={{ aspectRatio: "1", padding: 4, borderRight: `1px solid ${C.borderSubtle}`, borderBottom: `1px solid ${C.borderSubtle}`, cursor: "pointer", background: isSelected ? C.p50 : "transparent", position: "relative", transition: "background 0.1s" }}>
                  {/* Selected ring */}
                  {isSelected && <div style={{ position: "absolute", inset: 3, borderRadius: 8, border: `1px solid ${C.p400}` }}/>}
                  <div style={{ fontSize: 12, fontWeight: isToday ? 800 : 500, color: isSelected ? C.p800 : isToday ? C.p700 : isSunday ? C.e600 : C.textBase, marginBottom: 2, position: "relative" }}>{day}</div>
                  {isToday && <div style={{ width: 4, height: 4, borderRadius: 999, background: C.p500, margin: "0 auto 2px" }}/>}
                  {data && (
                    <div style={{ position: "relative" }}>
                      {data.income > 0 && <div style={{ height: 2, borderRadius: 999, background: C.s500, marginBottom: 1 }}/>}
                      {data.expense > 0 && <div style={{ height: 2, borderRadius: 999, background: C.e500 }}/>}
                    </div>
                  )}
                  {data && <div style={{ fontSize: 8, color: C.textMuted, textAlign: "center", marginTop: 1 }}>{data.count}</div>}
                </div>
              );
            })}
          </div>
        </div>

        {/* Legend */}
        <div style={{ display: "flex", gap: 16, paddingLeft: 4 }}>
          {[{ color: C.s500, label: "Thu nhập" }, { color: C.e500, label: "Chi tiêu" }].map(l => (
            <div key={l.label} style={{ display: "flex", alignItems: "center", gap: 5 }}>
              <div style={{ width: 12, height: 3, borderRadius: 999, background: l.color }}/>
              <span style={{ fontSize: 11, color: C.textMuted, fontWeight: 500 }}>{l.label}</span>
            </div>
          ))}
        </div>

        {/* Selected day panel */}
        <div style={{ background: C.surfaceDefault, borderRadius: 14, border: `1px solid ${C.borderDefault}`, overflow: "hidden", boxShadow: "0 2px 10px rgba(17,19,18,0.05)" }}>
          <div style={{ padding: "14px 16px", borderBottom: `1px solid ${C.borderSubtle}`, display: "flex", justifyContent: "space-between", alignItems: "center" }}>
            <div>
              <div style={{ fontSize: 13, fontWeight: 700, color: C.textBase }}>{selLabel}</div>
              {selectedData && (
                <div style={{ display: "flex", gap: 12, marginTop: 3 }}>
                  {selectedData.income > 0 && <span style={{ fontSize: 11, fontWeight: 700, color: C.s600 }}>+{fmtVNDShort(selectedData.income)}</span>}
                  {selectedData.expense > 0 && <span style={{ fontSize: 11, fontWeight: 700, color: C.e700 }}>−{fmtVNDShort(selectedData.expense)}</span>}
                </div>
              )}
            </div>
            <span style={{ fontSize: 11, padding: "3px 10px", borderRadius: 999, background: C.bgSubtle, color: C.textMuted, fontWeight: 600 }}>{selectedTxs.length} giao dịch</span>
          </div>
          <div style={{ padding: "0 16px" }}>
            {selectedTxs.length === 0
              ? <EmptyState icon="📭" title="Không có giao dịch" desc="Chưa có giao dịch nào vào ngày này." />
              : selectedTxs.map(tx => <TxItem key={tx.id} tx={tx} />)
            }
          </div>
        </div>
      </div>
    </div>
  );
}
