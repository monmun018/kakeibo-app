# Triển Khai, Observability, Và Security

## Mục đích
- Tổng hợp các hướng dẫn vận hành và nền tảng từ bộ tài liệu kiến trúc cũ.

## Phạm vi
- Mô hình triển khai
- Tóm tắt CI/CD
- Tư thế security
- Tóm tắt observability
- Hướng dẫn tooling production

## Mô hình triển khai
- Frontend và backend là hai deployable tách biệt
- Backend Spring Boot dưới dạng artifact/container
- Frontend Next.js dưới dạng artifact
- PostgreSQL 18 (`postgres:18-alpine`, mount volume `db_data:/var/lib/postgresql`) là data store chính và Redis 7 là kho phiên BFF ở production
- Runtime PoC hiện tại được tách thành:
  - một VM ứng dụng chính chạy `frontend`, `backend`, `db`, `rabbitmq`, và `redis` bằng Docker Compose
  - một VM OCR chỉ chạy `receipt-ocr`
- Địa chỉ OCR do cấu hình release cung cấp. Adapter HTTP đọc `RECEIPT_OCR_IMAGE_ADAPTER_URL`. Chế độ JP Local dùng `RECEIPT_OCR_LOCAL_PROCESS_URL` cho lời gọi xử lý nội bộ.
- Flow deploy production theo hướng artifact-first:
  1. GitHub Actions có workflow build và publish image lên GHCR.
  2. Release Jenkins xác định các image reference dùng cho lần triển khai.
  3. Jenkins deploy các image đã chọn bằng runtime manifest Compose trong repository.

## Tóm tắt CI/CD
- Build và test backend/frontend
- Build deployable artifacts
- Deploy lên staging
- Chạy smoke hoặc E2E checks
- Promote lên production với rollout có kiểm soát

## Tóm tắt security
- Spring tiếp tục sở hữu credential, JWT, authorization, và business API. Next.js là BFF public: cookie opaque ở trình duyệt -> Next BFF/phiên Redis -> Bearer request nội bộ -> Spring.
- Access/refresh JWT chỉ tồn tại phía server. Không đưa token vào browser storage, auth response, biến `NEXT_PUBLIC_*`, Docker build argument, hoặc lớp ENV của image.
- Có thể bật Google Sign-In bằng cách cấu hình đồng thời `GOOGLE_CLIENT_ID` cho backend verify token và `NEXT_PUBLIC_GOOGLE_CLIENT_ID` cho nút ở frontend.
- OAuth web app của Google phải khai báo frontend origin trong Authorized JavaScript Origins; popup sign-in vẫn được đổi sang cặp JWT nội bộ của ứng dụng trước khi gọi API bảo vệ.
- Validation input và authorization ở backend
- Quản lý secret qua biến môi trường ở local, và secret storage được quản lý ở môi trường cloud
- TLS và hardening hạ tầng được quản lý ở môi trường triển khai
- Chống CSRF yêu cầu `Origin` khớp chính xác `APP_ORIGIN` cho mutation. Giữ Spring riêng trong mạng Compose để trình duyệt không thể bỏ qua BFF.

## Vận hành phiên
- Production bắt buộc Redis khỏe, `SESSION_STORE_DRIVER=redis`, `REDIS_URL`, `APP_ORIGIN` đúng chính xác origin public, và cùng một `BFF_SHARED_SECRET` mạnh ở frontend/backend. Shared secret cố ý không có giá trị production mặc định.
- Redis dùng append-only persistence trên volume `redis_data`. Frontend chỉ khởi động sau khi Redis healthy; backend độc lập vì Spring không dùng Redis.
- `ACCESS_TOKEN_REFRESH_SKEW_SECONDS`, `BACKEND_REQUEST_TIMEOUT_MS`, và `REFRESH_REQUEST_TIMEOUT_MS` là cấu hình runtime do deployment quản lý, với mặc định Compose lần lượt là 60, 10000, và 10000. Lease của distributed refresh lock được suy ra tập trung theo công thức `REFRESH_REQUEST_TIMEOUT_MS + 1000 ms`; một giây bổ sung là biên an toàn cho độ trễ lập lịch, Redis và dọn dẹp.
- Rotate `BFF_SHARED_SECRET` trong cùng một release phối hợp backend/frontend. Rollout lệch secret có thể làm token exchange của phiên hiện tại thất bại; cần thay hai service cùng nhau và yêu cầu đăng nhập lại khi cần.
- `401` nghĩa là phiên browser thiếu hoặc không còn hợp lệ: xóa cookie và redirect đúng một lần. `503` nghĩa là Redis, Spring, hoặc hạ tầng refresh đang lỗi: hiển thị trạng thái phục hồi ngay trong trang và không logout user.
- Health gate phải kiểm tra Redis `PING`, frontend readiness, và backend health trước promotion. Cảnh báo khi Redis thiếu dung lượng/persistence lỗi, tỷ lệ BFF `503` cao, refresh lỗi, hoặc redirect `401` lặp lại.
- Thứ tự cutover là Redis, Spring backend tương thích, rồi BFF frontend. JWT cũ trong browser không được migrate; mỗi user cần đăng nhập lại một lần sau cutover.

