# Java 25 and Google Java Format Design

## Mục tiêu

Nâng backend từ Java 21 lên Java 25 và áp dụng `google-java-format` cho toàn bộ mã Java hiện có. Pull request phải để lại một build có thể tái lập, tự động từ chối source sai format, chạy được trên Java 25, và không giữ lại regression do nâng framework hoặc build tool.

## Phạm vi

- Nâng Java toolchain, Gradle wrapper, Spring Boot và các dependency liên quan đến bộ phiên bản hỗ trợ Java 25.
- Nâng image build và runtime của backend sang Eclipse Temurin 25.
- Tích hợp Spotless với phiên bản `google-java-format` được pin.
- Áp dụng formatter cho toàn bộ `backend/src/main/java` và `backend/src/test/java`; không dùng ratchet và không miễn trừ file cũ.
- Sửa source, test hoặc cấu hình phát sinh lỗi tương thích trong cùng pull request.
- Cập nhật hướng dẫn phát triển để Java version và lệnh format/check không bị lệch khỏi build thực tế.
- Tạo draft pull request sau khi verification hoàn tất.

Không đổi nghiệp vụ, schema database, frontend hoặc OCR service trừ khi một contract dùng chung thực sự bị ảnh hưởng bởi thay đổi backend.

## Thiết kế build và formatter

`backend/build.gradle` sẽ dùng Java toolchain 25 và Spotless 8.9.0. Cấu hình Java của Spotless dùng Google style mặc định, pin `google-java-format` 1.35.0, loại unused imports, và bao phủ cả production lẫn test source sets. `spotlessCheck` tham gia Gradle `check`, vì vậy `./gradlew build` là formatting gate mặc định; `./gradlew spotlessApply` là lệnh sửa source cho developer.

Gradle wrapper được nâng lên 9.6.1 để hỗ trợ Java 25. Spring Boot được nâng lên 4.1.0, phiên bản stable hỗ trợ Java 25 và Gradle 9.x. Nếu dependency trực tiếp đang pin xung đột với BOM mới, dependency đó được nâng hoặc bỏ pin khi BOM đã quản lý phù hợp.

## Runtime và deployment artifact

Hai stage trong `backend/Dockerfile` dùng Eclipse Temurin 25 tương ứng cho JDK build và JRE runtime. Docker build phải tiếp tục tạo cùng artifact `/app/app.jar`, giữ nguyên port và entrypoint để Compose và Jenkins không cần đổi contract triển khai.

## Xử lý lỗi tương thích

Quá trình nâng cấp là evidence-driven: chạy formatter trước, sau đó compile, test, full build và Docker build. Mỗi lỗi được sửa tại nguồn với phạm vi nhỏ nhất, ưu tiên API migration được framework công bố. Không tắt test, không bỏ formatting gate, không hạ target Java và không thêm suppression chung để làm build xanh giả tạo.

Nếu Spring Boot 4 tạo thay đổi hành vi ở Spring Security, MVC, JPA, AMQP, Actuator hoặc Testcontainers, regression test hiện có là contract ban đầu. Thay đổi bắt buộc về API hoặc cấu hình sẽ được ghi trong pull request.

## Verification

Các gate bắt buộc:

1. `./gradlew spotlessApply`
2. `./gradlew spotlessCheck`
3. `./gradlew test`
4. `./gradlew build`
5. Build backend Docker image thành công với Temurin 25
6. Chạy `java -version` bên trong runtime image và xác nhận Java 25
7. `git diff --check`

Pull request liệt kê phiên bản đã chọn, các migration tương thích, lệnh verification, và tác động Docker/runtime. Vì project chưa triển khai production, không có migration hoặc rollout production trong scope này.

## Cấu trúc commit và pull request

Giữ các commit reviewable: design, build/runtime upgrade và formatter/source normalization có thể tách riêng nếu diff cho phép. Branch là `chore/backend-java25-formatting`; pull request được mở ở trạng thái draft sau khi toàn bộ gate local đạt.
