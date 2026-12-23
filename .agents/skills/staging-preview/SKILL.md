---
name: staging-preview
description: Use when deploying, verifying, or tearing down an isolated staging preview of a Kakeibo branch or PR on Docker context server9 (mun-pc).
---

# Dựng preview trên server9

Dùng [preview.py](preview.py) với Python 3, Docker Compose v2 hỗ trợ `!reset` và SSH đến `mun-pc`. Chạy mỗi preview từ worktree cần kiểm tra. Chỉ build code đáng tin cậy trên máy dùng chung. Mỗi lần `init` tạo một thư mục riêng trong `/tmp`, một tên project ngẫu nhiên và các credential mới. Hai lần chạy cùng PR cũng dùng volume và tên cookie khác nhau.

## 1. Kiểm tra máy và chọn worktree

```bash
docker --context server9 ps -a --format "table {{.Names}}\t{{.Status}}\t{{.Ports}}"
docker --context server9 compose ls -a
docker --context server9 system df
```

- Chọn cổng còn trống trên cả máy local và server9, kể cả cổng Mailpit nếu dùng. Nếu SSH lỗi hoặc thiếu tài nguyên, dừng trước khi khởi chạy.
- Giữ Docker context trên từng lệnh. Tránh export `DOCKER_HOST` vì có thể ảnh hưởng Testcontainers.
- Dùng đường dẫn tuyệt đối tới `preview.py` bên cạnh file SKILL.md đang đọc. Có thể lấy đường dẫn từ checkout chứa skill trước khi chuyển sang worktree đích.

```bash
# Từ checkout chứa skill
PREVIEW="$(git rev-parse --show-toplevel)/.agents/skills/staging-preview/preview.py"
test -f "$PREVIEW" || exit 1

# TARGET_WORKTREE là đường dẫn đến worktree của branch/PR cần review.
cd "${TARGET_WORKTREE:?Set TARGET_WORKTREE to the target checkout}" || exit 1
git status -sb
git log -1 --oneline
```

Kiểm tra branch, SHA và cả thay đổi chưa commit. Docker stream nội dung thư mục `backend/` và `frontend/` từ máy local. Bind mount lại đọc filesystem của server9. Worktree đích không cần cài skill.

## 2. Khởi tạo một lần cho mỗi preview

```bash
PR_ID=294
PORT=3294
RUN="$(python3 "$PREVIEW" init "$PR_ID" --port "$PORT")" || exit 1
printf 'Preview directory %s\n' "$RUN"
python3 "$PREVIEW" config "$RUN"
```

Chọn thêm tùy chọn ở lệnh `init` nếu cần.

| Tùy chọn | Tác dụng |
| --- | --- |
| Mặc định | HTTP, bind `127.0.0.1`, truy cập qua SSH tunnel |
| `--https` | Gateway Nginx, bật HTTPS guard và cookie Secure. Cần OpenSSL hỗ trợ `req -addext` |
| `--mail-port 8294` | Bật Mailpit và SMTP nội bộ, UI chỉ mở trên loopback của server9 |
| `--bind 192.168.0.245` | Cho phép truy cập trực tiếp từ LAN nội bộ. Ưu tiên HTTPS. Chỉ dùng khi được yêu cầu |

Giữ đường dẫn `RUN` để kiểm tra và dọn đúng lần chạy. Dùng terminal riêng hoặc biến riêng cho từng preview. Lặp lại `up` với cùng `RUN` sẽ cập nhật stack đó. Muốn đổi worktree, giao thức hoặc cổng thì tạo lần chạy mới.

[Compose cơ sở](references/compose-preview.yml) chạy backend với profile prod, PostgreSQL 18, MongoDB, RabbitMQ, Redis và frontend ở chế độ production. Chỉ publish frontend hoặc gateway và UI Mailpit nếu bật. OCR ảnh mặc định dùng `noop`. Nếu cần kiểm tra dịch vụ khác, đặt cấu hình riêng của preview trong `$RUN/.env` trước khi chạy `config`. Ví dụ, luồng Google-only cần cả `GOOGLE_CLIENT_ID` và `NEXT_PUBLIC_GOOGLE_CLIENT_ID` cho preview.

