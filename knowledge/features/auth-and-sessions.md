---
title: Auth & Trusted Browser Sessions
category: feature
status: canonical
verified_against:
  - backend/src/main/java/kakeibo/contexts/identity
  - backend/src/main/java/kakeibo/platform/security
  - frontend/src/auth
  - frontend/src/app/api/auth
  - frontend/src/features/reauth
  - frontend/src/features/profile
  - frontend/src/features/settings
last_verified: 2026-11-19
migrated_from:
  - https://github.com/monmun018/kakeibo-app/issues/269
---

# Auth & Trusted Browser Sessions

> Quản lý danh tính người dùng (đăng ký, đăng nhập mật khẩu/Google, đặt lại mật khẩu, hồ sơ), phiên trình duyệt qua **Next.js BFF + Redis**, cơ chế **Trusted Browser Session (30 ngày idle / 90 ngày absolute + rollover)**, **Refresh-Token Family Rotation** chống tái sử dụng và **Step-up Re-authentication** cho tác vụ nhạy cảm.

## Tóm tắt & Phạm vi

- **Trạng thái**: `canonical` (đã triển khai đầy đủ trên Backend + Next.js BFF + Redis + Frontend UI).
- **Nguyên tắc cốt lõi**:
  - Trình duyệt chỉ giữ cookie opaque `kakeibo_session` (`HttpOnly`, `Secure`, `SameSite=Lax`, `Path=/`), **không bao giờ** thấy Access JWT, Refresh Token hay Reauth Proof gốc.
  - Redis lưu bộ token theo khóa băm `SHA-256(sessionId)` và điều phối refresh single-flight.
  - PostgreSQL là nguồn thẩm quyền duy nhất (authoritative) cho refresh-token family, hạn idle/absolute, thu hồi từ xa và step-up proof.

## Luồng hoạt động tổng thể (Issue #269)

```mermaid
sequenceDiagram
    participant U as Trình duyệt
    participant B as Next.js BFF
    participant R as Redis
    participant S as Spring Boot
    participant P as PostgreSQL

    U->>B: Đăng nhập
    B->>S: Xác thực và yêu cầu cấp phiên
    S->>P: Tạo refresh-token family
    S-->>B: Token và hạn idle / absolute
    B->>R: Lưu token theo khóa băm của session ID
    B-->>U: Set-Cookie kakeibo_session
    Note over U,B: Cookie chỉ chứa session ID<br/>HttpOnly, Secure, SameSite=Lax, Path=/<br/>Thiết bị tin cậy có Max-Age theo hạn absolute

    alt REST, polling hoặc mở lại SSE
        U->>B: Gửi request kèm cookie
        B->>R: Đọc phiên và access token
        opt Cần refresh
            B->>S: Xoay token trong hạn hiện tại
            S-->>B: Token mới, giữ nguyên cả hai hạn
            B->>R: Cập nhật bộ token
        end
        B->>S: Gửi request với access token
        S->>P: Spring Security kiểm tra family
        S-->>U: BFF chuyển tiếp kết quả hoặc stream
    else Người dùng mở app hoặc thao tác
        U->>B: POST /api/auth/session
        B->>R: Đọc phiên
        opt Đến lúc refresh foreground
            B->>S: Yêu cầu refresh foreground
            S->>P: Cập nhật idle 30 ngày hoặc cấp kỳ 90 ngày mới
            S-->>B: Token và hạn phiên hiện tại
            B->>R: Cập nhật phiên và TTL
        end
        B-->>U: Đồng bộ hạn cookie tin cậy với cùng session ID
    end

    opt Đăng xuất trên trình duyệt hiện tại
        U->>B: POST /api/auth/logout
        B->>S: Yêu cầu thu hồi phiên
        B->>R: Xóa phiên
        B-->>U: Set-Cookie Max-Age=0
    end

    Note over S,P: Thu hồi từ xa có hiệu lực tại backend<br/>SSE đóng theo sự kiện thu hồi hoặc kiểm tra theo lô
```

## Chính sách phiên & Thời hạn

| Loại phiên | Idle Timeout | Absolute Timeout | Rollover Window | Cookie `kakeibo_session` |
| --- | --- | --- | --- | --- |
| **Standard (chưa tin cậy)** | `86400s` (24 giờ) | `604800s` (7 ngày) | Không (`0`) | Session cookie (không có `Max-Age`) |
| **Trusted (`trustedDevice=true`)** | `2592000s` (30 ngày) | `7776000s` (90 ngày) | `2592000s` (30 ngày cuối trước `absoluteExpiresAt`) | Persistent cookie (`Max-Age` bám theo `absoluteExpiresAt`, đồng bộ lại khi rollover) |

