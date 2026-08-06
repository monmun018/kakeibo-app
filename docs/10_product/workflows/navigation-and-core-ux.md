# Điều Hướng Và UX Cốt Lõi

## Mục đích
- Mô tả kiến trúc thông tin chính và hành vi điều hướng hướng người dùng.

## Phạm vi
- Bao phủ phân cấp điều hướng, kỳ vọng với deep navigation, và định hướng nhập transaction nhanh.
- Không áp đặt chi tiết triển khai vượt quá những gì người dùng cần trải nghiệm.

## Kiến trúc thông tin

```text
Overview
  Dashboard

Ledger
  Transactions
  Accounts
  Categories
  Budgets
  Calendar

Tools
  Import PDF
  Receipt OCR
  Automation (future)

System
  Settings
  Profile
```

## Quy tắc UX
- `Ledger` là khu vực làm việc chính.
- Các đường dẫn sâu vẫn cần dễ hiểu thông qua breadcrumb.
- Khi quay lại trang trước, hệ thống nên giữ lại ngữ cảnh hữu ích khi có thể.
- `New Transaction` nên hiển thị gần khu vực làm việc transaction đang hoạt động.

## Định hướng nhập transaction nhanh
- Luồng nhập liệu cần ưu tiên tốc độ và sự chắc chắn.
- Trình tự tư duy của người dùng là:
  1. amount
  2. category or transfer target
  3. account
  4. save and continue

## Trạng thái hiện tại
- Cấu trúc điều hướng và hướng rapid-entry đã được thiết kế.
- Một phần UX liên quan đến lưu trạng thái và automation vẫn còn ở mức tương lai hoặc một phần.

## Tài liệu liên quan
- [calendar.md](calendar.md)
- [frontend-and-navigation.md](../../20_engineering/frontend/frontend-and-navigation.md)