- Helper chỉ chuyển các biến cần cho Docker và SSH từ shell. Để nguyên credential đã sinh. Tránh chạy trực tiếp Compose hoặc in cấu hình đã nội suy vì có thể lộ secret.
- [HTTPS](references/compose-https.override.yml) dùng CA riêng cho từng lần chạy. Helper xóa CA key sau khi ký, chuyển certificate, server key mode `0600` và template qua stdin vào volume riêng. Gateway mount volume ở chế độ chỉ đọc. Dùng `$RUN/tls/ca.crt` khi kiểm tra HTTPS.
- Chỉ dùng dữ liệu giả lập. Browser có thể gửi mọi cookie cùng host qua nhiều cổng. Tên cookie riêng tránh ghi đè phiên, nhưng hãy dùng profile trình duyệt riêng nếu host cũng chạy ứng dụng khác có phiên nhạy cảm.

## 3. Khởi chạy và mở tunnel

```bash
python3 "$PREVIEW" up "$RUN"
python3 "$PREVIEW" ps "$RUN"
python3 "$PREVIEW" logs "$RUN"
```

Kiểm tra migration, health và trạng thái khởi động. Nếu lỗi, giữ `RUN` để dọn tài nguyên đã tạo. Không đưa log chứa thông tin nhạy cảm vào báo cáo.

```bash
# Dùng đúng các cổng đã chọn khi init. Với LAN chỉ forward Mailpit nếu cần.
FORWARDS=(-L "127.0.0.1:${PORT}:127.0.0.1:${PORT}")
# FORWARDS+=(-L "127.0.0.1:8294:127.0.0.1:8294")
ssh -M -S "$RUN/ssh" -o ExitOnForwardFailure=yes -fNT "${FORWARDS[@]}" mun-pc
```

## 4. Kiểm tra phiên và dữ liệu

```bash
BASE_URL="http://127.0.0.1:$PORT"
CURL_TLS=()
# Nếu bật HTTPS, dùng IP đúng với chứng chỉ và APP_ORIGIN.
# BASE_URL="https://127.0.0.1:$PORT"
# CURL_TLS=(--cacert "$RUN/tls/ca.crt")

curl -fsS "${CURL_TLS[@]}" -o /dev/null -w "home %{http_code}\n" "$BASE_URL/"
curl -sS "${CURL_TLS[@]}" -o /dev/null -w "session %{http_code}\n" "$BASE_URL/api/auth/session"
curl -sS "${CURL_TLS[@]}" -o /dev/null -w "csrf %{http_code}\n" -X POST \
  -H 'Origin: http://invalid.example' -H 'Content-Type: application/json' \
  -d '{}' "$BASE_URL/api/auth/register"
```

Kỳ vọng lần lượt là 200, 401 và 403. Kiểm tra tiếp bằng trình duyệt với tài khoản tổng hợp.

1. Mở đúng scheme, IP và cổng đã chọn. Đăng ký, đăng nhập và xác nhận `/api/bff/accounts` trả 200. Cookie `<project>_session` phải có HttpOnly và có Secure khi bật HTTPS.
2. Khi kiểm tra cách ly, mở hai preview cùng host ở hai cổng trong cùng profile. Đăng nhập A rồi B, tải lại cả hai, đăng xuất A. Kiểm tra `/api/auth/session` trả 401 ở A và 200 ở B. Lặp lại theo chiều ngược lại.
3. Nếu bật Mailpit, kiểm tra `/api/v1/messages` qua tunnel của Mailpit. Kiểm tra thêm luồng nghiệp vụ của PR.

## 5. Dọn đúng preview sau review

```bash
if [ -S "$RUN/ssh" ]; then
  ssh -S "$RUN/ssh" -O exit mun-pc || exit 1
fi
python3 "$PREVIEW" down "$RUN"
docker --context server9 ps -a --filter "label=com.docker.compose.project=${RUN##*/}"
```

`down` dọn container, volume và image build cục bộ của project này. Nếu Docker báo lỗi, helper giữ thư mục để có thể thử lại. Không dùng `pkill`, prune toàn máy hoặc xóa theo tiền tố PR. Nếu còn preview khác, kiểm tra phiên của nó vẫn hoạt động.