- **Access JWT (`JWT_EXP_SECONDS`)**: mặc định `900s` (15 phút), bị chặn trần bởi `min(idleExpiresAt, absoluteExpiresAt)`, mang claim `fid` (familyId).
- **Cookie `kakeibo_session`**: 32 byte ngẫu nhiên mã hóa base64url (43 ký tự, `/^[A-Za-z0-9_-]{43}$/`). Khi `AUTH_REQUIRE_HTTPS="true"` (bắt buộc ở prod), `APP_ORIGIN` phải là `https://`.

### Refresh `FOREGROUND` vs `BACKGROUND`
- **`BACKGROUND`** (REST thường, polling, mở lại SSE): xoay refresh token (`gen + 1`) trong hạn hiện tại — **không** gia hạn `idleExpiresAt` và **không** rollover.
- **`FOREGROUND`** (`SessionActivity.tsx` lắng nghe `visibilitychange`/`pointerdown`/`keydown` giới hạn mỗi `60s` → `POST /api/auth/session`):
  - Kích hoạt khi sắp chạm idle skew (`300s`), quá 15 phút kể từ `lastSeenAt`, hoặc nằm trong cửa sổ rollover 30 ngày cuối.
  - Gia hạn `idleExpiresAt = min(now + idleLifetime, absoluteExpiresAt)`.
  - Nếu đang trong cửa sổ rollover của thiết bị tin cậy: tạo **successor family** mới (`gen = 0`, `rolledOver = true`, kỳ mới 30d idle / 90d absolute) trên cùng `deviceId`, và BFF đồng bộ lại `Max-Age` cookie với cùng `sessionId`.

### Refresh-Token Family Rotation, Locking & Replay
- **Khóa Redis (`frontend/src/auth/redis-session-store.ts`)**:
  - Session: `web-session:<sha256(sessionId)>` — TTL đặt bằng Lua `PXAT min(idleExpiresAt, absoluteExpiresAt)`.
  - Distributed Refresh Lock: `web-session-lock:<sha256(sessionId)>` — `SET NX PX <leaseMs>` (mặc định `11000ms`), tự gia hạn mỗi `leaseMs / 2`, kết hợp in-process single-flight `RefreshCoordinator` để tránh 2 request xoay token cùng lúc.
- **Xoay 2 pha & Encrypted Replay (`120s`)**: BFF ghi `pendingRotationId` vào Redis trước khi gọi Spring `/internal/bff/auth/refresh`. Spring mã hóa `IssuedTokenSet` bằng `AUTH_TOKEN_ENCRYPTION_KEY` (`AUTH_TOKEN_ENCRYPTION_KEY_VERSION`) trong `120s`; nếu BFF retry với cùng `rotationRequestId`, Spring trả lại đúng kết quả replay.
- **Phát hiện tái sử dụng (Reuse Detection)**: token đã tiêu thụ nhưng gửi kèm `rotationRequestId` khác lập tức thu hồi toàn bộ family (`token_reuse_detected`), phát `SessionRevokedEvent` và trả mã lỗi terminal (`invalid_grant`, `family_revoked`, `token_reuse_detected`, `session_idle_expired`, `session_absolute_expired`, `idempotency_replay_expired`, `rotation_conflict`) khiến BFF xóa session Redis và trả `401`.
- **Guard môi trường prod**: `MemorySessionStore` ném lỗi ngay khi khởi động nếu `NODE_ENV=production`.

## Step-Up Re-authentication

| Tác vụ nhạy cảm (`ReauthAction`) | Target binding | Phương thức xác thực |
| --- | --- | --- |
| `CHANGE_PASSWORD` | `users:me:password` | Mật khẩu (hoặc Email OTP nếu chỉ dùng Google) |
| `REVOKE_SESSION` (thiết bị khác) | `session:revoke:{deviceId}` | Mật khẩu / Email OTP (thu hồi chính thiết bị hiện tại không cần reauth) |
| `REVOKE_ALL_SESSIONS` | `sessions:revoke-all` | Mật khẩu / Email OTP |
| `CREATE_TRANSACTION_EXPORT` / `CREATE_BACKUP_EXPORT` / `DOWNLOAD_EXPORT_FILE` / `COMMIT_RESTORE` | Theo job/session tương ứng | Mật khẩu / Email OTP |

