# Hệ Màu

## Mục đích
- Xác định hệ màu mặc định đang được app frontend sử dụng cho shell, surface, border, text và các trạng thái ngữ nghĩa tài chính.
- Nguồn sự thật hiện tại nằm ở `frontend/src/app/globals.css` và được expose qua `frontend/tailwind.config.ts`.

## Bảng màu cốt lõi
- `Brand / Primary`: `#1D8C70` (`--color-primary-700`)
- `Brand Strong`: `#12614F` (`--color-primary-900`)
- `Brand Soft`: `#DAF4EB` (`--color-primary-100`)
- `Canvas Background`: `#F6F7F5` (`--color-bg-canvas`)
- `Surface Default`: `#FFFFFF` (`--color-surface-default`)
- `Surface Soft`: `#F1F4F2` (`--color-surface-soft`)
- `Border Default`: `#D7DBD8` (`--color-border-default`)
- `Text Strong`: `#171A18` (`--color-text-strong`)
- `Text Muted`: `#66706A` (`--color-text-muted`)
- `Accent Warm`: `#DDBF42` (`--color-accent-500`)

## Quy tắc sử dụng
- Dùng `Brand / Primary` cho CTA chính, trạng thái active, selected state, focus-adjacent emphasis, và điều hướng đang được chọn.
- Dùng `Brand Soft` cho selected chip, khối highlight nhẹ, panel hỗ trợ, và background tint của trạng thái được chọn.
- Dùng `Accent Warm` cho budget warning, forecast highlight, savings goal, và các điểm nhấn cần cảm giác ấm nhưng không báo động.
- Dùng `Canvas Background` cho nền shell mặc định; dùng `Surface Default` hoặc `Surface Soft` cho card, dialog, form, và panel nội dung.
- Dùng `Text Strong` cho heading, label chính, icon mặc định; dùng `Text Muted` cho supporting copy, metadata, caption, và helper text.

## Ghi chú triển khai
- Dùng family `success`, `error`, `info` cho trạng thái semantic:
  `success-100 = #DDF6E2`, `error-100 = #FCE9E9`, `info-100 = #EBF4FE` là các soft background đang phù hợp nhất cho UI app.
- Không dùng màu semantic làm nền lớn; ưu tiên tint nhẹ hoặc accent nhỏ.
- Alias tương thích hiện đang dùng trong app gồm: `--brand`, `--brand-soft`, `--app-bg`, `--surface-1`, `--success-soft`, `--danger-soft`.
- Repo vẫn còn một số tài liệu và màn hình cũ dùng palette xanh dương legacy; các giá trị đó không còn là source of truth cho system theme hiện tại.
- Khi cần file tham chiếu trực quan, mở `docs/ui/kakeibo-theme-color-system.html`.
