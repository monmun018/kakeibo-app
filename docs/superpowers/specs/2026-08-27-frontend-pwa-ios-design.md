# PEA-20: PWA standalone cho iOS

## Bối cảnh và mục tiêu

Kakeibo hiện chạy bằng Next.js App Router và đã build theo `output: "standalone"`,
nhưng chưa khai báo Web App Manifest hoặc metadata dành cho iOS Home Screen.
PEA-20 bổ sung lớp installability/presentation để người dùng có thể Add to Home
Screen và mở Kakeibo như một standalone web app trên iPhone/iPad.

Phạm vi chỉ là installable standalone experience. Không triển khai service worker,
offline mode, API/data caching, background sync, push notification, hoặc queue
giao dịch offline.

## Các phương án đã cân nhắc

### Phương án được chọn: Next.js metadata file conventions

Sử dụng các convention native của App Router:

- `src/app/manifest.ts` trả về `MetadataRoute.Manifest`.
- `src/app/apple-icon.png` cung cấp icon riêng cho Apple Home Screen.
- `src/app/layout.tsx` khai báo `Metadata`, `Viewport`, và `appleWebApp`.
- CSS toàn cục dùng `env(safe-area-inset-top)`/`env(safe-area-inset-bottom)` ở
  các vùng shell cần phủ tới mép màn hình.

Next tự sinh các thẻ `<link>` và `<meta>` tương ứng, giảm nguy cơ trùng hoặc
không nhất quán giữa manifest, favicon và Apple icon.

### Phương án không chọn: static manifest và head tags thủ công

Có thể đặt manifest trong `public/` và chèn các thẻ `<link>`/`<meta>` bằng JSX.
Phương án này vẫn hoạt động nhưng tách metadata khỏi convention của Next, đồng
thời dễ tạo duplicate hoặc lệch đường dẫn icon khi app thay đổi.

### Phương án không chọn: thêm PWA/service-worker package

Không phù hợp với acceptance scope đã chốt. Nó mở rộng thay đổi sang cache
invalidation, stale authenticated data, lifecycle update và offline mutation
semantics trong khi PEA-20 chỉ yêu cầu Home Screen standalone.

## Thiết kế chi tiết

### Manifest và icon

Manifest sẽ khai báo:

- `name` và `short_name` là `Kakeibo`.
- `description` dùng mô tả sản phẩm hiện tại.
- `start_url: "/"` và `scope: "/"`.
- `display: "standalone"`.
- `background_color: "#f5f6f2"` và `theme_color: "#17755f"` khớp nền/brand
  light theme của Kakeibo; metadata viewport có thể cung cấp variant theo
  color scheme cho browser chrome.
- Hai icon PNG kích thước 192x192 và 512x512 với `purpose: "any"`.

Các icon manifest được tạo từ brand asset hiện có, giữ nền và hình dạng logo ổn
định ở kích thước Home Screen. `apple-icon.png` được cung cấp ở kích thước
180x180 cho Apple touch icon. Không thêm startup image riêng vì chưa có yêu cầu
visual/splash-screen cụ thể.

### Metadata và viewport

Root layout sẽ dùng type của Next.js thay vì object không định kiểu:

- `metadata.manifest` trỏ tới manifest file convention.
- `metadata.appleWebApp.capable = true` bật iOS standalone compatibility.
- `metadata.appleWebApp.title = "Kakeibo"` đặt tên Home Screen.
- `metadata.appleWebApp.statusBarStyle = "default"` giữ status bar phù hợp cả
  light/dark theme mà không ép màu khó đọc.
- `viewportFit = "cover"` cho phép nội dung sử dụng vùng màn hình đầy đủ và
  làm cho safe-area env variables có tác dụng.
- `themeColor` đặt màu nền shell cho browser chrome/status surface.

Không tắt zoom (`userScalable`), không dùng `maximumScale`, và không thay đổi
responsive breakpoint hiện có.

### Safe-area integration

Mobile bottom navigation hiện đã cộng `safe-area-inset-bottom`; thay đổi sẽ
đảm bảo phần content và fixed top/header không bị che khi standalone viewport
được mở rộng tới notch/home indicator. Các giá trị safe-area phải được cộng
thêm, không thay thế spacing UX hiện tại. Desktop và browser viewport không có
safe-area sẽ giữ nguyên vì `env(..., 0px)` fallback về zero.

Không thay đổi navigation IA, route, auth flow, session cookie, hoặc API/BFF.

## Error handling và compatibility

- Nếu manifest/icon không tải được, app vẫn hoạt động như website Next.js bình
  thường; không có runtime registration hoặc service-worker failure path.
- Các route public và protected dùng cùng root metadata.
- Docker standalone phải copy được mọi asset cần thiết qua bước `public/` hiện có
  và Next build phải generate các metadata routes.
- Không cache HTML/API/authenticated responses phía client.

## Kiểm thử và acceptance criteria

### Automated

- Test contract kiểm tra manifest có `display: "standalone"`, root scope/start
  URL, app names, theme/background colors và icon entries đủ kích thước.
- Test/source assertion kiểm tra root metadata bật Apple web app, `viewportFit`
  là `cover`, và safe-area classes/styles tồn tại ở navigation/shell boundary.
- `npm test` pass.
- `npm run lint` pass.
- `npm run build` pass.

### Manual iOS acceptance

Trên Safari iOS qua HTTPS:

1. Mở Kakeibo và dùng Share → Add to Home Screen.
2. Xác nhận tên và icon hiển thị đúng.
3. Mở icon từ Home Screen và xác nhận không còn Safari URL/tab chrome.
4. Kiểm tra header/content không bị notch che và bottom navigation không bị
   home indicator che ở portrait/landscape nếu thiết bị hỗ trợ.
5. Xác nhận refresh/navigation vẫn yêu cầu network như web app bình thường;
   không coi offline behavior là acceptance của PEA-20.

## Ngoài phạm vi

- Service worker và offline shell.
- Cache API hoặc lưu dữ liệu tài chính trên client để dùng offline.
- Background sync, push notification, install prompt tùy biến.
- Native iOS wrapper/App Store packaging.
- Redesign mobile navigation hoặc thay đổi business feature.