### Phiên trình duyệt tin cậy

- Compose production bắt buộc `APP_ORIGIN` là HTTPS. Next.js ghi cookie opaque lúc đăng nhập và đồng bộ hạn cookie sau khi gia hạn qua luồng quản lý phiên. Spring giữ hạn phiên có thẩm quyền, đồng thời Redis đồng bộ giới hạn đó.
- Đặt `JWT_EXP_SECONDS=900` trong môi trường Jenkins nếu đang có giá trị ghi đè từ release cũ. Mặc định phiên tin cậy hết idle sau 30 ngày và hết kỳ sau 90 ngày. Hoạt động người dùng trong 30 ngày cuối có thể cấp kỳ mới qua refresh. Polling và SSE reconnect giữ nguyên hạn.
- Khi bật Google Sign-In, cấu hình SMTP giao dịch qua `AUTH_MAIL_*` trong môi trường runtime và kiểm tra nhận mã xác thực lại trước khi mở traffic. Dùng `.env.prod.example` để đối chiếu tên biến.
- Khi kiểm tra rollout V48, thử đóng/mở trình duyệt, refresh đồng thời, mất phản hồi khi cấp kỳ mới và thu hồi một thiết bị đang mở SSE. Kiểm tra các phiên khác vẫn hoạt động và xác thực lại từ chối dùng lại cùng bằng chứng.

## Release maintenance cho refresh rotation

- Production bắt buộc backend có `AUTH_TOKEN_ENCRYPTION_KEY` gồm đúng 32 byte ngẫu nhiên được mã hóa base64 và `AUTH_TOKEN_ENCRYPTION_KEY_VERSION` (ban đầu là `v1`). Chỉ lưu hai giá trị này trong runtime secret do Jenkins quản lý; không dùng `NEXT_PUBLIC_*`, Docker build argument, image ENV, log, shell history hoặc repository.
- Ưu tiên sinh khóa trực tiếp trong managed secret store. Nếu operator buộc phải dùng OpenSSL, redirect `openssl rand -base64 32` trực tiếp vào staging file mode `600` sau khi đặt `umask 077`, import file đó thành Jenkins secret-text credential mà không hiển thị nội dung, rồi xóa an toàn staging file. Không sao chép khóa qua terminal hoặc clipboard.
- Trước maintenance window, backup PostgreSQL bằng `pg_dump` đã được kiểm tra và snapshot Redis AOF/persistent volume `redis_data`. Xác nhận có thể restore cả hai backup, đồng thời ghi lại image digest và database version trước migration.
- Đây là maintenance deployment, không phải rolling deployment. Đóng public traffic, dừng BFF/frontend cũ đang ghi refresh, rồi dừng backend cũ trước khi áp dụng Flyway V29 từ artifact mới đã duyệt. Tuyệt đối không để backend cũ ghi vào schema đã migrate.
- Khi V29 thành công, chỉ khởi động backend mới và yêu cầu migration database cùng backend health đều pass. Sau đó khởi động BFF/frontend mới, kiểm tra Redis health, rồi chạy smoke check cho login, reload protected route, một lần refresh, retry chính xác cùng rotation request, concurrent refresh, logout, và thiết bị thứ hai vẫn đăng nhập sau khi family của thiết bị thứ nhất bị revoke. Chỉ mở lại Nginx/public traffic khi mọi gate đều pass.
- Rollback về image cũ chỉ được hỗ trợ trước khi V29 bắt đầu. Sau schema migration, không khởi động backend cũ; giữ traffic đóng và roll forward bằng backend mới đã sửa hoặc restore đồng bộ PostgreSQL và Redis từ backup trước release.
- Khi rotate encryption key, trước tiên vào maintenance và dừng toàn bộ refresh writer. Chờ ít nhất đủ 120 giây là TTL của encrypted replay để không còn row cần khóa cũ, sau đó thay khóa, tăng `AUTH_TOKEN_ENCRYPTION_KEY_VERSION`, khởi động backend và BFF theo thứ tự trên, rồi chạy lại smoke checks.

