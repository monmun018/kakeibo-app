# Tài liệu Kakeibo

Đây là điểm vào duy nhất cho tài liệu dự án. Nội dung canonical được duy trì bằng tiếng Việt; tên thư mục và file dùng tiếng Anh ASCII để đường dẫn ổn định.

## Bắt đầu từ đâu

1. [Tổng quan và bản đồ tài liệu](00_overview/README.md)
2. [Sản phẩm và nghiệp vụ](10_product/README.md)
3. [Kỹ thuật và kiến trúc](20_engineering/README.md)
4. [Vận hành hệ thống](30_operations/README.md)
5. [Tiêu chuẩn repository](40_standards/README.md)

## Cấu trúc

- `00_overview`: cách tổ chức và mapping từ cấu trúc cũ.
- `10_product`: domain, business rule, workflow và roadmap.
- `20_engineering`: kiến trúc, backend, frontend và API.
- `30_operations`: deployment, observability và security.
- `40_standards`: quy tắc Git, backend (như [package-and-class-naming-policy](40_standards/backend/package-and-class-naming-policy.md)) và frontend đang có hiệu lực.
- `90_archive`: chỉ giữ tài liệu lịch sử còn giá trị truy vết.

## Nguyên tắc bảo trì

- Mỗi chủ đề chỉ có một tài liệu canonical.
- Tài liệu hiện hành phải nằm trong nhóm `00` đến `40`; không dùng archive làm nguồn triển khai.
- Cập nhật link khi di chuyển hoặc đổi tên tài liệu.
- Nội dung tài liệu dùng tiếng Việt; tên định danh kỹ thuật và comment trong source code tiếp tục dùng tiếng Anh.
