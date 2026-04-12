Dưới đây là **design direction note** ở level senior product designer — đủ định hướng để team align, nhưng không sa vào pixel detail.

---

# Kakeibo – Design Direction (v1)

## 1. Product intent

Kakeibo không phải là một “analytics dashboard đẹp mắt”.
Đây là một **financial tool để người dùng hiểu, kiểm soát và ra quyết định với tiền của họ**.

UI/UX cần phục vụ 3 hành vi cốt lõi:

* Ghi lại (record)
* Hiểu tình hình (understand)
* Điều chỉnh hành vi (act)

→ Ưu tiên: **clarity > trust > speed > aesthetics**

---

## 2. Design principle

### 2.1 Clarity over decoration

* Mọi yếu tố thị giác phải phục vụ đọc hiểu dữ liệu
* Tránh UI mang tính “trang trí” (decorative glass, blur layers, gradient nặng)

---

### 2.2 Trust through structure

User cần cảm giác:

* số liệu là “thật”
* hệ thống là “ổn định”
* hành động là “có kiểm soát”

→ Thiết kế phải có:

* phân cấp rõ ràng
* surface chắc chắn
* trạng thái minh bạch

---

### 2.3 Calm, not clever

Không cần “wow”.
Cần:

* dễ đọc
* dễ scan
* dễ thao tác lặp lại hàng ngày

---

### 2.4 Consistency over local optimization

Hiện tại UI đang split giữa:

* polished dashboard
* utilitarian CRUD

→ Cần unify thành **một design system nhất quán**, không optimize từng màn riêng lẻ.

---

## 3. Visual direction

### 3.1 Overall tone

**From:**

* modern / soft / glass / airy

**To:**

* modern / calm / structured / trustworthy

---

### 3.2 Surfaces

* Primary surfaces: **solid (white / off-white)**
* Secondary surfaces: subtle elevation (shadow rất nhẹ)
* Hạn chế:

  * transparency
  * blur
  * multi-layer gradient

Glassmorphism chỉ nên:

* dùng rất nhẹ ở top-level (hero / header)
* không dùng trong data-heavy screens (transactions, accounts)

---

### 3.3 Hierarchy

Phân cấp rõ 4 layer:

1. Page background
2. Section container
3. Card (data group)
4. Inline element (row / field)

Không để các layer “hoà vào nhau” như hiện tại.

---

### 3.4 Typography

* Continue: Plus Jakarta Sans / Noto Sans JP
* Emphasize:

  * numbers > labels
  * key metrics có weight rõ ràng
* Tránh:

  * font weight quá đồng đều
  * text nhìn “flat”

---

### 3.5 Color

* Blue vẫn là brand color → dùng cho:

  * primary action
  * highlight state
* Financial signals phải rõ:

  * income: stable positive (không quá neon)
  * expense: rõ nhưng không alarming quá mức
* Tránh:

  * color chỉ để “đẹp”
  * thiếu semantic meaning

---

### 3.6 Shape & spacing

* Radius:

  * giảm từ quá “soft” → **moderate rounded**
* Spacing:

  * giữ rộng, nhưng phải có rhythm rõ
* Shadow:

  * ngắn, sắc nét hơn
  * giảm cảm giác “floating”

---

## 4. Interaction & UX patterns

### 4.1 Data-first interaction

* Màn hình phải trả lời nhanh:

  * tôi có bao nhiêu tiền?
  * tôi đã tiêu gì?
  * có vấn đề gì không?

→ KPI / summary nên rõ ràng nhưng không chiếm hết attention

---

### 4.2 CRUD → Financial workflow

Không chỉ là:

* create / edit / delete

Mà là:

* ghi giao dịch
* kiểm tra lại
* hiểu ảnh hưởng

→ UX cần reflect flow này

---

### 4.3 Feedback & state

* Action phải có feedback rõ nhưng **ngắn gọn**
* Tránh animation dài / decorative
* Ưu tiên:

  * instant response
  * predictable behavior

---

### 4.4 Error & risk visibility

Fintech cần:

* state rõ ràng khi có vấn đề
* không “ẩn lỗi”

---

## 5. Screen-level guidance

### Dashboard

* Role: overview
* Giữ visual polish, nhưng:

  * giảm “presentation feel”
  * tăng readability của số

---

### Transactions / Accounts / Budgets

* Role: operational
* Ưu tiên:

  * clarity
  * density vừa phải
  * scan nhanh
* Không dùng glass / blur ở đây

---

### Forms (create/edit)

* Simple, predictable
* Không cần fancy
* Focus vào:

  * tốc độ nhập
  * giảm cognitive load

---

## 6. Migration strategy

Không cần redesign toàn bộ.

### Step 1 – Foundation

* Define surface system (solid vs glass)
* Define spacing + radius scale
* Define typography hierarchy

### Step 2 – Core screens

* Transactions
* Accounts
  → chuyển về “trustworthy UI” trước

### Step 3 – Dashboard

* align lại với system mới
* giữ polish nhưng giảm noise

---

## 7. Target feeling

Sau khi refactor, user nên cảm thấy:

* “Tôi hiểu tiền của mình”
* “App này đáng tin”
* “Dùng mỗi ngày không mệt”
* “Không cần suy nghĩ nhiều vẫn thao tác được”

---

## 8. One-line direction

**Kakeibo nên là một “calm, trustworthy financial tool” — không phải một “beautiful analytics dashboard”.**