### Giới hạn tần suất xác thực

Giới hạn tần suất đăng nhập và đăng ký được lưu cục bộ trong từng process. Mỗi backend instance giữ bộ đếm 10 phút độc lập, vì vậy khi triển khai nhiều instance, hạn mức cấu hình được áp dụng riêng cho từng instance và request được chuyển sang instance khác có thể đi vào một bucket mới. Bản phát hành này chưa giới hạn trên toàn cluster; khi cần hạn mức tổng hợp, hãy triển khai shared limiter store trong một thay đổi hardening riêng.

Giới hạn đăng ký theo client ở production phụ thuộc vào việc Nginx là web entry point public duy nhất. Compose production chỉ expose cổng 3000 của frontend trong mạng nội bộ, còn Nginx publish cổng 80/443 và ghi đè `X-Real-IP` bằng `$remote_addr`. Nếu thiếu trusted header này, BFF ghi warning không chứa PII và dùng bucket chung `unknown`; vì vậy 20 lần đăng ký không xác định trong 10 phút có thể tạm thời throttle những client không xác định khác trên cùng backend instance. Cần xem warning này là lỗi cấu hình ingress và kiểm tra rằng cổng 3000 không bị publish ra public.

## Tóm tắt observability
- Grafana đọc metrics từ Prometheus và logs từ Loki.
- Prometheus scrape container node_exporter có quyền đọc host để lấy CPU, RAM,
  load, pressure, filesystem, disk, network và uptime của VM.
- Prometheus scrape endpoint Spring `/actuator/prometheus` trong mạng Docker nội
  bộ để lấy HTTP histogram, JVM/process metrics và business metrics Kakeibo.
- Alloy tiếp tục chuyển Docker logs vào Loki; query JSON backend luôn chọn
  `container="kakeibo-backend"` trước khi dùng JSON parser.
- Hai dashboard được provision là `Kakeibo VM / Node Exporter` và
  `Kakeibo Backend`.
- Retention Prometheus bị giới hạn đồng thời `15d` và `5GB`; retention Loki là
  `336h`.
- Grafana chỉ truy cập qua tunnel, Prometheus chỉ bind loopback, còn
  node_exporter chỉ lắng nghe tại gateway metrics bridge `172.30.0.1:9100`.
- cAdvisor, Alertmanager, notification ra ngoài và tracing chưa nằm trong stack
  production cơ bản này.

## Cấu hình Messaging và Notification Inbox
- Domain events sử dụng topic exchange mặc định `kakeibo.domain-events` (`DOMAIN_EVENTS_EXCHANGE`), các hàng đợi liên quan (`NOTIFICATION_EVENTS_QUEUE`, `BUDGET_EVENTS_QUEUE`, `DOMAIN_EVENTS_DLX`, `DOMAIN_EVENTS_DLQ`), và cơ chế publisher confirms đồng bộ với timeout cấu hình qua `DOMAIN_EVENTS_PUBLISH_CONFIRM_TIMEOUT_MS` (mặc định 5000 ms, cùng `DOMAIN_EVENTS_OUTBOX_POLL_MS` và `DOMAIN_EVENTS_OUTBOX_MAX_RETRIES`).
- Notification inbox được lưu trữ bền vững trong PostgreSQL, phân tách theo tài khoản (`account-scoped`), và chiếu bất đồng bộ từ các sự kiện domain (`event-projected`).
- Thời gian lưu trữ (retention) mặc định là 90 ngày, được cấu hình qua biến môi trường `NOTIFICATION_RETENTION_DAYS=90` (cùng `NOTIFICATION_CLEANUP_CRON` và `NOTIFICATION_CLEANUP_BATCH_SIZE`).
- Frontend tách riêng việc polling định kỳ cho unread count (`GET /notifications/unread-count`, chu kỳ ~60 giây) và chỉ nạp danh sách thông báo phân trang khi mở drawer UI (`GET /notifications`).
- Các kênh gửi thông báo mở rộng như Web/Mobile Push, Email, SMS, cũng như tính năng tùy chỉnh thông báo theo danh mục (notification preferences) chưa nằm trong runtime hiện tại và thuộc phạm vi tương lai.

## Tooling production
- GitHub Actions chạy PR checks và publish image. Workflow [ARM64](../../.github/workflows/ghcr-publish-arm.yml) bao phủ backend, frontend và OCR self-host. Workflow [AMD64](../../.github/workflows/ghcr-publish-amd.yml) bao phủ OCR Lambda. Jenkins điều phối release và deployment production.
- `docker-compose.yml`, `docker-compose.prod.yml`, và Compose file của OCR VM vẫn là các runtime manifest được commit để quy trình deployment sử dụng.
- Runtime configuration và secret do môi trường deployment được Jenkins quản lý cung cấp; các giá trị này không được commit vào repository.