- **Tách phương thức theo loại tài khoản**: tài khoản có mật khẩu dùng `PASSWORD`; tài khoản Google-only (`passwordHash == null`) dùng `EMAIL_OTP` 6 chữ số qua SMTP (gọi sai phương thức bị từ chối với `ReauthMethodNotAllowedException`).
- **Challenge & Proof**: TTL `300s` (5 phút), tối đa `5` lần thử, cooldown gửi lại OTP `60s`. Proof 32 byte lưu hash SHA-256 trên PostgreSQL gắn `(userId, familyId, action, sha256(target))`, tiêu thụ nguyên tử **1 lần duy nhất**.
- **BFF Grant Indirection**: BFF lưu `proofToken` trong Redis tại `web-reauth:<sha256(sessionId)>:<grantId>`, chỉ trả `grantId` về trình duyệt; trình duyệt gửi `X-Reauth-Grant`, BFF gọi `GETDEL` nguyên tử và chuyển thành `X-Reauth-Proof` gửi Spring.
- **Rate limit (in-memory theo instance, cửa sổ 10 phút)**: gửi OTP `3/user`, `10/IP`; xác minh `5/user`, `15/IP`.

## Thu hồi từ xa & Thực thi tức thời

1. **Mọi request xác thực đều kiểm tra DB**: `JwtAuthenticationFilter` xác minh claim `fid` trên PostgreSQL (`DatabaseAccessTokenSessionValidator.isSessionActive`). Nếu PostgreSQL lỗi kết nối (`DataAccessException`), filter fail-closed với `503` + `Retry-After: 1` (không xóa session BFF).
2. **Đóng SSE ngay lập tức**: `SessionManagementService` và `ProfileCommandService` phát `SessionRevokedEvent`; `RealtimeSessionRevocationListener` (`AFTER_COMMIT`) ngắt stream trên `RealtimeStreamHub` và broadcast sang các replica qua `RealtimeSignalBroadcaster`.
3. **Tự hủy phiên tại BFF**: khi `POST /users/me/sessions/revoke-all`, `POST /users/me/password`, hoặc thu hồi chính phiên hiện tại thành công, BFF lập tức xóa khóa Redis và hết hạn cookie `kakeibo_session`.

## Kiến trúc & Điểm chạm mã nguồn

- **Next.js Auth Route Handlers (`frontend/src/app/api/auth/`)**:
  - `POST /api/auth/{register,login,google,logout}`
  - `GET|POST /api/auth/session`
  - `POST /api/auth/reauth/{verify-password,email/send,email/verify}`
- **Backend Internal BFF (`BffAuthController`, yêu cầu header `X-BFF-Secret` so sánh constant-time)**:
  - `POST /internal/bff/auth/{register,login,google,refresh,logout}`
  - `POST /internal/bff/auth/sessions/revoke-trusted` (endpoint vận hành thu hồi toàn bộ trusted sessions khi cần rollback khẩn cấp)
- **Backend Session, Profile & Reauth (qua `/api/bff/*`)**:
  - `GET /users/me/sessions`, `POST /users/me/sessions/{deviceId}/revoke`, `POST /users/me/sessions/revoke-all`
  - `POST /users/me/password` (khóa dòng user, cập nhật hash và thu hồi **toàn bộ** phiên)
  - `POST /reauth/verify-password`, `POST /reauth/challenges/email`, `POST /reauth/challenges/email/verify`
- **Backend Direct/Legacy (`AuthController`, `/auth/*`, ẩn khỏi Springdoc)**: hỗ trợ `forgot-password`, `reset-password` và cookie legacy `kakeibo_refresh` (`path=/auth`).

## Giới hạn đã biết & Lưu ý vận hành

- Rate limiter cho Auth/Reauth là **in-memory trên từng backend instance** (chưa chia sẻ cluster) và phụ thuộc Nginx ghi đè `X-Real-IP: $remote_addr`.
- Khi xoay `AUTH_TOKEN_ENCRYPTION_KEY`, cần dừng lưu lượng refresh tối thiểu `120s` (bằng replay TTL) trước khi đổi khóa và tăng `AUTH_TOKEN_ENCRYPTION_KEY_VERSION`.

## Liên quan
- [Frontend & BFF](../architecture/frontend-and-bff.md)
- [Notifications & Realtime](notifications-and-realtime.md)
- [Deployment & Security](../operations/deployment-and-security.md)
- [Chính sách bảo mật & dữ liệu mẫu](../../docs/40_standards/security/privacy-and-test-data-policy.md)
