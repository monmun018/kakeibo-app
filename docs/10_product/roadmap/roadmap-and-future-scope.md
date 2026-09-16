# Roadmap Và Phạm Vi Tương Lai

## Mục đích
- Ghi lại phạm vi sản phẩm hướng tương lai mà không trộn vào tài liệu canonical về trạng thái hiện tại.

## Phạm vi
- Chỉ bao phủ các chủ đề roadmap sản phẩm.
- Cố ý không đưa chi tiết triển khai kỹ thuật.

## Mốc nền hiện tại
- Sản phẩm monolith-first với identity, ledger, budgets, reporting, PDF import, receipt OCR ở mức một phần, và hộp thư thông báo in-app bền vững (PostgreSQL-backed, account-scoped, event-projected inbox với 90-day retention).

## Phạm vi ngắn hạn
- Cải thiện chất lượng import và UX.
- Cải thiện dashboard.
- Hardening rollout theo hướng ledger-first và các invariant.
- Hoàn thiện receipt OCR đủ mức sẵn sàng production.

## Phạm vi trung hạn
- Giao dịch lặp lại.
- Dedupe tốt hơn và mapping category tốt hơn trong import.
- Nâng chất lượng analytics và reporting.
- Hoàn thiện hơn về navigation và tốc độ workflow.

## Phạm vi dài hạn
- Chia sẻ hộ gia đình với role phong phú hơn.
- Savings goals.
- Tích hợp ứng dụng di động.
- Kênh thông báo mở rộng (push notification, email, SMS) và tùy chọn cấu hình thông báo (per-category notification preferences).
- Nâng cấp OCR nâng cao và tinh chỉnh model/provider.

## Giả định
- Các mục tương lai trong tài liệu này thể hiện định hướng, không phải cam kết bàn giao.
- Mức độ ưu tiên thực tế còn phụ thuộc vào quyết định sản phẩm và kỹ thuật sau khi giảm technical debt hiện tại.

## Tài liệu liên quan
- [capability-map.md](../domain/capability-map.md)
- [product-gaps-and-known-limitations.md](../business-rules/product-gaps-and-known-limitations.md)