## HTTPS và layout runtime trên VM chính
- Endpoint public là `https://${PUBLIC_HOST}`; Nginx trong app Compose chuyển hướng cổng 80 sang 443 và proxy tới frontend nội bộ ở cổng 3000.
- Production phải đặt `PUBLIC_HOST` thành IP public, sau đó đặt chính xác `APP_ORIGIN=https://<public-host>` và `CORS_ALLOWED_ORIGINS=https://<public-host>`. Không giữ origin HTTP cũ có `:3000`.
- Certificate cho IP được ký bởi private CA tạo bằng OpenSSL. Trình duyệt sẽ cảnh báo cho đến khi cài `/opt/kakeibo/runtime/tls/ca.crt` làm CA tin cậy; chỉ nên bỏ qua cảnh báo khi test có kiểm soát.
- Nginx kết thúc TLS và chuyển tiếp scheme gốc. Nginx không cache HTML, BFF, authentication hay API response; HSTS chưa bật trong giai đoạn dùng private CA.
- Mọi cấu hình runtime trên VM chính nằm dưới `/opt/kakeibo`: app manifest tại `/opt/kakeibo/docker-compose.prod.yml`, Nginx tại `/opt/kakeibo/deploy/nginx`, certificate tại `/opt/kakeibo/runtime/tls`, và observability chạy từ `/opt/kakeibo/observability`.
- App và observability vẫn là hai Compose project để giữ nguyên project name và persistent volume hiện có. Không dùng `docker compose down --volumes` khi di chuyển hoặc rollback.
- Khi certificate hết hạn, chỉ chạy `sudo /opt/kakeibo/deploy/nginx/generate-ip-cert.sh "$PUBLIC_HOST" /opt/kakeibo/runtime/tls` sau khi chuyển thư mục TLS cũ sang nơi backup; sau đó chạy `nginx -t` và recreate riêng service Nginx.

## Luồng release
GitHub Actions publish image khi workflow tương ứng được kích hoạt. Release production bắt đầu từ Jenkins.

1. Kiểm tra kết quả kiểm thử của revision và xác nhận từng image reference sẽ deploy.
2. Jenkins cung cấp release environment, gồm image reference và runtime secret.
3. Jenkins deploy stack ứng dụng chính và OCR từ các Compose manifest được commit trong repository.
4. Pipeline chạy các smoke check bắt buộc trước khi xem promotion là hoàn tất.
5. Jenkins lưu bằng chứng smoke cho login/cookie, reload protected route, backend outage trả `503`, xóa phiên trả `401`, concurrent refresh, và mutation cross-origin trả `403`. Source test local không thay thế các kiểm tra này.

## Hạ tầng PoC
- Main app VM:
  - recommended machine type: `e2-standard-4`
  - 4 vCPU / 16 GB RAM
  - 80-100 GB SSD
- OCR VM:
  - recommended machine type: `n4-standard-4`
  - 4 vCPU / 16 GB RAM
  - 50-100 GB SSD
- Main app compose source: [docker-compose.prod.yml](../../docker-compose.prod.yml)
- OCR VM env template: [ocr.env.example](../../ocr-service/deploy/ocr.env.example)

## Phân tách môi trường
- `.env.prod` stores stable runtime settings and secrets.
- Release env trên VM stores mutable image refs such as `BACKEND_IMAGE`, `FRONTEND_IMAGE`, and `RECEIPT_OCR_IMAGE`.
- Jenkins quản lý image reference của lần release và triển khai các image đó.
- Trên VM ứng dụng, cấu hình runtime chỉ định endpoint OCR phù hợp với mạng của môi trường triển khai.
- Khi bật Google Sign-In, `.env.prod` cũng nên mang cùng giá trị cho `GOOGLE_CLIENT_ID` và `NEXT_PUBLIC_GOOGLE_CLIENT_ID`.
- Runtime environment do Jenkins quản lý cũng cung cấp `APP_ORIGIN`, `BFF_SHARED_SECRET`, `REDIS_URL`, refresh skew, và request timeout. Secret chỉ tồn tại lúc runtime; Jenkins không bake secret vào frontend image.
- On the OCR VM, `ocr.env` stores only OCR runtime settings.

## Tài liệu liên quan
- [system-overview.md](../20_engineering/architecture/system-overview.md)
- [document-map.md](../00_overview/document-map.md)
