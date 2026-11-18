# Quy Tắc Bảo Mật, Secret Và Dữ Liệu Kiểm Thử (Privacy & Fixtures)

## 1. Mục đích và Phạm vi

Tài liệu này là nguồn chuẩn cho việc bảo vệ dữ liệu cá nhân (PII), quản lý secret/credential và sử dụng dữ liệu mẫu (test fixtures) trên toàn bộ repository (`backend/`, `frontend/`, `ocr-service/`, `docs/`, `tools/`).

## 2. Bảo vệ Dữ liệu Cá nhân & Tài chính (No Real PII in Git)

- **Tuyệt đối không commit dữ liệu cá nhân hoặc tài chính thật** vào mã nguồn, test fixture, tài liệu, log hoặc nội dung PR/Issue, bao gồm:
  - File CSV/PDF sao kê ngân hàng hoặc PayPay xuất từ tài khoản thật.
  - Ảnh biên lai/hóa đơn thật chứa thông tin nhận dạng cá nhân hoặc giao dịch riêng tư.
  - Email thật, raw MIME message thật, địa chỉ forwarding thật, verification URL thật hoặc user ID/email cá nhân thật.
- **Test fixtures `MUST` dùng dữ liệu tổng hợp (synthetic / deterministic)**:
  - Ví dụ hợp lệ: `backend/src/test/resources/fixtures/csv/paypay_synthetic_en.csv`, `paypay_synthetic_jp.csv` và các deterministic MIME fixture trong `backend/src/test/resources/mail-import/`.
- Nếu cần kiểm tra dữ liệu thật để tái hiện sự cố trên máy cục bộ, chỉ lưu trong thư mục được `.gitignore` loại trừ (như `.local-fixtures/`) và **không** `git add` hoặc dẫn raw data lên issue/PR.

## 3. Quản lý Secret, Credential và Cấu hình Môi trường

- Tên biến môi trường dùng định dạng `UPPER_SNAKE_CASE`.
- **Không** hardcode hoặc commit secret, password, token, private key, `JWT_SECRET`, `AUTH_TOKEN_ENCRYPTION_KEY`, `BFF_SHARED_SECRET`, SMTP/Gmail/AWS credential vào source code, test fixture, Docker build argument, image `ENV`, biến `NEXT_PUBLIC_*`, log hoặc báo cáo.
- Cấu hình cục bộ lưu ở file đã gitignored (`.env`, `frontend/.env.local`, `ocr-service/deploy/ocr.env`). Cấu hình mẫu chỉ đặt placeholder không nhạy cảm trong `.env.example` / `.env.prod.example`.
- Trên production, toàn bộ secret do secret store / Jenkins runtime quản lý theo [Deployment, observability và security](../../30_operations/deployment-observability-and-security.md).

## 4. Ranh giới Phiên và Auth BFF

- Access token và refresh token JWT chỉ tồn tại phía server (Next.js BFF + Redis session + Spring backend); trình duyệt chỉ nhận cookie phiên opaque `HttpOnly` với `SameSite=Lax`.
- Không lưu token vào `localStorage`, `sessionStorage`, biến global trình duyệt hoặc auth JSON trả về client.
- Các bất biến source boundary của auth được kiểm tra tự động trong `frontend/src/__tests__/auth-source-audit.test.ts` và kiểm tra hạ tầng production trong `frontend/src/__tests__/production-deployment-audit.test.ts`.
