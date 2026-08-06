# Thiết kế đổi namespace backend thành `kakeibo`

## Mục tiêu

Đổi namespace Java gốc của backend từ `com.example.kakeibo` thành chính xác `kakeibo` trong một thay đổi nguyên tử. Sau khi hoàn thành, source, test, build metadata, cấu hình quét package và tài liệu hiện hành không còn phụ thuộc namespace cũ.

## Phạm vi

- Đổi mọi package declaration và import thuộc project từ `com.example.kakeibo.*` thành `kakeibo.*`.
- Di chuyển cây thư mục Java chính từ `backend/src/main/java/com/example/kakeibo` sang `backend/src/main/java/kakeibo`.
- Di chuyển cây thư mục test từ `backend/src/test/java/com/example/kakeibo` sang `backend/src/test/java/kakeibo`.
- Đổi Gradle project group từ `com.example.kakeibo` thành `kakeibo`.
- Đổi mọi package name dạng chuỗi dùng cho component scanning, entity scanning, repository scanning, ArchUnit và reflection.
- Cập nhật `AGENTS.md` và tài liệu kiến trúc backend hiện hành để mô tả namespace mới.
- Giữ nguyên tên class, bounded context, API contract, database schema và runtime configuration không liên quan package.

## Cách triển khai

Thực hiện rename nguyên tử, không tạo compatibility bridge dưới package cũ. Nội dung Java được thay thế theo chuỗi chính xác, sau đó cây thư mục được di chuyển để khớp package declaration. Spotless chạy lại sau rename để chuẩn hóa source và loại import thừa.

Không dùng phương án chỉ đổi declaration nhưng giữ đường dẫn cũ vì làm IDE/build tooling khó điều hướng. Không giữ wrapper package vì project chưa phát hành API Java cho consumer bên ngoài và bridge chỉ tạo technical debt.

## Tính tương thích

Đây là thay đổi binary-incompatible đối với code Java gọi trực tiếp các class bằng fully qualified name cũ. Project hiện là ứng dụng deploy độc lập; HTTP API, Flyway migrations, database data và environment variables không đổi. Spring Boot application class vẫn nằm ở package gốc mới nên component scanning mặc định tiếp tục bao phủ `api`, `contexts`, `platform` và `sharedkernel`.

## Kiểm thử và tiêu chí hoàn thành

- `rg --hidden 'com\.example\.kakeibo'` không trả về reference trong source, config hoặc tài liệu hiện hành; spec/plan lịch sử mô tả baseline cũ có thể giữ nguyên khi rõ ngữ cảnh lịch sử.
- Không còn thư mục `backend/src/main/java/com/example/kakeibo` hoặc `backend/src/test/java/com/example/kakeibo`.
- Cây mới `backend/src/main/java/kakeibo` và `backend/src/test/java/kakeibo` tồn tại.
- `./gradlew spotlessCheck` thành công.
- `./gradlew clean build` thành công trên Java 25.
- Architecture tests và Spring context/integration tests xác nhận scanning vẫn đúng.
- Docker/CI check hiện có chạy thành công trước khi PR được bàn giao.

## Bàn giao

Thay đổi được thực hiện trên branch `refactor/backend-package-namespace`, chia commit có chủ đích, push lên GitHub và mở draft PR vào `master`.
