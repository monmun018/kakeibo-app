# Thiết Kế UI/UX: Liên Kết Ngân Hàng (Bank Integration)

> **Trạng thái:** Đã triển khai trên nhánh `feat/frontend-bank-redesign`  
> **Phạm vi:** Navigation, AppShell Header, Hub `/banks`, Import `/banks/mufg/import`, Rules `/banks/mufg/rules`

---

## 1. Bối Cảnh & Vấn Đề Trước Thay Đổi

Trong giai đoạn đầu phát triển tính năng tích hợp dữ liệu ngân hàng Mitsubishi UFJ (MUFG), giao diện gặp một số hạn chế về mặt cấu trúc thông tin (Information Architecture) và ngôn ngữ thị giác (Visual Design):

1. **Sidebar Navigation bị phân cấp thừa:** Xuất hiện menu con xổ xuống chứa riêng mục `MUFG` dưới `銀行連携`, gây rườm rà và không mở rộng tự nhiên khi bổ sung thêm các ngân hàng khác như SMBC hay Mizuho.
2. **Thiếu tính nhất quán với Header của AppShell:** Trang tự render một hero banner to màu đỏ trong nội dung; không khai thác sticky header chuẩn (`app-shell-top-header`), gây giật layout và lệch nhịp cuộn so với các màn hình giao dịch, ngân sách, tài khoản.
3. **Chưa có màn hình Hub tổng quan `/banks`:** Người dùng bị dẫn thẳng vào `/banks/mufg`, thiếu một trung tâm quản lý danh sách các tài khoản ngân hàng và tổng quan số dư.
4. **Lúng túng trong luồng dữ liệu giao dịch:** Nguy cơ trùng lặp giao diện khi cân nhắc có nên xây dựng thêm bảng lịch sử giao dịch riêng cho ngân hàng trong khi màn hình `/transactions` vốn đã hỗ trợ lọc theo tài khoản rất mạnh mẽ.
5. **Trải nghiệm chọn file CSV bất tiện:** Vùng upload sử dụng thẻ nét đứt lớn với dòng chữ dạng `<label>` nhỏ khó thao tác; thiếu card hiển thị thông tin tệp đã chọn.
6. **Xung đột bảng màu (Branding Clash):** Việc đưa toàn bộ màu đỏ nhận diện của MUFG (`bg-red-600`, viền đỏ, checkbox focus đỏ) vào giao diện gây cảm giác chói gắt, xung đột với hệ thống Design Tokens chủ đạo (xanh forest và neutral) của Kakeibo.

---

