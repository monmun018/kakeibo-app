import { useState, useRef, ElementType } from "react";
import { Upload, Camera, Download, Shield, Database, FileText, CheckCircle, Zap, AlertCircle } from "lucide-react";
import { C } from "../data/mockData";

interface ToolCard {
  icon: ElementType;
  emoji: string;
  title: string;
  desc: string;
  badge?: string;
  badgeColor?: string;
  action: string;
  onAction: () => void;
  tags?: string[];
}

export default function Tools() {
  const [ocrState, setOcrState] = useState<"idle"|"scanning"|"done">("idle");
  const [importState, setImportState] = useState<"idle"|"parsing"|"done"|"error">("idle");
  const [importedCount, setImportedCount] = useState(0);
  const fileRef = useRef<HTMLInputElement>(null);

  function simulateOCR() {
    setOcrState("scanning");
    setTimeout(() => setOcrState("done"), 2000);
  }

  function simulateImport(file: File) {
    setImportState("parsing");
    setTimeout(() => {
      if (file.name.endsWith(".csv") || file.name.endsWith(".xlsx")) {
        setImportedCount(Math.floor(Math.random() * 30) + 10);
        setImportState("done");
      } else {
        setImportState("error");
      }
    }, 1800);
  }

  function handleExport() {
    const content = "date,type,amount,note,category\n2026-04-13,expense,65000,Phở bò sáng,Ăn uống";
    const blob = new Blob([content], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url; a.download = "kakeibo-export.csv"; a.click();
    URL.revokeObjectURL(url);
  }

  const tools: ToolCard[] = [
    {
      icon: Upload, emoji: "📂",
      title: "Nhập dữ liệu",
      desc: "Nhập giao dịch từ file CSV hoặc Excel. Hỗ trợ định dạng chuẩn từ các ngân hàng Việt Nam.",
      badge: "CSV / XLSX",
      badgeColor: C.i100,
      action: importState === "idle" ? "Chọn file" : importState === "parsing" ? "Đang xử lý..." : importState === "done" ? `✓ Đã nhập ${importedCount} giao dịch` : "Lỗi định dạng",
      onAction: () => fileRef.current?.click(),
      tags: ["Vietcombank", "Techcombank", "BIDV", "MBBank"],
    },
    {
      icon: Camera, emoji: "📸",
      title: "Quét hóa đơn (OCR)",
      desc: "Chụp hoặc tải lên ảnh hóa đơn, biên lai. AI tự động nhận diện số tiền và danh mục.",
      badge: "AI",
      badgeColor: C.p100,
      action: ocrState === "idle" ? "Chụp / Tải ảnh" : ocrState === "scanning" ? "Đang nhận diện..." : "✓ Hoàn thành",
      onAction: simulateOCR,
      tags: ["Hóa đơn điện tử", "Biên lai", "Hóa đơn bán lẻ"],
    },
    {
      icon: Download, emoji: "📤",
      title: "Xuất dữ liệu",
      desc: "Xuất toàn bộ giao dịch ra file CSV để sử dụng trong Excel, Google Sheets hoặc lưu trữ.",
      badge: "CSV",
      badgeColor: C.s100,
      action: "Xuất file CSV",
      onAction: handleExport,
      tags: ["Tất cả giao dịch", "Theo tháng", "Theo danh mục"],
    },
    {
      icon: Shield, emoji: "🔒",
      title: "Sao lưu & Khôi phục",
      desc: "Sao lưu dữ liệu tài chính của bạn lên thiết bị hoặc cloud. Khôi phục khi cần thiết.",
      badge: "Bảo mật",
      badgeColor: C.a100,
      action: "Sao lưu ngay",
      onAction: () => alert("Tính năng đang phát triển!"),
      tags: ["Mã hóa AES-256", "Google Drive", "iCloud"],
    },
    {
      icon: Database, emoji: "🗃️",
      title: "Quản lý dữ liệu",
      desc: "Xem dung lượng dữ liệu đang dùng, xóa dữ liệu cũ hoặc đặt lại toàn bộ ứng dụng.",
      action: "Quản lý",
      onAction: () => alert("Tính năng đang phát triển!"),
      tags: ["Xóa dữ liệu cũ", "Đặt lại ứng dụng"],
    },
    {
      icon: FileText, emoji: "📑",
      title: "Báo cáo tài chính",
      desc: "Tạo báo cáo thu chi theo tháng, quý, năm. Xuất ra PDF để xem hoặc chia sẻ.",
      badge: "PDF",
      badgeColor: C.e100,
      action: "Tạo báo cáo",
      onAction: () => alert("Tính năng đang phát triển!"),
      tags: ["Theo tháng", "Theo quý", "Theo năm"],
    },
  ];

  return (
    <div style={{ minHeight: "100%", background: C.bgCanvas, paddingBottom: 80 }}>
      {/* Header */}
      <div style={{ background: C.surfaceDefault, borderBottom: `1px solid ${C.borderSubtle}`, padding: "16px 20px", position: "sticky", top: 0, zIndex: 20 }}>
        <h1 style={{ margin: "0 0 3px", fontSize: 18, fontWeight: 800, color: C.textStrong }}>Công cụ</h1>
        <p style={{ margin: 0, fontSize: 12, color: C.textMuted }}>Nhập, xuất dữ liệu và các tiện ích bổ sung</p>
      </div>

      {/* Hidden file input */}
      <input ref={fileRef} type="file" accept=".csv,.xlsx,.xls" style={{ display: "none" }} onChange={e => { const f = e.target.files?.[0]; if (f) simulateImport(f); }} />

      <div style={{ padding: "16px" }}>
        {/* Quick tip */}
        <div style={{ background: `linear-gradient(135deg, ${C.p50} 0%, ${C.a50} 100%)`, border: `1px solid ${C.p100}`, borderRadius: 12, padding: "14px 16px", marginBottom: 16, display: "flex", alignItems: "flex-start", gap: 10 }}>
          <Zap size={16} style={{ color: C.p600, flexShrink: 0, marginTop: 1 }} />
          <div>
            <div style={{ fontSize: 13, fontWeight: 700, color: C.p900, marginBottom: 3 }}>Mẹo nhanh</div>
            <p style={{ margin: 0, fontSize: 12, color: C.textMuted, lineHeight: 1.6 }}>
              Dùng tính năng quét OCR để ghi nhanh hóa đơn mà không cần nhập tay. AI sẽ tự động điền số tiền, ngày và danh mục phù hợp.
            </p>
          </div>
        </div>

        {/* Tools grid */}
        <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fill, minmax(290px, 1fr))", gap: 12 }}>
          {tools.map((tool, i) => {
            const Icon = tool.icon;
            const isLoading = (i === 0 && importState === "parsing") || (i === 1 && ocrState === "scanning");
            const isDone = (i === 0 && importState === "done") || (i === 1 && ocrState === "done");
            const isError = i === 0 && importState === "error";

            return (
              <div key={i} style={{ background: C.surfaceDefault, borderRadius: 14, border: `1px solid ${isDone ? C.p200 : isError ? C.e200 || "#f8cece" : C.borderDefault}`, padding: "18px", boxShadow: "0 2px 10px rgba(17,19,18,0.04)", transition: "border-color 0.2s" }}>
                <div style={{ display: "flex", alignItems: "flex-start", justifyContent: "space-between", marginBottom: 12 }}>
                  <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
                    <div style={{ width: 42, height: 42, borderRadius: 12, background: C.bgSubtle, display: "flex", alignItems: "center", justifyContent: "center", fontSize: 22 }}>{tool.emoji}</div>
                    <div>
                      <div style={{ fontSize: 14, fontWeight: 700, color: C.textBase }}>{tool.title}</div>
                      {tool.badge && (
                        <span style={{ fontSize: 10, padding: "2px 8px", borderRadius: 999, background: tool.badgeColor || C.bgSubtle, color: C.textMuted, fontWeight: 700 }}>{tool.badge}</span>
                      )}
                    </div>
                  </div>
                  {isDone && <CheckCircle size={18} style={{ color: C.s600, flexShrink: 0 }} />}
                  {isError && <AlertCircle size={18} style={{ color: C.e700, flexShrink: 0 }} />}
                </div>

                <p style={{ margin: "0 0 12px", fontSize: 12, color: C.textMuted, lineHeight: 1.6 }}>{tool.desc}</p>

                {tool.tags && (
                  <div style={{ display: "flex", flexWrap: "wrap", gap: 5, marginBottom: 12 }}>
                    {tool.tags.map(tag => (
                      <span key={tag} style={{ fontSize: 10, padding: "3px 8px", borderRadius: 999, background: C.bgSubtle, color: C.textMuted, fontWeight: 600 }}>{tag}</span>
                    ))}
                  </div>
                )}

                <button
                  onClick={tool.onAction}
                  disabled={isLoading}
                  style={{
                    width: "100%", padding: "10px", borderRadius: 9,
                    border: `1px solid ${isDone ? C.p300 : isError ? C.e400 : C.borderDefault}`,
                    background: isDone ? C.p50 : isError ? C.e50 : C.bgSubtle,
                    color: isDone ? C.p800 : isError ? C.e800 : C.textBase,
                    fontSize: 13, fontWeight: 700, cursor: isLoading ? "not-allowed" : "pointer",
                    opacity: isLoading ? 0.7 : 1,
                    display: "flex", alignItems: "center", justifyContent: "center", gap: 6,
                    transition: "all 0.15s",
                  }}
                >
                  {isLoading && <span style={{ width: 14, height: 14, border: `2px solid ${C.p400}`, borderTopColor: "transparent", borderRadius: 999, animation: "spin 0.8s linear infinite", display: "inline-block" }}/>}
                  <Icon size={14} />
                  {tool.action}
                </button>
              </div>
            );
          })}
        </div>
      </div>
      <style>{`@keyframes spin { to { transform: rotate(360deg); } }`}</style>
    </div>
  );
}