## 2. Các Quyết Định Thiết Kế & Nguyên Lý UI/UX

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                             KAKEIBO APP SHELL                               │
├──────────────┬──────────────────────────────────────────────────────────────┤
│ SIDEBAR      │ TOP HEADER: [ Landmark ] 銀行連携               [ インポート ] │
│              ├──────────────────────────────────────────────────────────────┤
│ • Tổng quan  │ HUB /banks/                                                  │
│ • Giao dịch  │ ┌──────────────────┐ ┌──────────────────┐ ┌────────────────┐ │
│ • Lịch       │ │ Tổng số dư: ¥100k│ │ Số tài khoản: 1  │ │ Status: 利用可能│ │
│ • Ngân sách  │ └──────────────────┘ └──────────────────┘ └────────────────┘ │
│ • Tài khoản  │                                                              │
│              │ DANH SÁCH TÀI KHOẢN NGÂN HÀNG                                │
│ ───────────  │ ┌──────────────────────────────────────────────────────────┐ │
│ • Công cụ    │ │ [ Landmark ] 三菱UFJ銀行 普通預金 · JPY [MUFG]  [ 連携中 ] │ │
│ • 銀行連携    │ │ Số dư: ￥100,000                                          │ │
│              │ │ [ 明細を取り込む (Import) ]    [ 取引履歴 (Xem tsx) ]     │ │
│ • Cài đặt    │ └──────────────────────────────────────────────────────────┘ │
│              │                                                              │
│              │ CÀI ĐẶT TỰ ĐỘNG HOÁ                                          │
│              │ ┌──────────────────────────────────────────────────────────┐ │
│              │ │ [ Sliders ] インポートルール・自動仕訳 (0 件設定中)   [ → ]│ │
│              │ └──────────────────────────────────────────────────────────┘ │
└──────────────┴──────────────────────────────────────────────────────────────┘
```

### 2.1. Đơn cấp hoá Sidebar Navigation (Flat & Scalable Nav)
- **Thiết kế:** Bỏ dropdown con `MUFG` (`children`), chuyển mục `銀行連携` thành liên kết đơn trỏ trực tiếp đến route `/banks`.
- **Lý do:**
  - Giảm số lượt click và giảm tải nhận thức cho người dùng.
  - Định vị `銀行連携` là **Hub tích hợp đa ngân hàng**, sẵn sàng cho các nhà cung cấp tương lai (SMBC, Mizuho, ví điện tử) mà không làm vỡ cấu trúc menu bên.
  - Kích thước chữ nhãn tuân thủ nghiêm ngặt quy định chuẩn `14px` của Kakeibo.

### 2.2. Header Đồng Bộ Với AppShell
- **Thiết kế:**
  - Tích hợp hook `usePageHeader({ title: t("nav.bankIntegration") })`.
  - Tiêu đề `銀行連携` hiển thị trên sticky top header (`72px`, hỗ trợ backdrop-blur).
  - Tích hợp nút tắt tác vụ nhanh `[ 明細インポート ]` ngay trên header.
  - Loại bỏ hoàn toàn hero banner đỏ trong nội dung để trang bắt đầu ngay bằng số liệu trực quan.
- **Lý do:** Giữ nhịp cuộn đồng nhất với các trang lõi (`/transactions`, `/accounts`, `/budgets`), tránh tình trạng nhảy khung nhìn khi chuyển tab.

### 2.3. Cấu trúc Màn hình Hub `/banks/`
Giao diện Hub được tổ chức thành 3 khối mạch lạc:

1. **Thanh Thống kê Tổng quan (Metric Cards):**
   - *Tổng số dư ngân hàng liên kết:* Định dạng tiền tệ nổi bật (`font-mono text-2xl font-bold tabular-nums`).
   - *Số lượng tài khoản đã kết nối:* Đếm nhanh số tài khoản hoạt động.
   - *Trạng thái liên kết:* Badge xanh `利用可能` kèm icon `CheckCircle2` tạo sự tin cậy.
2. **Danh sách Thẻ Tài khoản Ngân hàng (Bank Account Cards):**
   - Mỗi tài khoản hiển thị dưới dạng thẻ tương tác cao (Interactive Surface):
     - Icon ngân hàng `Landmark` đặt trên nền dịu `var(--color-primary-100)`.
     - Tên tài khoản, loại tiền tệ và badge nhà cung cấp (`MUFG · JPY`).
     - Số dư hiện tại hiển thị rõ ràng.
     - **Nút [ 明細を取り込む ] (Primary):** Điều hướng tới màn hình Import với tài khoản đã được chọn sẵn (`/banks/mufg/import?accountId=<id>`).
     - **Nút [ 取引履歴 ] (Secondary):** Điều hướng tới `/transactions?accountId=<id>`.
3. **Phần Cài đặt Tự Động Hoá (Automation Section):**
   - Thẻ liên kết nhanh tới màn hình quản lý quy tắc (`/banks/mufg/rules`), hiển thị số lượng quy tắc đang hoạt động.
4. **Trạng thái Chưa có Tài khoản (Empty State):**
   - Nếu chưa có tài khoản ngân hàng, hiển thị Empty State trang nhã kèm nút CTA "MUFG口座を作成" dẫn tới modal tạo tài khoản.

---

### 2.4. Phân Định Rõ Ràng Giữa Hub, Import và Giao Dịch

| Nhiệm vụ | Màn hình đảm nhiệm | Lý do thiết kế |
| :--- | :--- | :--- |
| **Quản lý danh sách & số dư** | Hub `/banks/` | Đóng vai trò Dashboard điều phối, giúp người dùng nắm nhanh tổng tài sản ngân hàng và trạng thái kết nối. |
| **Xem & tra cứu lịch sử giao dịch** | `/transactions?accountId=<id>` | **Không dựng bảng giao dịch trùng lặp trong `/banks`**. Tận dụng 100% sức mạnh sẵn có của màn hình giao dịch chung: lọc theo khoảng ngày, lọc danh mục, tìm kiếm từ khoá, phân trang và chỉnh sửa inline. |
| **Nhập sao kê CSV & phân loại** | Màn hình riêng `/banks/mufg/import` | Import là tác vụ chuyên sâu với tải nhận thức cao: tải file, xem trước dữ liệu, phát hiện trùng lặp, điều chỉnh danh mục/tài khoản đích đề xuất và commit giao dịch. Cần không gian toàn màn hình để người dùng tập trung đối soát. |

---

### 2.5. Tối Ưu Nút Chọn File CSV & Card Trạng Thái Upload
- **Trước:** Ô nét đứt lớn chứa text link `<label>` nhỏ màu đỏ khó bấm, không có phản hồi trực quan về file.
- **Sau:**
  - Trang bị nút bấm rõ ràng: `<button type="button">` kèm icon `FileSpreadsheet` với nhãn **「ファイルを選択」**.
  - Hỗ trợ cả 2 hình thức: Click nút mở trình duyệt file hoặc kéo thả (drag & drop) trực tiếp vào vùng nét đứt.
  - **Card Trạng Thái Tệp:** Khi chọn xong file, hiển thị card thông tin gồm:
    - Icon file `FileCheck`.
    - Tên tệp và kích thước (ví dụ: `mufg_202607.csv (12 KB)`).
    - Badge xanh lá `準備完了` (Sẵn sàng).
    - Nút đổi file và nút xoá file `[ ✕ ]` tiện lợi.

---

### 2.6. Chuẩn Hoá 100% Theme Màu Hệ Thống (Design Tokens)

Loại bỏ toàn bộ các class màu đỏ hardcoded của thương hiệu MUFG, đưa về hệ thống Design Tokens thống nhất của Kakeibo:

| Thành phần UI | Mã màu cũ (Hardcoded MUFG) | Token chuẩn Kakeibo mới |
| :--- | :--- | :--- |
| **Nút hành động chính (CTA)** | `bg-red-600 hover:bg-red-700` | `bg-[var(--color-primary-800)] hover:bg-[var(--color-primary-900)] text-white shadow-[var(--shadow-button-primary)]` |
| **Icon Container** | `bg-red-50 text-red-600` | `bg-[var(--color-primary-100)] text-[var(--color-primary-800)] dark:bg-[rgba(44,184,150,0.18)]` |
| **Viền vùng Dropzone** | `border-dashed hover:border-red-500` | `border-dashed hover:border-[var(--color-primary-400)]` |
| **Checkbox bảng xem trước** | `text-red-600 focus:ring-red-500` | `text-[var(--color-primary-800)] focus:ring-[var(--focus-ring)]` |
| **Nút phụ / Nút xem lịch sử** | N/A | `border-[var(--color-border-default)] bg-[var(--color-surface-default)] hover:bg-[var(--color-surface-muted)]` |
| **Màu đỏ (`--color-error-*`)** | Dùng tràn lan cho thương hiệu | **Bảo lưu nghiêm ngặt:** Chỉ sử dụng cho thông báo lỗi kỹ thuật và thao tác xoá dữ liệu nguy hiểm. |

---

## 3. Bản Đồ Tệp & Trách Nhiệm Kỹ Thuật

```
frontend/src/
├── lib/
│   └── navigation.ts                  # Cấu hình menu đơn cấp /banks
├── app/(protected)/
│   ├── banks/
│   │   ├── page.tsx                   # Route chính thức /banks -> mount BanksHubScreen
│   │   └── mufg/
│   │       ├── page.tsx               # Route backward-compatible -> mount BanksHubScreen
│   │       ├── import/page.tsx        # Route màn hình Import CSV
│   │       └── rules/page.tsx         # Route màn hình quản lý Rules
│   └── tools/page.tsx                 # Cập nhật EntryCard trỏ tới /banks
├── features/banks-mufg/
│   ├── BanksHubScreen.tsx             # Màn hình Hub quản lý tài khoản ngân hàng mới
│   ├── MufgHubScreen.tsx              # Re-export BanksHubScreen cho compatibility
│   ├── MufgImportScreen.tsx           # Tối ưu nút chọn file & chuẩn hoá màu hệ thống
│   ├── MufgRulesScreen.tsx            # Chuẩn hoá header & link điều hướng
│   └── index.ts                       # Export công khai BanksHubScreen
└── __tests__/
    ├── navigation.test.ts             # Unit test cho route /banks phẳng
    └── features/banks-mufg/
        └── mufg-feature.test.tsx      # Test suite cho Hub, nút chọn file và quy trình Import
```

---

## 4. Hướng Mở Rộng Tiếp Theo (Future Scope)

1. **Hỗ trợ thêm ngân hàng (Multi-provider Support):** Kiến trúc Hub `/banks` hiện tại đã sẵn sàng để thêm Sumitomo Mitsui Banking Corporation (SMBC - providerCode: 102) và Mizuho Bank (providerCode: 103) mà không cần thay đổi layout.
2. **Đồng bộ tự động qua API:** Cho phép cấu hình webhook hoặc API sync định kỳ bên cạnh luồng import CSV thủ công.
3. **Smart Rule Suggestions:** Đề xuất tạo quy tắc tự động trực tiếp ngay trên bảng xem trước khi phát hiện các giao dịch lặp lại thường xuyên.
